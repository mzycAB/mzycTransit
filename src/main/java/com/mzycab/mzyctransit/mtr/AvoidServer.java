package com.mzycab.mzyctransit.mtr;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mzycab.mzyctransit.MzycTransit;
import com.mzycab.mzyctransit.net.RawPayload;
import com.mzycab.mzyctransit.phase6.DimensionIds;
import com.mzycab.mzyctransit.traffic.CustomPhaseData;
import com.mzycab.mzyctransit.traffic.CustomPhaseJunction;
import com.mzycab.mzyctransit.mtr.SlabNodeSupport;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.fabricmc.fabric.api.networking.v1.PacketSender;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.LevelResource;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 避让区间的服务端：一条链 = 「入口节点 → 一串红绿灯 → 出口节点」。
 *
 * <p><b>建链方式（和红绿灯区间创建器不一样）：</b>手持避让区间创建器右键轨道节点 1，
 * 再依次右键任意多盏红绿灯（a、b、c … z），最后右键轨道节点 2 收尾。移除器点节点删掉
 * 以该节点为入口 / 出口的整条链，点灯则把这盏灯从所有链里摘掉。</p>
 *
 * <p><b>触发：</b>只有“从节点 1 驶入、并从节点 2 驶出”的列车才会让这条链上的灯执行
 * 绿读秒 10 秒 → 黄 3 秒 → 红 1 秒（共 14 秒，正好在列车通过节点 1 时红了一秒）。
 * 红灯一直压到最后一列车驶出节点 2，然后交回相位板（见 {@code CustomPhaseClientData}）。</p>
 *
 * <p><b>线程：</b>列车侧只在 MTR 的模拟调用里读路径（可能在独立线程），这里所有状态都用
 * 同步块保护；服务端 tick 只读自己的影子数据，不碰 MTR 的对象。</p>
 */
public final class AvoidServer {
	public static final CustomPacketPayload.Type<RawPayload> CLICK_CHANNEL = RawPayload.type("avoid_click");
	/** 链的定义（入口 / 出口 / 灯表）：进服与链变化时发。 */
	public static final CustomPacketPayload.Type<RawPayload> DEFS_CHANNEL = RawPayload.type("avoid_defs");
	/** 每几 tick 变一次的状态（绿读秒 / 黄 / 红 / 有没有车在里面）：只发变化。 */
	public static final CustomPacketPayload.Type<RawPayload> STATE_CHANNEL = RawPayload.type("avoid_state");

	public static final byte CLICK_CONNECT = 0;
	public static final byte CLICK_REMOVE = 1;

	/** 绿读秒起点：列车通过节点 1 前 14 秒开始，前 10 秒绿、接着 3 秒黄、最后 1 秒红。 */
	public static final long LEAD_MILLIS = 14_000L;
	private static final long YELLOW_MILLIS = 3_000L;
	/** 区间里的车多久没有任何观察就当作已经离开（模拟线程断了、车被删了）。 */
	private static final long INSIDE_TIMEOUT_MILLIS = 4_000L;
	/**
	 * 列车驶出节点 2 之后，红灯再压这么久才把灯交回相位板（秒级安全余量，防止车尾还没过）。
	 */
	private static final long EXIT_HOLD_MILLIS = 1_000L;

	/** 状态码：0 = 不管（交回相位板），1 = 绿读秒，2 = 黄，3 = 红。 */
	public static final byte STATE_IDLE = 0;
	public static final byte STATE_GREEN = 1;
	public static final byte STATE_YELLOW = 2;
	public static final byte STATE_RED = 3;

