package com.mzycab.mzyctransit.mtr;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mzycab.mzyctransit.MzycTransit;
import com.mzycab.mzyctransit.traffic.CustomPhaseData;
import com.mzycab.mzyctransit.traffic.CustomPhaseJunction;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.fabricmc.fabric.api.networking.v1.PacketSender;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import com.mzycab.mzyctransit.net.RawPayload;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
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
	 * 绿灯最短时长：两列车之间能空出来的绿灯**不足 10 秒**时，干脆不放绿灯，
	 * 一直保持红灯到后一列车也驶出（避免绿灯只闪一下又变红）。
	 *
	 * <p>例：a 列车 1:10 驶出、b 列车 1:15 进区间 → 中间只有 5 秒绿灯 ⇒ 不给绿，红到 b 驶出。</p>
	 */
	private static final long GREEN_MIN_MILLIS = 10_000L;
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
		/** 还在区间里的车 → 最后一次被观察到的时刻。 */
		private final Map<Long, Long> inside = new HashMap<>();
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
		 * <p>只在<b>车窗真正开始</b>的那一刻锁一次（有车进来、或“绿灯不足 10 秒”把红顶出去），
		 * 之后一路往下数，<b>不会跟着 exitEta 每 tick 重算</b> —— 否则读秒会一会剩 1 秒、
		 * 一会又跳回 5 秒。</p>
		 */
		private long redEnd;
		/** 车刚驶出的那 1 秒安全余量：红到这个时刻再松开。 */
		private long exitHoldUntil;
		/** 上一次红灯结束的时刻，用来判断两车之间的绿灯够不够 10 秒。 */
		private long lastRedEnd;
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

	private static final List<Chain> CHAINS = new ArrayList<>();
	/** 区域避让的状态快照：每 tick 由链窗口现算，只有非空闲的区间才在里面。 */
	private static final List<ZoneState> ZONES = new ArrayList<>();
	/**
	 * 每个避让区间“红到什么时候”（绝对毫秒）—— 跨 tick 记住上一列车压出的红窗口。
	 *
	 * <p>只有它才能判断「两列车之间能空出多长绿灯」：上一列车驶出后链上的窗口就没了，
	 * 光看当前 tick 的链是看不出“刚刚才红过”的。</p>
	 */
	private static final Map<Integer, Long> ZONE_RED_HOLD = new ConcurrentHashMap<>();
	/** 上一 tick 处于红灯的区间 id（用来识别“红灯刚结束”的那一刻）。 */
	private static final Set<Integer> ZONE_RED_IDS = ConcurrentHashMap.newKeySet();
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
		if (kind != CLICK_REMOVE && light && StopBindingServer.usesLight(pos)) {
			// 互斥只到“灯”这一层：这盏灯已经连进红绿灯区间，避让这边不认这次点击；
			// 节点两边可以共用（同一段区间既是红绿灯区间又是避让区间）。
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
		return id.equals("mtr:rail") || id.equals("mtr:rail_node");
	}

	/** 避让链能连的灯：本模组所有相位灯（含人行灯）。 */
	private static boolean isLight(BlockState state) {
		return state.getBlock() instanceof com.mzycab.mzyctransit.block.TrafficLightC3Block
				|| state.getBlock() instanceof com.mzycab.mzyctransit.block.TrafficLightStaticBlock;
	}

	// ---------------------------------------------------------------- 列车侧观察（模拟线程调用）

	/** 给红绿灯区间做互斥用：这个位置是不是某条避让链连过的灯。 */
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
						chain.servedVehicles.add(vehicleId);
						if (chain.servedVehicles.size() > 16) {
							// 车被删掉时没人来通知，攒太多就清一次（最多再放一次多余的倒计时）
							chain.servedVehicles.clear();
						}
					}
				} else if (zone == 1) {
					// 第一次看见这辆车进区间：把红灯读秒锁在“预计驶出”这一刻。
					// 之后同一辆车的 exitEta 再抖动也不改锁存值，读秒才是平滑连续的。
					final boolean fresh = chain.inside.put(vehicleId, now) == null;
					if (fresh && etaExitMillis > 0L) {
						chain.redEnd = Math.max(chain.redEnd, now + etaExitMillis);
					}
				} else {
					chain.inside.remove(vehicleId);
					// 这一趟走完（驶出节点 2）：允许它下一次（或下一辆车）再放绿读秒
					chain.servedVehicles.remove(vehicleId);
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
				chain.inside.values().removeIf(seen -> now - seen > INSIDE_TIMEOUT_MILLIS);
				boolean insideAny = !chain.inside.isEmpty();
				long remaining = chain.triggerAt == 0L ? Long.MIN_VALUE : chain.triggerAt - now;

				// 这一 tick 刚驶出节点 2：再压 1 秒红（安全余量），然后才交回相位板
				if (!insideAny && chain.insideAny && chain.exitHoldUntil < now) {
					chain.exitHoldUntil = now + EXIT_HOLD_MILLIS;
				}

				// 红窗口终点：区间里有车 → 用锁存的读秒终点（数完就显示纯红，不再跳回去）；
				// 刚驶出 → 那 1 秒安全余量
				long redEnd = insideAny ? Math.max(chain.redEnd, now) : chain.exitHoldUntil;
				// ★ 绿灯不足 10 秒 → 不给绿：红窗口直接顶到这列车通过（+1.5 秒余量）
				if (chain.triggerAt != 0L && chain.lastRedEnd > 0L
						&& chain.triggerAt - chain.lastRedEnd < GREEN_MIN_MILLIS) {
					redEnd = Math.max(redEnd, chain.triggerAt + 1_500L);
					chain.redEnd = Math.max(chain.redEnd, redEnd);
				}
				final boolean chainRed = redEnd > now;

				byte state;
				int green = 0;
				int red = 0;
				if (chain.triggerAt == 0L) {
					state = STATE_IDLE;
				} else if (chainRed) {
					// 红窗口优先：里面有车、刚红过、或两车之间绿灯不够 10 秒
					state = STATE_RED;
					red = redEnd > now ? (int) Math.max(0L, Math.min(15L, (redEnd - now + 999L) / 1000L)) : 0;
				} else if (remaining > YELLOW_MILLIS + 1000L) {
					state = STATE_GREEN;
					green = (int) Math.max(1L, Math.min(10L, (remaining - YELLOW_MILLIS - 1000L + 999L) / 1000L));
				} else if (remaining > 1000L) {
					state = STATE_YELLOW;
				} else {
					state = STATE_RED;
					red = 1;
				}
				// 车没进区间（可能被别的红灯拦在门外）或者已经驶出节点 2：
				// 到点后再给 1.5 秒余量（车头刚好压线的两 tick 不至于闪一下绿），
				// 区间里没车就立刻回到相位板，红色不会多挂。
				if (remaining <= -1_500L && !insideAny && !chainRed) {
					chain.triggerAt = 0L;
					chain.redEnd = 0L;
					chain.exitHoldUntil = 0L;
					state = STATE_IDLE;
					green = 0;
					red = 0;
				}
				// 红灯变回不红的那一刻记下来：下一次来车离它不足 10 秒就不放绿
				if (chain.state == STATE_RED && state != STATE_RED) {
					chain.lastRedEnd = now;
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
	 * <p>只有入口节点与出口节点<b>都在框内</b>的链算命中；命中的链里取最早一次“通过节点 1”
	 * 作为绿读秒起点、最晚一次作为红灯收尾点，区间里还有车就继续压红。</p>
	 *
	 * <p>顺带清掉已经被删掉的区间留下的红窗口记忆。</p>
	 */
	private static void updateZones(long now) {
		List<ZoneState> next = new ArrayList<>();
		Set<Integer> alive = new HashSet<>();
		Set<Integer> prevRed = new HashSet<>(ZONE_RED_IDS);
		ZONE_RED_IDS.clear();
		if (server != null && !CHAINS.isEmpty()) {
			for (ServerLevel level : server.getAllLevels()) {
				CustomPhaseData data = CustomPhaseData.get(level);
				// 避让区间完全独立于路口：直接遍历这张表
				for (CustomPhaseJunction.AvoidZone zone : data.zones()) {
					alive.add(zone.id());
					ZoneState state = zoneState(zone, now, prevRed.contains(zone.id()));
					if (state != null) {
						next.add(state);
						if (state.state == STATE_RED) {
							ZONE_RED_IDS.add(zone.id());
						}
					}
				}
			}
		}
		ZONE_RED_HOLD.keySet().removeIf(id -> !alive.contains(id));
		synchronized (CHAINS) {
			ZONES.clear();
			ZONES.addAll(next);
		}
	}

	/**
	 * 一个避让区间此刻的状态。
	 *
	 * <p>先是“红灯口径”：区间里有车就一直红（红读秒取最晚驶出那辆）；车刚走完再挂 1.5 秒，
	 * 免得车头刚好压线的两 tick 闪一下绿。</p>
	 *
	 * <p><b>绿灯最少 10 秒：</b>上一列车驶出之后、下一列车进区间之前能空出来的绿灯如果不足
	 * {@link #GREEN_MIN_MILLIS}，这一段就不放绿灯了，直接一路红到后一列车也驶出
	 * （例：a 1:10 驶出、b 1:15 进区间 → 只有 5 秒 → 不给绿）。这段“红到什么时候”靠
	 * {@link #ZONE_RED_HOLD} 跨 tick 记住，否则上一列车一离开、链上的窗口就没了，看不出刚红过。</p>
	 */
	private static ZoneState zoneState(CustomPhaseJunction.AvoidZone zone, long now, boolean wasRed) {
		long first = Long.MAX_VALUE;
		long redUntil = 0L;
		synchronized (CHAINS) {
			for (Chain chain : CHAINS) {
				// 两个前提：入口、出口都在框内，缺一个就不参与
				if (!zone.contains(chain.entry.getX(), chain.entry.getZ(), chain.exit.getX(), chain.exit.getZ())) {
					continue;
				}
				if (chain.triggerAt != 0L) {
					first = Math.min(first, chain.triggerAt);
				}
				// 框里的红窗口直接用链上锁好的那份（含“刚驶出再压 1 秒”和“绿灯不足 10 秒”顶出的窗口），
				// 不在这里重新拿 exitEta 算，读秒才会一路往下数、不会跳来跳去。
				final long chainEnd = Math.max(chain.redEnd, chain.exitHoldUntil);
				if (chainEnd > redUntil) {
					redUntil = chainEnd;
				}
			}
		}

		long base = redUntil;
		// 上一次红灯结束的时刻（永远在过去）：下一列车离它不足 10 秒就不给绿
		final long lastRedEnd = ZONE_RED_HOLD.getOrDefault(zone.id(), 0L);
		if (first != Long.MAX_VALUE && lastRedEnd > 0L && first - lastRedEnd < GREEN_MIN_MILLIS) {
			base = Math.max(base, first + 1_500L);
		}

		final boolean red = base > now;
		if (!red && wasRed) {
			// 红灯刚结束：记下这一刻
			ZONE_RED_HOLD.put(zone.id(), now);
		}

		if (first == Long.MAX_VALUE && !red) {
			return null;
		}
		ZoneState state = new ZoneState(zone.id());
		if (red) {
			state.state = STATE_RED;
			state.redSeconds = base > now ? (int) Math.max(0L, Math.min(15L, (base - now + 999L) / 1000L)) : 0;
			return state;
		}
		final long untilFirst = first - now;
		if (untilFirst > YELLOW_MILLIS + 1000L) {
			state.state = STATE_GREEN;
			state.greenSeconds = (int) Math.max(1L,
					Math.min(10L, (untilFirst - YELLOW_MILLIS - 1000L + 999L) / 1000L));
		} else if (untilFirst > 1000L) {
			state.state = STATE_YELLOW;
		} else if (untilFirst > -1_500L) {
			// 马上（1 秒内）通过：绿灯还没走完的尾巴，按红 1 秒收尾
			state.state = STATE_RED;
			state.redSeconds = 1;
		} else {
			// 车早就过了、也没有下一列车：交回相位板
			return null;
		}
		return state;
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
