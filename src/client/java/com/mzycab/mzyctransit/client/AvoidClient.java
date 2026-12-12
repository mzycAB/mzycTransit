package com.mzycab.mzyctransit.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mzycab.mzyctransit.block.Display;
import com.mzycab.mzyctransit.mtr.AvoidServer;
import com.mzycab.mzyctransit.mtr.AvoidZoneItems;
import com.mzycab.mzyctransit.traffic.CustomPhaseJunction;
import com.mzycab.mzyctransit.mtr.SlabNodeSupport;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 避让区间的客户端：收链的定义与状态、画橙 / 青 / 蓝线、让链上的灯面临时压过相位板。
 *
 * <p>线色：常态橙；<b>整条「节点 → 这盏灯」落在某个避让区间框里时变青</b>（框内的灯由区域接管，
 * 一眼能看出这条线归哪个框管）；有列车在区间里（服务端说 inside）变蓝（蓝优先）。
 * 「节点 a → 节点 b」那条轨道线不受框的影响，照旧橙 / 蓝。
 * 轨道上那条线横移 0.44 格，比红绿灯区间的 0.30 更靠右，两者贴在一起也不会互相压住。</p>
 */
public final class AvoidClient {
	/** 轨道线偏移：红绿灯区间是 0.30，这里 0.44。 */
	private static final float RAIL_EDGE_OFFSET = 0.44F;
	private static final double RENDER_RANGE_SQR = 128.0D * 128.0D;

	private static final float[] LINE_ORANGE = { 1.0F, 0.52F, 0.12F };
	private static final float[] LINE_BLUE = { 0.20F, 0.52F, 1.0F };
	/** 落在避让区间框内的「节点 → 灯」线：青色（与橙、蓝都能区分开）。 */
	private static final float[] LINE_CYAN = { 0.15F, 0.85F, 0.90F };

	/** 一条链的静态定义。 */
	private record Chain(int id, BlockPos entry, BlockPos exit, List<BlockPos> lights) {
	}

	/** 一条链的运行时状态。 */
	private static final class State {
		private byte state = AvoidServer.STATE_IDLE;
		private int green;
		private int red;
		private boolean inside;
	}

	private static final List<Chain> chains = new ArrayList<>();
	private static final Map<Integer, State> states = new ConcurrentHashMap<>();
	/** 灯 → 它参与的链（同一条轨道反向镜像会有两条，取最“红”的那个）。 */
	private static final Map<Long, List<Integer>> byLight = new ConcurrentHashMap<>();
	/**
	 * 已经被避让接管、还没交回的灯：灯 → 接管它的框 id。
	 *
	 * <p>接管要<b>锁存到这段避让结束</b>：灯自己的相位中途从绿走到黄 / 红时不能把它踢回相位板，
	 * 否则读秒读到一半会突然变成黄 / 红，看起来就是“跳色”。</p>
	 */
	private static final Map<Long, Integer> zoneHold = new ConcurrentHashMap<>();
	/** 逐灯连线同样锁存：只要还有一条链在工作就不把灯交回相位板。 */
	private static final Set<Long> chainHold = ConcurrentHashMap.newKeySet();
	/** 区域避让：键 = 避让区间 id，值 = {状态, 绿读秒, 红读秒}。 */
	private static final Map<Integer, byte[]> zones = new ConcurrentHashMap<>();
	/** 正在连的入口节点（鼠标点下第一个节点时记下，提交 / 换节点 / 取消时更新）。 */
	private static BlockPos pendingEntry;
	/** 已经点过的灯：每点一盏就多一条“入口节点 → 这盏灯”的预览线，不等节点 2 提交。 */
	private static final List<BlockPos> pendingLights = new ArrayList<>();

	private AvoidClient() {
	}