	/** 一条避让链。 */
	public static final class Chain {
		private final int id;
		private final BlockPos entry;
		private final BlockPos exit;
		private final List<BlockPos> lights = new ArrayList<>();
		/** 列车“预计通过节点 1”的墙钟时刻（毫秒）；0 = 没在跑。 */
		private volatile long triggerAt;
		/**
		 * 这一窗倒计时归属于哪辆车（vehicleId）；0 = 没有归属。
		 *
		 * <p>车驶出节点 2 时只结束<b>它自己</b>那一窗：要是区间里还有别的车，红继续压着，
		 * 但窗口本身不能留到下一 tick——否则车都走了，状态机还会对着“原定通过时刻”补一段绿。</p>
		 */
		private long triggerVehicle;
		/** 还在区间里的车 → 最后一次被观察到的时刻。 */
		private final Map<Long, Long> inside = new HashMap<>();
		/**
		 * 已经为它锁过红读秒终点的车。
		 *
		 * <p>每辆车只锁一次（读秒才不会跳），但<b>算不出出口 ETA 时不锁定、下一 tick 再试</b>：
		 * 以前用 {@code inside.put(...) == null} 判“第一次”，第一次恰好没算出出口就把这趟车永久错过了，
		 * 于是车在区间里走着、灯却一直绿。</p>
		 */
		private final Set<Long> lockedVehicles = new HashSet<>();
		/**
		 * 已经为它放过一次绿读秒的车（vehicleId）。
		 *
		 * <p>没有这个的话：车停在入口前面（等红灯 / 站停）时，14 秒窗口会被反复重新触发——
		 * 绿 10 秒 → 黄 3 → 红 1 → 窗口过期 → 它再报一次点又给 10 秒绿，区间看起来就是
		 * “绿 10 / 红 10”地抽风。同一辆车只放一次，驶出节点 2 时才允许下一次。</p>
		 */
		private final Set<Long> servedVehicles = new HashSet<>();
		/**
		 * 这条链“红到什么时候”（绝对毫秒，0 = 没有）。
		 *
		 * <p>只在<b>车窗真正开始</b>的那一刻锁一次，之后一路往下数，<b>不会跟着 exitEta 每 tick 重算</b>
		 * —— 否则读秒会一会剩 1 秒、
		 * 一会又跳回 5 秒。</p>
		 */
		private long redEnd;
		/** 车刚驶出的那 1 秒安全余量：红到这个时刻再松开。 */
		private long exitHoldUntil;
		/**
		 * 显示用的红读秒终点：这段红第一次出现时锁死。
		 *
		 * <p>后面再有车延长红，只延后真正的松开时刻，<b>不</b>把读秒数字跳回 15——数完就纯红。</p>
		 */
		private long displayRedEnd;
		/**
		 * 预计驶出节点 2 的时刻（绝对毫秒，车还没进区间时就能算出来）。
		 *
		 * <p>只用于“车还没进区间、但马上要通过”的那 1 秒红：这时红灯显示的是
		 * <b>驶出倒计时</b>的起始值，车一进区间接着往下数，不会从 1 跳到 15，也不会整段没数字。</p>
		 */
		private long previewEnd;
		private byte state = STATE_IDLE;
		private int greenSeconds;
		private int redSeconds;
		private boolean insideAny;

		private Chain(int id, BlockPos entry, BlockPos exit) {
			this.id = id;
			this.entry = entry;
			this.exit = exit;
		}

		public int id() {
			return this.id;
		}

		public BlockPos entry() {
			return this.entry;
		}

		public BlockPos exit() {
			return this.exit;
		}

		public List<BlockPos> lights() {
			return this.lights;
		}

		private boolean hasLight(BlockPos pos) {
			return this.lights.contains(pos);
		}
	}

	/** 一次还没收尾的建链（入口节点 + 已点的灯）。 */
	private static final class Pending {
		private BlockPos entry;
		private final List<BlockPos> lights = new ArrayList<>();
	}

	/**
	 * 一个「避让区间」（相位板里的矩形）此刻的合成状态。
	 *
	 * <p>把命中它的所有链的窗口并起来：<b>最早开始 → 最晚结束</b>。绿灯读秒对着最早那列车，
	 * 红灯一直压到最晚那列车驶出。</p>
	 */
	public static final class ZoneState {
		private final int zoneId;
		private byte state = STATE_IDLE;
		private int greenSeconds;
		private int redSeconds;

		private ZoneState(int zoneId) {
			this.zoneId = zoneId;
		}
	}

	/** 一个避让区间当前这一窗的锁存数据（一窗 = 从“某列车进入 14 秒窗口”到“它驶出后的红尾”）。 */
	private static final class ZoneRun {
		/** 这一窗“通过节点 1”的时刻：锁死，全程不再重取 min(triggerAt)。 */
		private long windowStart;
		/** 红真正持续到什么时候：只增不减（后面还有车进框就往后延）。 */
		private long redEnd;
		/**
		 * 显示用的红读秒终点：第一次开始红时锁死。
		 *
		 * <p>后面再有车把红延长，也<b>不</b>把数字跳回 15——读秒数到 0 之后就保持纯红，
		 * 直到真正驶出；连续优先。</p>
		 */
		private long displayRedEnd;
	}

	private static final List<Chain> CHAINS = new ArrayList<>();
	/** 区域避让的状态快照：每 tick 由链窗口现算，只有非空闲的区间才在里面。 */
	private static final List<ZoneState> ZONES = new ArrayList<>();
	/**
	 * 每个避让区间当前这一窗的锁存状态。
	 *
	 * <p>以前是每 tick 拿框内所有链重新“取最早触发 / 最晚驶出”合成一次：只要有一列新车进入
	 * 14 秒窗口、或某条链的窗口结束，合成结果就会跳——绿读秒读到一半突然变黄、或者从红跳回绿。
	 * 现在一窗只看启动那一刻的窗口起点，之后只延长红、不改起点，读秒就是单调连续的。</p>
	 */
	private static final Map<Integer, ZoneRun> ZONE_RUNS = new ConcurrentHashMap<>();
	/**
	 * 每盏灯被区域避让的框接管后的锁存：维度 id → （灯坐标 → 框 id）。
	 *
	 * <p>拦车判定（{@link #mergeLightPhase}）和客户端渲染用同一套锁存规则：框的绿 / 黄接管一盏
	 * 本来绿的灯之后，即使灯自己的相位中途转黄 / 红，也继续按框走，直到这一窗结束。</p>
	 */
	private static final Map<String, Map<Long, Integer>> ZONE_HOLDS = new ConcurrentHashMap<>();
	/** 给列车侧用的只读快照：链没变就一直复用，避免每 tick 每辆车都拷一份。 */
	private static volatile List<Chain> snapshot = List.of();
	private static volatile boolean snapshotDirty = true;
	private static final Map<UUID, Pending> PENDING = new HashMap<>();
	private static MinecraftServer server;
	private static int nextId = 1;
	private static boolean defsDirty;
	private static long lastStateHash = Long.MIN_VALUE;
	private static int stateTickCounter;

	private AvoidServer() {
	}

	public static void init() {
		ServerLifecycleEvents.SERVER_STARTED.register(started -> {
			server = started;
			load(started);
			defsDirty = true;
			lastStateHash = Long.MIN_VALUE;
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(stopped -> {
			server = null;
			synchronized (CHAINS) {
				CHAINS.clear();
				ZONES.clear();
			}
			ZONE_RUNS.clear();
			ZONE_HOLDS.clear();
			snapshotDirty = true;
			PENDING.clear();
			lastStateHash = Long.MIN_VALUE;
		});
		ServerTickEvents.END_SERVER_TICK.register(AvoidServer::tick);
		ServerPlayConnectionEvents.JOIN.register((handler, sender, joined) -> {
			sendDefs(handler.getPlayer());
			sendState(handler.getPlayer());
		});
		ServerPlayConnectionEvents.DISCONNECT.register((handler, left) -> PENDING.remove(handler.getPlayer().getUUID()));

		RawPayload.registerC2S(CLICK_CHANNEL);
		RawPayload.registerS2C(DEFS_CHANNEL);
		RawPayload.registerS2C(STATE_CHANNEL);
		ServerPlayNetworking.registerGlobalReceiver(CLICK_CHANNEL, (payload, context) -> {
			FriendlyByteBuf buf = payload.buf();
			byte kind = buf.readByte();
			BlockPos pos = buf.readBlockPos();
			ServerPlayer player = context.player();
			context.server().execute(() -> onClick(player, kind, pos));
		});
	}

	// ---------------------------------------------------------------- 点击：建链 / 删链

	private static void onClick(ServerPlayer player, byte kind, BlockPos pos) {
		BlockState state = player.level().getBlockState(pos);
		boolean node = isRailNode(state);
		boolean light = isLight(state);
		if (!node && !light) {
			return;
		}
		if (kind == CLICK_REMOVE) {
			boolean changed = false;
			synchronized (CHAINS) {
				for (Iterator<Chain> iterator = CHAINS.iterator(); iterator.hasNext(); ) {
					Chain chain = iterator.next();
					if (node) {
						if (chain.entry.equals(pos) || chain.exit.equals(pos)) {
							iterator.remove();
							changed = true;
						}
					} else if (chain.hasLight(pos)) {
						chain.lights.remove(pos);
						if (chain.lights.isEmpty()) {
							iterator.remove();
						}
						changed = true;
					}
				}
			}
			if (changed) {
				snapshotDirty = true;
				defsDirty = true;
				saveLater();
			}
			PENDING.remove(player.getUUID());
			return;
		}
		Pending pending = PENDING.computeIfAbsent(player.getUUID(), key -> new Pending());
		if (node) {
			if (pending.entry == null) {
				pending.entry = pos;
			} else if (!pending.lights.isEmpty()) {
				commit(pending.entry, pos, pending.lights);
				PENDING.remove(player.getUUID());
			} else {
				// 还没点灯就换了个节点：直接把入口挪过去
				pending.entry = pos;
			}
			return;
		}
		if (pending.entry != null && !pending.lights.contains(pos)) {
			pending.lights.add(pos);
		}
	}

	private static void commit(BlockPos entry, BlockPos exit, List<BlockPos> lights) {
		synchronized (CHAINS) {
			for (Chain chain : CHAINS) {
				if (chain.entry.equals(entry) && chain.exit.equals(exit)) {
					// 同一条入口 / 出口再连一次：把新灯并进去，不重复建链
					for (BlockPos light : lights) {
						if (!chain.hasLight(light)) {
							chain.lights.add(light);
						}
					}
					defsDirty = true;
					snapshotDirty = true;
					saveLater();
					return;
				}
			}
			Chain chain = new Chain(nextId++, entry, exit);
			chain.lights.addAll(lights);
			CHAINS.add(chain);
		}
		defsDirty = true;
		snapshotDirty = true;
		saveLater();
	}

	private static boolean isRailNode(BlockState state) {
		String id = BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString();
		return id.equals("mtr:rail") || id.equals("mtr:rail_node") || SlabNodeSupport.isSlabNodeId(id);
	}

	/** 避让链能连的灯：本模组所有相位灯（含人行灯）。 */
	private static boolean isLight(BlockState state) {
		return state.getBlock() instanceof com.mzycab.mzyctransit.block.TrafficLightC3Block
				|| state.getBlock() instanceof com.mzycab.mzyctransit.block.TrafficLightStaticBlock;
	}

	// ---------------------------------------------------------------- 列车侧观察（模拟线程调用）

	/** 这盏灯是不是连过某条避让链（查询用；同一盏灯可以同时连红绿灯区间，两者互不排斥）。 */
	public static boolean usesLight(BlockPos pos) {
		synchronized (CHAINS) {
			for (Chain chain : CHAINS) {
				if (chain.hasLight(pos)) {
					return true;
				}
			}
		}
		return false;
	}

	/**
	 * 这盏灯此刻被避让接管后的相位，交给红绿灯区间决定“拦不拦车”。
	 *
	 * <p>同一盏灯可以同时连进红绿灯区间和避让区间：避让区间里一有车变红，红绿灯区间里的列车
	 * 就该停在这一端等它过去；避让的绿读秒阶段则照常放行。</p>
	 *
	 * <p><b>编码</b>与 {@link StopLink#PHASE_OFF} 等一一对应（0 灭 / 1 绿 / 2 黄 / 3 红），
	 * 合并规则和客户端渲染 {@code AvoidClient.displayAt} 保持一致：</p>
	 * <ul>
	 *   <li>区域避让的框优先于逐灯连线的链；</li>
	 *   <li>红是安全信息，压过灯自己的颜色；</li>
	 *   <li>框的绿 / 黄只接管<b>此刻本来就绿</b>的灯，接管后锁存到这一窗结束
	 *       （读秒读到一半不会因为灯自己的相位转黄 / 红而跳回去）；</li>
	 *   <li>链的绿 / 黄 / 红一律接管（这段区间就是按这条链建的，灯自己的相位让位）。</li>
	 * </ul>
	 *
	 * @param ownPhase 灯自己的相位（已含相位板 / 按钮分组 / 路口接管），编码同上
	 * @return 合并后的相位，编码同上
	 */
	public static int mergeLightPhase(ServerLevel level, BlockPos pos, int ownPhase) {
		if (level == null) {
			return ownPhase;
		}
		int zone = zonePhase(level, pos, ownPhase);
		if (zone >= 0) {
			return zone;
		}
		int best = -1;
		synchronized (CHAINS) {
			for (Chain chain : CHAINS) {
				if (chain.state == STATE_IDLE || !chain.hasLight(pos)) {
					continue;
				}
				if (chain.state > best) {
					best = chain.state;
				}
			}
		}
		return best < 0 ? ownPhase : best;
	}

	/** 区域避让那一层：这盏灯没被任何框接管时返回 -1。规则与客户端同一套（含锁存）。 */
	private static int zonePhase(ServerLevel level, BlockPos pos, int ownPhase) {
		final String dimension = DimensionIds.of(level);
		final Map<Long, Integer> holds = ZONE_HOLDS.computeIfAbsent(dimension,
				key -> new ConcurrentHashMap<>());
		final long key = pos.asLong();
		final Integer held = holds.get(key);
		int best = -1;
		int bestId = 0;
		for (CustomPhaseJunction.AvoidZone zone : CustomPhaseData.get(level).zones()) {
			if (!zone.contains(pos.getX(), pos.getZ())) {
				continue;
			}
			int state = zoneStateCode(zone.id());
			if (state <= STATE_IDLE) {
				continue;
			}
			// 更“红”的框优先；同级别时留在原来锁着的那个框上，不在重叠框之间来回切色
			boolean better = state > best || (state == best && held != null && held == zone.id());
			if (!better) {
				continue;
			}
			best = state;
			bestId = zone.id();
		}
		if (best < 0) {
			holds.remove(key);
			return -1;
		}
		// 绿 / 黄只接管本来就绿的灯；红 / 黄 / 灭的灯保持自己的颜色（红是安全信息）
		if ((best == STATE_GREEN || best == STATE_YELLOW) && held == null
				&& ownPhase != StopLink.PHASE_GREEN) {
			return -1;
		}
		holds.put(key, bestId);
		return best;
	}

	/** 某个避让区间这一 tick 的状态码；不在 {@link #ZONES} 里（空闲）返回 {@link #STATE_IDLE}。 */
	private static int zoneStateCode(int zoneId) {
		synchronized (CHAINS) {
			for (ZoneState zone : ZONES) {
				if (zone.zoneId == zoneId) {
					return zone.state;
				}
			}
		}
		return STATE_IDLE;
	}

	/** 拷贝一份链表给观察者（模拟线程用），链没变时直接复用上一份。 */
	public static List<Chain> chains() {
		if (snapshotDirty) {
			synchronized (CHAINS) {
				snapshot = new ArrayList<>(CHAINS);
				snapshotDirty = false;
			}
		}
		return snapshot;
	}

	/**
	 * 列车侧报点。
	 *
	 * @param zone 0 = 还没到节点 1，1 = 在区间里，2 = 已过节点 2
	 * @param etaEntryMillis 预计还有多久通过节点 1（毫秒，负数表示算不出）
	 * @param etaExitMillis  预计还有多久通过节点 2（毫秒，负数表示算不出）
	 */
	public static void observe(int chainId, long vehicleId, int zone, long etaEntryMillis, long etaExitMillis) {
		long now = System.currentTimeMillis();
		synchronized (CHAINS) {
			for (Chain chain : CHAINS) {
				if (chain.id != chainId) {
					continue;
				}
				if (zone == 0) {
					// 只在第一次进入 14 秒窗口时定下“通过节点 1 的时刻”，后续不再重置。
					// 同一辆车（同 vehicleId）只给一次倒计时：它停在入口前面时不会再重新触发一遍绿读秒。
					if (chain.triggerAt == 0L && !chain.servedVehicles.contains(vehicleId)
							&& etaEntryMillis >= 0L && etaEntryMillis <= LEAD_MILLIS) {
						chain.triggerAt = now + etaEntryMillis;
						chain.triggerVehicle = vehicleId;
						chain.previewEnd = 0L;
						chain.servedVehicles.add(vehicleId);
						if (chain.servedVehicles.size() > 16) {
							// 车被删掉时没人来通知，攒太多就清一次（最多再放一次多余的倒计时）
							chain.servedVehicles.clear();
							chain.servedVehicles.add(vehicleId);
						}
					}
					// 还没进区间也把“预计驶出”记下来：红灯最后那一秒就有数字可数。
					// 只往后推不往回拉，读数不会跳。
					if (etaExitMillis > 0L) {
						chain.previewEnd = Math.max(chain.previewEnd, now + etaExitMillis);
					}
				} else if (zone == 1) {
					// 第一次看见这辆车进区间：把红灯读秒锁在“预计驶出”这一刻；之后不再改，
					// 读秒才是平滑连续的。出口 ETA 这次没算出来（-1）就下一 tick 再试，不能整趟漏掉。
					chain.inside.put(vehicleId, now);
					if (!chain.lockedVehicles.contains(vehicleId) && etaExitMillis > 0L) {
						chain.redEnd = Math.max(chain.redEnd, now + etaExitMillis);
						// 进区间后驶出读秒以锁定的这份为准；提前算过的那个不该比它更晚
						chain.previewEnd = Math.max(chain.previewEnd, now + etaExitMillis);
						chain.lockedVehicles.add(vehicleId);
						if (chain.lockedVehicles.size() > 16) {
							chain.lockedVehicles.clear();
							chain.lockedVehicles.add(vehicleId);
						}
					}
				} else {
					chain.inside.remove(vehicleId);
					chain.lockedVehicles.remove(vehicleId);
					// 这一趟走完（驶出节点 2）：允许它下一次（或下一辆车）再放绿读秒
					chain.servedVehicles.remove(vehicleId);
					// 窗口是这辆车开的，就跟它一起收：否则它提前驶出后，状态机还会对着
					// “原定通过时刻”再补一段绿 → 黄 → 红，看起来就是“车开走了灯才开始表演”。
					if (chain.triggerVehicle == vehicleId) {
						chain.triggerVehicle = 0L;
						chain.triggerAt = 0L;
						if (chain.inside.isEmpty()) {
							// 区间清空：红读秒一起收掉，只留车尾那 1 秒安全余量
							chain.redEnd = 0L;
							chain.previewEnd = 0L;
							chain.exitHoldUntil = now + EXIT_HOLD_MILLIS;
						}
					}
				}
				return;
			}
		}
	}

	// ---------------------------------------------------------------- 每 tick：推状态

	private static void tick(MinecraftServer srv) {
		if (server == null) {
			return;
		}
		long now = System.currentTimeMillis();
		boolean changed = false;
		synchronized (CHAINS) {
			for (Chain chain : CHAINS) {
				// 超时没报点的车当作已经离开；它那份“已锁读秒”的记录一起清掉，
				// 否则同一辆车下次再进区间（同一个 vehicleId）就永远锁不上红读秒了。
				chain.inside.entrySet().removeIf(seen -> now - seen.getValue() > INSIDE_TIMEOUT_MILLIS);
				if (!chain.lockedVehicles.isEmpty()) {
					chain.lockedVehicles.removeIf(id -> !chain.inside.containsKey(id));
				}
				boolean insideAny = !chain.inside.isEmpty();
				long remaining = chain.triggerAt == 0L ? Long.MIN_VALUE : chain.triggerAt - now;

				// 这一 tick 刚驶出节点 2：再压 1 秒红（安全余量），然后才交回相位板
				if (!insideAny && chain.insideAny && chain.exitHoldUntil < now) {
					chain.exitHoldUntil = now + EXIT_HOLD_MILLIS;
				}

				// 红窗口终点：区间里有车 → 用锁存的读秒终点（数完就显示纯红，不再跳回去）；
				// 刚驶出 → 那 1 秒安全余量
				long redEnd = insideAny ? Math.max(chain.redEnd, now) : chain.exitHoldUntil;
				// ★ 红只由“真有车”决定（在区间里 / 刚驶出那 1 秒）。
				//   以前还看“红读秒终点是不是还没到”，于是一份残留的驶出 ETA 能把灯一直压在红上，
				//   下一趟车过来时窗口还在、redEnd 还是未来的，就读不到绿读秒、直接红。
				final boolean chainRed = insideAny || chain.exitHoldUntil > now;
				// 红读秒终点第一次出现时锁死：后面再有车把红延长，数字也不跳回去。
				// 锁的时候带上接近阶段已经报过的“预计驶出”，这样从尾巴那 1 秒接上去，数字只降不升。
				if (chainRed && chain.displayRedEnd == 0L && Math.max(redEnd, chain.previewEnd) > now) {
					chain.displayRedEnd = Math.max(redEnd, chain.previewEnd);
				} else if (!chainRed) {
					chain.displayRedEnd = 0L;
				}

				byte state;
				int green = 0;
				int red = 0;
				if (chain.triggerAt == 0L && !chainRed) {
					state = STATE_IDLE;
				} else if (chainRed) {
					// 红窗口优先：里面有车、刚红过、或两车之间绿灯不够 10 秒
					state = STATE_RED;
					red = chain.displayRedEnd > now
							? (int) Math.max(0L, Math.min(15L, (chain.displayRedEnd - now + 999L) / 1000L))
							: 0;
				} else if (remaining > YELLOW_MILLIS + 1000L) {
					state = STATE_GREEN;
					green = (int) Math.max(1L, Math.min(10L, (remaining - YELLOW_MILLIS - 1000L + 999L) / 1000L));
				} else if (remaining > 1000L) {
					state = STATE_YELLOW;
				} else {
					// 最后 1 秒：车头正要压线。这时已经知道它预计什么时候驶出，直接把这 1 秒
					// 算成“驶出倒计时”的开始，车一进区间就接着往下数 —— 不会没有数字，也不会从 1 跳到 15。
					state = STATE_RED;
					red = chain.previewEnd > now
							? (int) Math.max(1L, Math.min(15L, (chain.previewEnd - now + 999L) / 1000L))
							: 0;
				}
				// 车没进区间（可能被别的红灯拦在门外）或者已经驶出节点 2：
				// 到点后再给 1.5 秒余量（车头刚好压线的两 tick 不至于闪一下绿），
				// 区间里没车就立刻回到相位板，红色不会多挂。
				if (remaining <= -1_500L && !insideAny && !chainRed) {
					chain.triggerAt = 0L;
					chain.triggerVehicle = 0L;
					chain.redEnd = 0L;
					chain.exitHoldUntil = 0L;
					chain.displayRedEnd = 0L;
					chain.previewEnd = 0L;
					state = STATE_IDLE;
					green = 0;
					red = 0;
				}
				if (chain.state != state || chain.greenSeconds != green || chain.redSeconds != red
						|| chain.insideAny != insideAny) {
					chain.state = state;
					chain.greenSeconds = green;
					chain.redSeconds = red;
					chain.insideAny = insideAny;
					changed = true;
				}
			}
		}
		updateZones(now);
		if (defsDirty) {
			defsDirty = false;
			broadcastDefs();
		}
		stateTickCounter++;
		if (changed || stateTickCounter % 20 == 0) {
			long hash = stateHash();
			if (hash != lastStateHash) {
				lastStateHash = hash;
				broadcastState();
			}
		}
	}

	private static long stateHash() {
		long hash = 1125899906842597L;
		synchronized (CHAINS) {
			for (Chain chain : CHAINS) {
				hash = hash * 31L + chain.id;
				hash = hash * 31L + chain.state;
				hash = hash * 31L + chain.greenSeconds;
				hash = hash * 31L + chain.redSeconds;
				hash = hash * 31L + (chain.insideAny ? 1 : 0);
			}
			for (ZoneState zone : ZONES) {
				hash = hash * 31L + zone.zoneId;
				hash = hash * 31L + zone.state;
				hash = hash * 31L + zone.greenSeconds;
				hash = hash * 31L + zone.redSeconds;
			}
		}
		return hash;
	}

	/**
	 * 重算每个避让区间的状态（区域级避让）。
	 *
	 * <p>只有入口节点与出口节点<b>都在框内</b>的链算命中。命中后由 {@link #zoneState} 的锁存窗口
	 * 驱动：一窗一旦开始，窗口起点不再改，只会因为“又有车进框”把红往后延。</p>
	 *
	 * <p>顺带清掉已经被删掉的区间留下的窗口锁存。</p>
	 */
	private static void updateZones(long now) {
		// 没有任何避让链时，原逻辑也会得到空的 next/alive 并清空旧状态。
		// 直接走快速出口，避免未启用避让功能的存档每 tick 创建两个临时集合。
		if (server == null || CHAINS.isEmpty()) {
			ZONE_RUNS.clear();
			synchronized (CHAINS) {
				ZONES.clear();
			}
			return;
		}
		List<ZoneState> next = new ArrayList<>();
		Set<Integer> alive = new HashSet<>();
		for (ServerLevel level : server.getAllLevels()) {
			CustomPhaseData data = CustomPhaseData.get(level);
			// 避让区间完全独立于路口：直接遍历这张表
			for (CustomPhaseJunction.AvoidZone zone : data.zones()) {
				alive.add(zone.id());
				ZoneState state = zoneState(zone, now);
				if (state != null) {
					next.add(state);
				}
			}
		}
		ZONE_RUNS.keySet().removeIf(id -> !alive.contains(id));
		synchronized (CHAINS) {
			ZONES.clear();
			ZONES.addAll(next);
		}
	}

	/**
	 * 一个避让区间此刻的状态（锁存窗口）。
	 *
	 * <p>窗口从“框内某条链第一次进入 14 秒提前量（或已经有车在框里）”开始，{@code windowStart}
	 * 一旦定下就<b>不再重算</b>：后面再有车进入 14 秒窗口、或者某条链的窗口结束，都不会把绿读秒
	 * 起点往后挪。这样绿读秒只会 10→9→…→1，不会读到一半跳黄、也不会从红跳回绿。</p>
	 *
	 * <p>红只延长不缩短：框里还有车就把红顶到 {@code now+1}；另一列车锁了更晚的驶出时间也只延长
	 * 真实红时长，<b>显示用的红读秒终点第一次就锁死</b>，不会从 3 跳回 15，数完就保持纯红。</p>
	 */
	private static ZoneState zoneState(CustomPhaseJunction.AvoidZone zone, long now) {
		// 最多重来两次：当前窗结束、但下一趟车已经进窗口时，同 tick 就地开新窗，不吐空闲帧
		for (int attempt = 0; attempt < 3; attempt++) {
			long firstTrigger = Long.MAX_VALUE;
			long chainRedEnd = 0L;
			long previewEnd = 0L;
			boolean insideAny = false;
			boolean exitHoldAny = false;
			synchronized (CHAINS) {
				for (Chain chain : CHAINS) {
					// 两个前提：入口、出口都在框内，缺一个就不参与
					if (!zone.contains(chain.entry.getX(), chain.entry.getZ(), chain.exit.getX(), chain.exit.getZ())) {
						continue;
					}
					// 已经过了 1.5 秒余量的触发不再算“下一趟车”，否则窗口末尾会被旧时刻拖住
					if (chain.triggerAt > now - 1_500L) {
						firstTrigger = Math.min(firstTrigger, chain.triggerAt);
					}
					// 判定只看“车在不在链的入口↔出口之间”，不看“车在不在框里”：
					// 走过框、但走的是别的轨道（不在任何一条框内链的区间里）不算进入。
					if (!chain.inside.isEmpty()) {
						insideAny = true;
					}
					if (chain.exitHoldUntil > now) {
						exitHoldAny = true;
					}
					chainRedEnd = Math.max(chainRedEnd, Math.max(chain.redEnd, chain.exitHoldUntil));
					previewEnd = Math.max(previewEnd, chain.previewEnd);
				}
			}

			ZoneRun run = ZONE_RUNS.get(zone.id());
			if (run == null) {
				if (!insideAny && firstTrigger == Long.MAX_VALUE) {
					return null;
				}
				run = new ZoneRun();
				// 已经有车在框里就不等了，从“现在”开始压红；否则对着那趟车的通过时刻放绿读秒
				run.windowStart = firstTrigger == Long.MAX_VALUE ? now : firstTrigger;
				if (insideAny && run.windowStart > now) {
					run.windowStart = now;
				}
				run.redEnd = chainRedEnd;
				ZONE_RUNS.put(zone.id(), run);
			}

			// 锁存：窗口起点不动，红只往后延（这里的终点只用来出数字，不再决定红不红）
			run.redEnd = Math.max(run.redEnd, chainRedEnd);
			if (insideAny) {
				run.redEnd = Math.max(run.redEnd, now + 1L);
			}
			final long remaining = run.windowStart - now;
			// 通过前最后 1 秒：框里这趟车的预计驶出已经能算，红读秒就从这里开始数，
			// 车进框后接着往下数（不会“通过时没有读秒”，也不会从 1 跳到 15）
			if (remaining <= 1_000L && previewEnd > now) {
				run.redEnd = Math.max(run.redEnd, previewEnd);
			}
			// ★ 红只由“真有车”决定：框里链上有车 / 刚驶出那 1 秒 / 车头 1 秒内压线。
			//   注意最后这一条必须带下界：窗口早就走完（remaining 很负）时它不能再算红，
			//   否则这里永远 return 红、下面“窗口走完”的分支根本到不了，整框一辈子不绿。
			final boolean red = insideAny || exitHoldAny
					|| (remaining <= 1_000L && remaining > -1_500L);
			// 数字只在真的红着的时候锁，别让上一趟的终点在绿灯段被锁进显示
			if (red && run.displayRedEnd == 0L && run.redEnd > now) {
				run.displayRedEnd = run.redEnd;
			}

			ZoneState state = new ZoneState(zone.id());
			if (red) {
				state.state = STATE_RED;
				state.redSeconds = run.displayRedEnd > now
						? (int) Math.max(0L, Math.min(15L, (run.displayRedEnd - now + 999L) / 1000L))
						: 0;
				return state;
			}
			if (remaining > YELLOW_MILLIS + 1000L) {
				state.state = STATE_GREEN;
				state.greenSeconds = (int) Math.max(1L,
						Math.min(10L, (remaining - YELLOW_MILLIS - 1000L + 999L) / 1000L));
				return state;
			}
			if (remaining > 1000L) {
				state.state = STATE_YELLOW;
				return state;
			}

			// 这一窗彻底走完，移除窗口锁存；下一趟车可以开新窗。
			ZONE_RUNS.remove(zone.id());
			if (firstTrigger == Long.MAX_VALUE && !insideAny) {
				return null;
			}
			// 下一趟车已经在窗口里：同 tick 开新窗，别先吐一帧空闲（那会让灯闪回相位板）
		}
		return null;
	}

	private static void broadcastDefs() {
		if (server == null) {
			return;
		}
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			sendDefs(player);
		}
	}

	private static void broadcastState() {
		if (server == null) {
			return;
		}
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			sendState(player);
		}
	}