	public static void init() {
		ClientPlayNetworking.registerGlobalReceiver(AvoidServer.DEFS_CHANNEL, (payload, context) -> {
			FriendlyByteBuf buf = payload.buf();
			int count = buf.readVarInt();
			List<Chain> received = new ArrayList<>(count);
			for (int i = 0; i < count; i++) {
				int id = buf.readVarInt();
				BlockPos entry = buf.readBlockPos();
				BlockPos exit = buf.readBlockPos();
				int lightCount = buf.readVarInt();
				List<BlockPos> lights = new ArrayList<>(lightCount);
				for (int j = 0; j < lightCount; j++) {
					lights.add(buf.readBlockPos());
				}
				received.add(new Chain(id, entry, exit, lights));
			}
			context.client().execute(() -> {
				chains.clear();
				chains.addAll(received);
				byLight.clear();
				for (Chain chain : chains) {
					for (BlockPos light : chain.lights()) {
						byLight.computeIfAbsent(light.asLong(), key -> new ArrayList<>()).add(chain.id());
					}
				}
				// 服务端已经收下这条链：预览线功成身退（没提交的那半截也一并清掉，以服务端为准）
				pendingEntry = null;
				pendingLights.clear();
				// 链表变了：锁存关系作废，下一次渲染重新按“此刻为绿”判
				chainHold.clear();
			});
		});

		ClientPlayNetworking.registerGlobalReceiver(AvoidServer.STATE_CHANNEL, (payload, context) -> {
			FriendlyByteBuf buf = payload.buf();
			int count = buf.readVarInt();
			Map<Integer, byte[]> received = new java.util.HashMap<>();
			for (int i = 0; i < count; i++) {
				int id = buf.readVarInt();
				byte state = buf.readByte();
				byte green = buf.readByte();
				byte red = buf.readByte();
				byte inside = buf.readByte();
				received.put(id, new byte[] { state, green, red, inside });
			}
			int zoneCount = buf.readVarInt();
			Map<Integer, byte[]> receivedZones = new java.util.HashMap<>();
			for (int i = 0; i < zoneCount; i++) {
				int zoneId = buf.readVarInt();
				byte state = buf.readByte();
				byte green = buf.readByte();
				byte red = buf.readByte();
				receivedZones.put(zoneId, new byte[] { state, green, red });
			}
			context.client().execute(() -> {
				zones.clear();
				zones.putAll(receivedZones);
				for (Map.Entry<Integer, byte[]> entry : received.entrySet()) {
					State state = states.computeIfAbsent(entry.getKey(), key -> new State());
					byte[] value = entry.getValue();
					state.state = value[0];
					state.green = value[1] & 0xFF;
					state.red = value[2] & 0xFF;
					state.inside = value[3] != 0;
				}
			});
		});

		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
			chains.clear();
			states.clear();
			byLight.clear();
			zones.clear();
			zoneHold.clear();
			chainHold.clear();
			pendingEntry = null;
			pendingLights.clear();
		});

		UseBlockCallback.EVENT.register((player, world, hand, hitResult) -> {
			if (!world.isClientSide() || player != Minecraft.getInstance().player) {
				return InteractionResult.PASS;
			}
			ItemStack stack = player.getItemInHand(hand);
			if (stack.isEmpty()) {
				return InteractionResult.PASS;
			}
			String id = BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
			boolean connector = id.endsWith(":" + AvoidZoneItems.CONNECTOR_ID);
			boolean remover = id.endsWith(":" + AvoidZoneItems.REMOVER_ID);
			if (!connector && !remover) {
				return InteractionResult.PASS;
			}
			BlockPos pos = hitResult.getBlockPos();
			BlockState state = world.getBlockState(pos);
			boolean light = isLight(state);
			if (!light && !isRailNode(state)) {
				return InteractionResult.PASS;
			}
			if (!remover && light && StopBindingClient.usesLight(pos)) {
				// 互斥只到“灯”：这盏灯已经连进红绿灯区间，避让这边点了没反应；
				// 节点可以两边共用（同一段区间既是红绿灯区间，又是避让区间）。
				return InteractionResult.SUCCESS;
			}
			if (remover) {
				pendingEntry = null;
				pendingLights.clear();
			} else if (light) {
				// 预览：点一盏灯就立刻多一条“节点 1 → 这盏灯”的线，不等节点 2 提交
				if (pendingEntry != null && !pendingLights.contains(pos)) {
					pendingLights.add(pos);
				}
			} else if (pendingEntry == null || pendingLights.isEmpty()) {
				// 还没点灯就换了个节点：入口跟着挪
				pendingEntry = pos;
			} else {
				// 点到了第二个节点：链交给服务端提交，预览先收掉（提交成功后服务端会推 defs）
				pendingEntry = null;
				pendingLights.clear();
			}
			FriendlyByteBuf buf = PacketByteBufs.create();
			buf.writeByte(remover ? AvoidServer.CLICK_REMOVE : AvoidServer.CLICK_CONNECT);
			buf.writeBlockPos(pos);
			ClientPlayNetworking.send(com.mzycab.mzyctransit.net.RawPayload.of(AvoidServer.CLICK_CHANNEL, buf));
			if (light) {
				// 点灯只是给避让链选灯，吃掉这次交互（别让灯被按下去、也别影响别的物品）
				return InteractionResult.SUCCESS;
			}
			// 点轨道节点：递给物品自己 —— 这两件是 MTR 信号连接器 / 删除器的复制品（橙色），
			// 于是“点节点 a → … → 点节点 b”会同时把这段轨道建成 / 拆掉一段橙色信号区间，
			// 和白色红绿灯区间那套的表现一致。没装 MTR 时物品是普通 Item，放行也不会有副作用。
			return InteractionResult.PASS;
		});

		WorldRenderEvents.AFTER_TRANSLUCENT.register(AvoidClient::render);
	}

	private static boolean isRailNode(BlockState state) {
		String id = BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString();
		return id.equals("mtr:rail") || id.equals("mtr:rail_node") || SlabNodeSupport.isSlabNodeId(id);
	}

	private static boolean isLight(BlockState state) {
		return state.getBlock() instanceof com.mzycab.mzyctransit.block.TrafficLightC3Block
				|| state.getBlock() instanceof com.mzycab.mzyctransit.block.TrafficLightStaticBlock;
	}

	/**
	 * 这盏灯当前该不该被避让区间接管。
	 *
	 * <p>避让只“接”此刻本来就是绿的灯（红 / 黄 / 关不动，{@code phaseDisplay == null} 的独立灯照常参与）；
	 * 但一旦接上就<b>锁存到这段避让结束</b>：中途它自己的相位走到黄 / 红也不交回相位板，
	 * 否则读秒读到一半会被自己相位的黄 / 红顶掉，看起来就是“跳黄 / 跳绿”。</p>
	 *
	 * @param phaseDisplay 相位板这一刻的输出，可为 null
	 * @return 非 null 时优先于相位板输出；null = 交回相位板
	 */
	public static Display displayAt(BlockPos pos, Display phaseDisplay) {
		final long key = pos.asLong();
		// 区域优先于连线
		Display zone = zoneDisplayAt(pos, phaseDisplay, key);
		if (zone != null) {
			return zone;
		}
		List<Integer> ids = byLight.get(key);
		if (ids == null || ids.isEmpty()) {
			chainHold.remove(key);
			return null;
		}
		Display result = null;
		int best = AvoidServer.STATE_IDLE;
		for (int id : ids) {
			State state = states.get(id);
			if (state == null || state.state == AvoidServer.STATE_IDLE) {
				continue;
			}
			// 两条镜像链同时触发：红 > 黄 > 绿
			if (state.state > best) {
				best = state.state;
				result = switch (state.state) {
					case AvoidServer.STATE_GREEN -> Display.greenWith(Math.max(1, Math.min(10, state.green)));
					case AvoidServer.STATE_YELLOW -> Display.YELLOW;
					case AvoidServer.STATE_RED -> state.red > 0 ? Display.redWith(state.red) : Display.RED;
					default -> null;
				};
			}
		}
		if (result != null) {
			chainHold.add(key);
		} else {
			chainHold.remove(key);
		}
		return result;
	}

	/**
	 * 区域避让：这盏灯落在某个“正在工作的避让区间”里就按区间的状态亮。
	 *
	 * <p>避让区间**完全独立于路口**：只看矩形，不看灯在哪个路口里。框与框重叠时取最“红”的那个；
	 * 同级别时留在原来那个框上，不在重叠框之间来回切色。</p>
	 *
	 * <p><b>绿 / 黄只接管此刻本来就绿的灯</b>：那一盏本来在相位板上停红灯的灯，避让期间不会被拉成
	 * 绿色读秒，它保持自己的红 / 黄不变。真到列车进区间（框变红）时，红是安全信息，框里所有灯
	 * 一起变红，绿的灯也跟着红。</p>
	 *
	 * <p>接管之后锁存到这段避让结束：它自己的相位中途走到黄 / 红也不交回，否则读秒读到一半会被
	 * 自己相位的颜色顶掉。解除避让（框回到空闲）时立刻交回相位板。</p>
	 */
	private static Display zoneDisplayAt(BlockPos pos, Display phaseDisplay, long key) {
		if (zones.isEmpty()) {
			zoneHold.remove(key);
			return null;
		}
		final Integer held = zoneHold.get(key);
		// 一次扫完所有罩着这盏灯、还在工作的框：红 > 黄 > 绿；同级别优先留在原来那个框上
		int bestState = AvoidServer.STATE_IDLE;
		int bestId = 0;
		int bestGreen = 0;
		int bestRed = 0;
		for (CustomPhaseJunction.AvoidZone zone : CustomPhaseClientData.zones()) {
			if (!zone.contains(pos.getX(), pos.getZ())) {
				continue;
			}
			byte[] value = zones.get(zone.id());
			if (value == null || value[0] == AvoidServer.STATE_IDLE) {
				continue;
			}
			// 只有“更红”的框，或者同级别里原来锁着的那个框，才能拿到这盏灯
			final boolean better = value[0] > bestState
					|| (value[0] == bestState && held != null && zone.id() == held);
			if (!better) {
				continue;
			}
			bestState = value[0];
			bestId = zone.id();
			bestGreen = value[1] & 0xFF;
			bestRed = value[2] & 0xFF;
		}
		if (bestState == AvoidServer.STATE_IDLE) {
			// 罩着它的框都交回相位板了：解除锁存
			zoneHold.remove(key);
			return null;
		}
		// 绿 / 黄阶段：只接管本来就绿的灯（或已经锁存中的灯）。
		// 本来停红灯的灯保持红，不会被拉成“绿 + 倒计时”；黄同理，保持它自己的颜色。
		if ((bestState == AvoidServer.STATE_GREEN || bestState == AvoidServer.STATE_YELLOW)
				&& held == null && phaseDisplay != null && !phaseDisplay.isGreenFamily()) {
			return null;
		}
		zoneHold.put(key, bestId);
		return switch (bestState) {
			case AvoidServer.STATE_GREEN -> Display.greenWith(Math.max(1, Math.min(10, bestGreen)));
			case AvoidServer.STATE_YELLOW -> Display.YELLOW;
			case AvoidServer.STATE_RED -> bestRed > 0 ? Display.redWith(bestRed) : Display.RED;
			default -> null;
		};
	}

	/** 这盏灯是不是已经连进某条避让链（互斥只到“灯”，节点两边可以共用）。 */
	public static boolean usesLight(BlockPos pos) {
		return byLight.containsKey(pos.asLong());
	}

	// ---------------------------------------------------------------- 绘制

	private static void render(WorldRenderContext context) {
		if (context.consumers() == null || (chains.isEmpty() && pendingLights.isEmpty())) {
			return;
		}
		Minecraft minecraft = Minecraft.getInstance();
		if (minecraft.player == null || minecraft.level == null) {
			return;
		}
		// 和红绿灯区间线同一套：手上没拿轨道相关物品（连接器 / 移除器 / 刷子 / 信号灯…）就整条隐藏。
		// 避让工具本身就是信号修改器的复制品，拿起它自然能看见线。
		if (!StopBindingClient.showsSectionLines()) {
			return;
		}
		Vec3 camera = context.camera().getPosition();
		VertexConsumer buffer = context.consumers().getBuffer(RenderType.lines());
		PoseStack matrices = new PoseStack();
		PoseStack.Pose pose = matrices.last();
		BlockPos playerPos = minecraft.player.blockPosition();

		for (Chain chain : chains) {
			if (chain.entry().distSqr(playerPos) > RENDER_RANGE_SQR
					&& chain.exit().distSqr(playerPos) > RENDER_RANGE_SQR) {
				continue;
			}
			State state = states.get(chain.id());
			final boolean inside = state != null && state.inside;
			float[] rgb = inside ? LINE_BLUE : LINE_ORANGE;

			// 轨道上的那条线：比红绿灯区间更靠右，跟着弯轨走。框不影响它（照旧橙 / 蓝）
			float[] rail = StopBindingClient.railPolyline(chain.entry(), chain.exit());
			StopBindingClient.drawPolyline(buffer, pose, camera, rail, RAIL_EDGE_OFFSET, rgb);

			// 每盏灯只画一条「入口节点 → 这盏灯」：不画 灯→灯、灯→出口，
			// 也不画「出口节点 → 灯」，否则同一盏灯被两头各拉一条，线太乱。
			// 整条线（节点与这盏灯）都落在某个避让区间框里时改画青色；列车在区间里时仍按蓝色。
			for (BlockPos light : chain.lights()) {
				final float[] color = inside ? LINE_BLUE
						: (insideAnyZone(chain.entry(), light) ? LINE_CYAN : LINE_ORANGE);
				StopBindingClient.drawLine(buffer, pose, camera, chain.entry(), light, color);
			}
		}

		// 正在连的这一条：点一盏灯就立刻画一条「入口节点 → 这盏灯」，不等节点 2 提交
		if (pendingEntry != null) {
			for (BlockPos light : pendingLights) {
				final float[] color = insideAnyZone(pendingEntry, light) ? LINE_CYAN : LINE_ORANGE;
				StopBindingClient.drawLine(buffer, pose, camera, pendingEntry, light, color);
			}
		}
	}

	/** 这条「节点 → 灯」线是否整条落在某个避让区间框内（两个端点都在框内即算）。 */
	private static boolean insideAnyZone(BlockPos from, BlockPos to) {
		for (CustomPhaseJunction.AvoidZone zone : CustomPhaseClientData.zones()) {
			if (zone.contains(from.getX(), from.getZ(), to.getX(), to.getZ())) {
				return true;
			}
		}
		return false;
	}
}