	private static void sendDefs(ServerPlayer player) {
		FriendlyByteBuf buf = PacketByteBufs.create();
		synchronized (CHAINS) {
			buf.writeVarInt(CHAINS.size());
			for (Chain chain : CHAINS) {
				buf.writeVarInt(chain.id);
				buf.writeBlockPos(chain.entry);
				buf.writeBlockPos(chain.exit);
				buf.writeVarInt(chain.lights.size());
				for (BlockPos light : chain.lights) {
					buf.writeBlockPos(light);
				}
			}
		}
		ServerPlayNetworking.send(player, RawPayload.of(DEFS_CHANNEL, buf));
	}

	private static void sendState(ServerPlayer player) {
		FriendlyByteBuf buf = PacketByteBufs.create();
		synchronized (CHAINS) {
			buf.writeVarInt(CHAINS.size());
			for (Chain chain : CHAINS) {
				buf.writeVarInt(chain.id);
				buf.writeByte(chain.state);
				buf.writeByte(chain.greenSeconds);
				buf.writeByte(chain.redSeconds);
				buf.writeByte(chain.insideAny ? 1 : 0);
			}
			buf.writeVarInt(ZONES.size());
			for (ZoneState zone : ZONES) {
				buf.writeVarInt(zone.zoneId);
				buf.writeByte(zone.state);
				buf.writeByte(zone.greenSeconds);
				buf.writeByte(zone.redSeconds);
			}
		}
		ServerPlayNetworking.send(player, RawPayload.of(STATE_CHANNEL, buf));
	}

	// ---------------------------------------------------------------- 持久化

	private static Path file(MinecraftServer srv) {
		return srv.getWorldPath(LevelResource.ROOT).resolve("mzycTransit-avoid.json");
	}

	private static void saveLater() {
		// 链的增删不频繁，直接存；和 StopBindingServer 一样走世界根目录
		if (server != null) {
			save(server);
		}
	}

	private static void load(MinecraftServer srv) {
		synchronized (CHAINS) {
			CHAINS.clear();
		}
		snapshotDirty = true;
		nextId = 1;
		Path path = file(srv);
		if (!Files.exists(path)) {
			return;
		}
		try {
			JsonObject root = JsonParser.parseString(Files.readString(path, StandardCharsets.UTF_8)).getAsJsonObject();
			JsonArray array = root.getAsJsonArray("chains");
			if (array == null) {
				return;
			}
			synchronized (CHAINS) {
				for (JsonElement element : array) {
					JsonObject entry = element.getAsJsonObject();
					BlockPos a = readPos(entry.getAsJsonArray("a"));
					BlockPos b = readPos(entry.getAsJsonArray("b"));
					if (a == null || b == null) {
						continue;
					}
					Chain chain = new Chain(nextId++, a, b);
					JsonArray lights = entry.getAsJsonArray("lights");
					if (lights != null) {
						for (JsonElement lightElement : lights) {
							BlockPos light = lightElement != null && lightElement.isJsonArray()
									? readPos(lightElement.getAsJsonArray()) : null;
							if (light != null) {
								chain.lights.add(light);
							}
						}
					}
					if (!chain.lights.isEmpty()) {
						CHAINS.add(chain);
					}
				}
			}
		} catch (IOException | RuntimeException exception) {
			MzycTransit.LOGGER.warn("读取避让区间失败，本次以空表启动", exception);
		}
		snapshotDirty = true;
	}

	private static void save(MinecraftServer srv) {
		JsonObject root = new JsonObject();
		JsonArray array = new JsonArray();
		synchronized (CHAINS) {
			for (Chain chain : CHAINS) {
				JsonObject entry = new JsonObject();
				entry.add("a", writePos(chain.entry));
				entry.add("b", writePos(chain.exit));
				JsonArray lights = new JsonArray();
				for (BlockPos light : chain.lights) {
					lights.add(writePos(light));
				}
				entry.add("lights", lights);
				array.add(entry);
			}
		}
		root.add("chains", array);
		try {
			Files.writeString(file(srv), root.toString(), StandardCharsets.UTF_8);
		} catch (IOException exception) {
			MzycTransit.LOGGER.warn("保存避让区间失败", exception);
		}
	}

	private static JsonArray writePos(BlockPos pos) {
		JsonArray array = new JsonArray();
		array.add(pos.getX());
		array.add(pos.getY());
		array.add(pos.getZ());
		return array;
	}

	private static BlockPos readPos(JsonArray array) {
		if (array == null || array.size() < 3) {
			return null;
		}
		return new BlockPos(array.get(0).getAsInt(), array.get(1).getAsInt(), array.get(2).getAsInt());
	}
}
