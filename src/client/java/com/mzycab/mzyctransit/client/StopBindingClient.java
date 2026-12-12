package com.mzycab.mzyctransit.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mzycab.mzyctransit.MzycTransit;
import com.mzycab.mzyctransit.block.Display;
import com.mzycab.mzyctransit.block.GreenFlash;
import com.mzycab.mzyctransit.block.TrafficLightC3Block;
import com.mzycab.mzyctransit.block.TrafficLightC3StaticBlock;
import com.mzycab.mzyctransit.block.TrafficLightPlanBlock;
import com.mzycab.mzyctransit.block.TrafficLightR2PlanBlock;
import com.mzycab.mzyctransit.mtr.CopiedSignalItems;
import com.mzycab.mzyctransit.mtr.SlabNodeSupport;
import com.mzycab.mzyctransit.mtr.StopBindingServer;
import com.mzycab.mzyctransit.mtr.StopLink;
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
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 红绿灯阻塞区间的客户端：把手持<b>本模组复制的</b>彩色信号连接器/移除器（{@link CopiedSignalItems}）
 * 的右键转成四连点事件，并在手持“能显示轨道”的物品时把绑好的区间画出来。
 *
 * <p>复制品本身就是“点两个轨道节点 → 给中间那段轨道染色”，所以这里
 * <b>不抢它的点击</b>：只旁听同一个右键，把“节点 / 红绿灯”按顺序报给服务端，
 * 让复制品照常把区间建出来，服务端只负责记住哪盏灯管这一段。MTR 原版的连接器/移除器
 * 不再被本模组旁听，也不再被塞任何 NBT，点红绿灯不会有任何反应。</p>
 *
 * <p>绘制：沿区间轨道折线画左右两条平行线（跟着弯轨走），颜色取当前灯色（红/黄/绿/灭）；
 * 再从每盏绑定的灯拉一条直线到它那一端的节点，颜色取区间本身的染色（信号连接器的颜色）。</p>
 */
public final class StopBindingClient {
	private static final List<Section> sections = new ArrayList<>();
	/** 区间折线缓存：key = A ⊕ rot(B)。 */
	private static final ConcurrentHashMap<Long, float[]> polylines = new ConcurrentHashMap<>();
	/** 区间线颜色只有连接器色板中的少数固定值，解码一次后复用，避免每帧重复分配数组。 */
	private static final Map<Integer, float[]> lineColors = new HashMap<>();

	/** {@link #offsetLine} 的横移结果缓冲（渲染线程专用，按需扩容）。 */
	private static float[] shiftedPoints = new float[0];

	/** 两条边线离轨道中心线的横向距离（格）。 */
	private static final float EDGE_OFFSET = 0.30F;
	/** 边线抬高，避免与轨道面重合闪烁。 */
	private static final float EDGE_LIFT = 0.12F;
	/** 超过这个距离（格）就不再绘制。 */
	private static final double RENDER_RANGE_SQR = 96.0D * 96.0D;

	private static long lastClickTick = Long.MIN_VALUE;
	private static byte lastClickKind = -1;
	private static BlockPos lastClickPos;
	private static net.minecraft.world.InteractionHand lastClickHand = net.minecraft.world.InteractionHand.MAIN_HAND;
	/** 四连点进行到一半时的“已选节点 / 红绿灯”，点到哪一步就先画到哪一步。 */
	private static BlockPos pendingA;
	private static BlockPos pendingLight;
	private static BlockPos pendingB;
	private static int pendingColor;

	private StopBindingClient() {
	}

	private record Section(BlockPos nodeA, BlockPos nodeB, int color, int phase,
			List<BlockPos> lightsA, List<BlockPos> lightsB) {

		/** 两端都绑了同一盏灯，这段区间才真的会拦车（也就是“这个方向有限制”）。 */
		private boolean restricting() {
			for (BlockPos light : lightsA) {
				if (lightsB.contains(light)) {
					return true;
				}
			}
			return false;
		}
	}

	/**
	 * 两次整表同步是否还描述同一组轨道端点。
	 *
	 * <p>相位同步会重发整份绑定表，但轨道几何没有因此变化；此时必须保留折线缓存，
	 * 否则每次灯色变化都会在下一帧重新扫描并采样全部 MTR 轨道。</p>
	 */
	private static boolean sameRails(List<Section> before, List<Section> after) {
		if (before.size() != after.size()) {
			return false;
		}
		for (int i = 0; i < before.size(); i++) {
			Section oldSection = before.get(i);
			Section newSection = after.get(i);
			if (!oldSection.nodeA().equals(newSection.nodeA())
					|| !oldSection.nodeB().equals(newSection.nodeB())) {
				return false;
			}
		}
		return true;
	}

	public static void init() {
		ClientPlayNetworking.registerGlobalReceiver(StopBindingServer.SYNC_CHANNEL,
				(client, handler, buf, sender) -> {
					int count = buf.readVarInt();
					List<Section> received = new ArrayList<>(count);
					for (int i = 0; i < count; i++) {
						BlockPos a = buf.readBlockPos();
						BlockPos b = buf.readBlockPos();
						int color = buf.readVarInt();
						int phase = buf.readByte();
						int countA = buf.readVarInt();
						List<BlockPos> lightsA = new ArrayList<>(countA);
						for (int j = 0; j < countA; j++) {
							lightsA.add(buf.readBlockPos());
						}
						int countB = buf.readVarInt();
						List<BlockPos> lightsB = new ArrayList<>(countB);
						for (int j = 0; j < countB; j++) {
							lightsB.add(buf.readBlockPos());
						}
						received.add(new Section(a, b, color, phase, lightsA, lightsB));
					}
					client.execute(() -> {
						// 相位变化只需要更新 Section.phase；轨道端点没变时保留折线缓存。
						// 只有新区间、删区间或端点改道才重采样，避免灯色一跳就整批重建几何。
						boolean railsChanged = !sameRails(sections, received);
						sections.clear();
						sections.addAll(received);
						if (railsChanged) {
							polylines.clear();
						}
					});
				});

		ClientPlayNetworking.registerGlobalReceiver(StopBindingServer.PENDING_CHANNEL,
				(client, handler, buf, sender) -> {
					BlockPos a = buf.readBoolean() ? buf.readBlockPos() : null;
					BlockPos light = buf.readBoolean() ? buf.readBlockPos() : null;
					BlockPos b = buf.readBoolean() ? buf.readBlockPos() : null;
					int color = buf.readInt();
					client.execute(() -> {
						pendingA = a;
						pendingLight = light;
						pendingB = b;
						pendingColor = color;
					});
				});

		net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents.DISCONNECT.register(
				(handler, client) -> {
					pendingA = null;
					pendingLight = null;
					pendingB = null;
					pendingColor = 0;
					sections.clear();
					polylines.clear();
					shiftedPoints = new float[0];
				});

		UseBlockCallback.EVENT.register((player, world, hand, hitResult) -> {
			if (!world.isClientSide() || player != Minecraft.getInstance().player) {
				return InteractionResult.PASS;
			}
			Minecraft minecraft = Minecraft.getInstance();
			if (minecraft.level == null) {
				return InteractionResult.PASS;
			}
			ItemStack stack = player.getItemInHand(hand);
			String id = itemId(stack);
			boolean connector = isSignalConnector(id);
			boolean remover = isSignalRemover(id);
			if (!connector && !remover) {
				return InteractionResult.PASS;
			}
			BlockPos pos = hitResult.getBlockPos();
			BlockState state = minecraft.level.getBlockState(pos);
			byte kind = -1;
			if (isLight(state)) {
				kind = remover ? StopBindingServer.CLICK_REMOVE_LIGHT : StopBindingServer.CLICK_LIGHT;
			} else if (isRailNode(state)) {
				kind = remover ? StopBindingServer.CLICK_REMOVE_NODE : StopBindingServer.CLICK_NODE;
			} else if (state.getBlock() instanceof com.mzycab.mzyctransit.block.ManualButton) {
				// 相位 6：连接器把灯和本模组的手动按钮配成一组；移除器则是“点灯 → 点按钮”删掉这条线
				kind = remover ? StopBindingServer.CLICK_REMOVE_BUTTON : StopBindingServer.CLICK_BUTTON;
			}
			if (kind >= 0) {
				if (!remover && kind == StopBindingServer.CLICK_LIGHT && AvoidClient.usesLight(pos)) {
					// 互斥只到“灯”：这盏灯已被避让链占用，吃掉这次交互，既不上报也不让
					// MTR 的连接器去给轨道染色 —— 表现就是“点了没反应”。
					// 节点两边可以共用，所以点节点不拦。
					return InteractionResult.SUCCESS;
				}
				// 物品自己的选点（MTR 基类的 pos 标签）完全交给物品自己维护：
				// 连接器“节点→灯→节点”时 pos 要一直停在节点 a 上，第四下才有区间可建，
				// 因此这里不碰任何 NBT，只把点击报给服务端。
				send(kind, pos, hand);
			}
			if (kind == StopBindingServer.CLICK_BUTTON || kind == StopBindingServer.CLICK_REMOVE_BUTTON) {
				// 点本模组按钮只是“选端点”（连线或删线），不能把这颗按钮按下去：直接吃掉这次交互，
				// 原版的 useItemOn 不会再发出去，按钮不会亮、也不会给红石信号。
				return InteractionResult.SUCCESS;
			}
			// 始终放行：染色/去色与建区间仍由复制品自己（MTR 的物品逻辑）做。
			// 原版按钮不归上面任何一支管，工具点它就走普通右键，按钮照常按下。
			return InteractionResult.PASS;
		});

		WorldRenderEvents.AFTER_TRANSLUCENT.register(StopBindingClient::render);
	}

	private static String itemId(ItemStack stack) {
		if (stack.isEmpty()) {
			return "";
		}
		return itemId(stack.getItem());
	}

	private static String itemId(net.minecraft.world.item.Item item) {
		return BuiltInRegistries.ITEM.getKey(item).toString();
	}

	/** {@link #showsRails} 的按物品缓存（物品数量有限，用身份表即可）。 */
	private static final java.util.Map<net.minecraft.world.item.Item, Boolean> SHOWS_RAILS_CACHE =
			new java.util.IdentityHashMap<>();

	/** 本模组复制的信号连接器（{@code mzyctransit:signal_connector_<颜色>}）。 */
	private static boolean isSignalConnector(String id) {
		return id.startsWith(CopiedSignalItems.CONNECTOR_PREFIX);
	}

	/** 本模组复制的信号移除器（{@code mzyctransit:signal_remover_<颜色>}）。 */
	private static boolean isSignalRemover(String id) {
		return id.startsWith(CopiedSignalItems.REMOVER_PREFIX);
	}

	/** 手上拿着的东西要不要画“灯 ↔ 按钮”的连线预览（连接器、移除器、红绿灯刷子）。 */
	public static boolean showsLinkItems() {
		Minecraft minecraft = Minecraft.getInstance();
		if (minecraft.player == null) {
			return false;
		}
		return isLinkTool(minecraft.player.getMainHandItem()) || isLinkTool(minecraft.player.getOffhandItem());
	}

	/**
	 * 手上拿着“轨道相关物品”时才画区间线（连接器、移除器、刷子、信号灯、站台方块…），
	 * 空手就整条隐藏。
	 *
	 * <p>判定和 MTR 显示轨道细节一致；避让线也用这一条，两个系统一起显示 / 一起隐藏。</p>
	 */
	public static boolean showsSectionLines() {
		Minecraft minecraft = Minecraft.getInstance();
		if (minecraft.player == null) {
			return false;
		}
		return showsRails(minecraft.player.getMainHandItem()) || showsRails(minecraft.player.getOffhandItem());
	}

	/**
	 * 是不是“连线用的工具”。只按注册名判断：复制品是 MTR 的 {@code ItemSignalModifier}，
	 * 继承链不一定对得上 {@code ItemNodeModifierBase}，靠类名判断会漏掉（线就画不出来）。
	 */
	private static boolean isLinkTool(ItemStack stack) {
		if (stack.isEmpty()) {
			return false;
		}
		if (MzycTransit.TRAFFIC_LIGHT_BRUSH != null && stack.is(MzycTransit.TRAFFIC_LIGHT_BRUSH)) {
			return true;
		}
		String id = itemId(stack);
		return isSignalConnector(id) || isSignalRemover(id);
	}

	/**
	 * MTR 的轨道节点方块（注册名 {@code mtr:rail} / {@code mtr:rail_node}），
	 * 加上隔壁 MBM 的半砖节点（{@code mtrslab:slab_node} / {@code mtrslab:slab_node3}）。
	 */
	private static boolean isRailNode(BlockState state) {
		String id = BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString();
		return id.equals("mtr:rail") || id.equals("mtr:rail_node") || SlabNodeSupport.isSlabNodeId(id);
	}

	/**
	 * 节点在世界里的高度（方块中心）：普通节点 {@code y + 0.5}，压在半砖上的半砖节点再下沉 0.5 格。
	 *
	 * <p>MBM 只改 MTR 的 {@code RailMath#getPositionY}，本模组自己画的「灯 → 节点」连线与
	 * 没有轨道数据时的两点直线不经过那里，所以要在这里单独补上，线才不会飘在轨道上方半格。</p>
	 */
	private static float nodeCenterY(BlockPos node) {
		return node.getY() + 0.5F + SlabNodeSupport.offsetAtF(Minecraft.getInstance().level, node);
	}

	/** 本模组的红绿灯方块（相位灯 + 静态展示灯；人行灯不参与列车区间，相位 6 的人行灯除外）。 */
	private static boolean isLight(BlockState state) {
		return (state.getBlock() instanceof TrafficLightC3Block
				&& !(state.getBlock() instanceof TrafficLightR2PlanBlock))
				|| state.getBlock() instanceof com.mzycab.mzyctransit.block.Phase6Light
				|| state.getBlock() instanceof TrafficLightC3StaticBlock;
	}

	/**
	 * 和 MTR 自己“显示轨道细节”的判定一致（{@code RenderRails.isHoldingRailRelated}）：
	 * 节点修改器（轨道/信号连接器、信号移除器、站台门、电梯按钮、站名方块…）、刷子、
	 * 信号灯、臂板信号机、轨道节点、站台方块。
	 *
	 * <p>MTR 的类是按中间名编译的，直接 {@code instanceof} 会编译不过，所以按类名走继承链判断。</p>
	 */
	private static boolean showsRails(ItemStack stack) {
		if (stack.isEmpty()) {
			return false;
		}
		// 判定只取决于物品本身（注册名 / 类继承链 / 对应方块），与堆叠数据无关；
		// 每帧两只手各问一次，走一遍继承链 + registry key 太浪费，按物品缓存。
		final net.minecraft.world.item.Item item = stack.getItem();
		final Boolean cached = SHOWS_RAILS_CACHE.get(item);
		if (cached != null) {
			return cached;
		}
		final boolean value = computeShowsRails(item);
		SHOWS_RAILS_CACHE.put(item, value);
		return value;
	}

	private static boolean computeShowsRails(net.minecraft.world.item.Item item) {
		// 本模组自己的连接器/移除器先按注册名认：它们可能是 MTR 的类，也可能是不装 MTR 时
		// 本模组自己的工具物品 —— 后者既不继承 MTR、Block.byItem 又只是空气，靠类名认不出来，线就画不出来。
		final String ownId = itemId(item);
		if (ownId.startsWith(CopiedSignalItems.CONNECTOR_PREFIX)
				|| ownId.startsWith(CopiedSignalItems.REMOVER_PREFIX)) {
			return true;
		}
		// 隔壁 MBM 的半砖节点物品：它也是轨道节点，MTR 的判定认（BlockNode 子类），
		// 但 MTR 3 那套类名不在下面的名单里，这里按注册名直接放行。
		if (SlabNodeSupport.isSlabNodeId(ownId)) {
			return true;
		}
		try {
			if (inherits(item.getClass(), "org.mtr.mod.item.ItemNodeModifierBase")
					|| inherits(item.getClass(), "org.mtr.mod.item.ItemBrush")) {
				return true;
			}
			Class<?> block = net.minecraft.world.level.block.Block.byItem(item).getClass();
			return inherits(block, "org.mtr.mod.block.BlockSignalLightBase")
					|| inherits(block, "org.mtr.mod.block.BlockSignalSemaphoreBase")
					|| inherits(block, "org.mtr.mod.block.BlockNode")
					|| inherits(block, "org.mtr.mod.block.PlatformHelper");
		} catch (Throwable ignored) {
			return ownId.equals("mtr:rail") || ownId.equals("mtr:rail_remover") || ownId.equals("mtr:brush")
					|| ownId.startsWith("mtr:rail_connector") || ownId.startsWith("mtr:signal_")
					|| ownId.startsWith(CopiedSignalItems.CONNECTOR_PREFIX)
					|| ownId.startsWith(CopiedSignalItems.REMOVER_PREFIX);
		}
	}

	/** 这个类（或它的父类/接口）是不是 {@code name}。只看名字，避免触碰 MTR 的中间名类型。 */
	private static boolean inherits(Class<?> type, String name) {
		if (type == null) {
			return false;
		}
		if (type.getName().equals(name)) {
			return true;
		}
		if (inherits(type.getSuperclass(), name)) {
			return true;
		}
		for (Class<?> parent : type.getInterfaces()) {
			if (inherits(parent, name)) {
				return true;
			}
		}
		return false;
	}

	private static void send(byte kind, BlockPos pos, net.minecraft.world.InteractionHand hand) {
		Minecraft minecraft = Minecraft.getInstance();
		long now = minecraft.level == null ? 0L : minecraft.level.getGameTime();
		if (now == lastClickTick && kind == lastClickKind && pos.equals(lastClickPos) && hand == lastClickHand) {
			// 主手/副手各触发一次回调时只发一次
			return;
		}
		lastClickTick = now;
		lastClickKind = kind;
		lastClickPos = pos;
		lastClickHand = hand;
		FriendlyByteBuf buf = PacketByteBufs.create();
		buf.writeByte(kind);
		buf.writeBlockPos(pos);
		buf.writeByte(hand == net.minecraft.world.InteractionHand.OFF_HAND ? 1 : 0);
		ClientPlayNetworking.send(StopBindingServer.CLICK_CHANNEL, buf);
	}

	// ---------------------------------------------------------------- MTR 轨道访问（全部兜底）

	/**
	 * 区间折线：优先找“两端正好是 A、B 两个节点”的那根轨道直接采样；找不到再退回
	 * 同轨截取 / 沿节点串轨，最后退化成两点直线。
	 */
	private static float[] polyline(Section section) {
		long key = key(section.nodeA(), section.nodeB());
		float[] cached = polylines.get(key);
		if (cached != null) {
			return cached;
		}
		float[] built = null;
		if (mtrAvailable()) {
			try {
				built = MtrRails.sectionPolyline(section.nodeA(), section.nodeB());
			} catch (Throwable ignored) {
				built = null;
			}
		}
		if (built == null || built.length < 6) {
			built = new float[] {
					section.nodeA().getX() + 0.5F, section.nodeA().getY() + 0.62F
							+ SlabNodeSupport.offsetAtF(Minecraft.getInstance().level, section.nodeA()),
					section.nodeA().getZ() + 0.5F,
					section.nodeB().getX() + 0.5F, section.nodeB().getY() + 0.62F
							+ SlabNodeSupport.offsetAtF(Minecraft.getInstance().level, section.nodeB()),
					section.nodeB().getZ() + 0.5F };
		}
		polylines.put(key, built);
		return built;
	}

	private static long key(BlockPos a, BlockPos b) {
		return a.asLong() ^ Long.rotateLeft(b.asLong(), 32);
	}

	private static boolean mtrChecked;
	private static boolean mtrReady;

	private static boolean mtrAvailable() {
		if (!mtrChecked) {
			mtrChecked = true;
			mtrReady = net.fabricmc.loader.api.FabricLoader.getInstance().isModLoaded("mtr");
		}
		return mtrReady;
	}

	// ---------------------------------------------------------------- 绘制

	private static void render(WorldRenderContext context) {
		if (context.consumers() == null) {
			return;
		}
		Minecraft minecraft = Minecraft.getInstance();
		if (minecraft.player == null || minecraft.level == null) {
			return;
		}
		if (!showsSectionLines()) {
			return;
		}
		if (sections.isEmpty() && pendingLight == null) {
			return;
		}
		Vec3 camera = context.camera().getPosition();
		VertexConsumer buffer = context.consumers().getBuffer(RenderType.lines());
		// 这里的模型视图矩阵已经是相机变换本身，位姿必须给单位矩阵、坐标按“世界坐标 - 相机位置”传。
		PoseStack matrices = new PoseStack();
		PoseStack.Pose pose = matrices.last();
		BlockPos playerPos = minecraft.player.blockPosition();

		for (Section section : sections) {
			if (section.nodeA().distSqr(playerPos) > RENDER_RANGE_SQR
					&& section.nodeB().distSqr(playerPos) > RENDER_RANGE_SQR) {
				continue;
			}
			// 边线：只画“有效限制”的方向，且默认只画行进方向右侧那一条；
			// 反方向也有限制时，两条边线才都画（各用各自方向的灯色）。
			if (section.restricting()) {
				Section mirror = find(section.nodeB(), section.nodeA());
				boolean twoSided = mirror != null && mirror.restricting();
				// 双向都有限制时只让 A 端坐标较小的一条负责画，避免重复
				if (!twoSided || section.nodeA().asLong() <= section.nodeB().asLong()) {
					float[] points = polyline(section);
					offsetLine(buffer, pose, camera, points, EDGE_OFFSET, edgeColor(section, context.tickDelta()));
					if (twoSided) {
						offsetLine(buffer, pose, camera, points, -EDGE_OFFSET, edgeColor(mirror, context.tickDelta()));
					}
				}
			}

			// 灯 → 节点：颜色用区间本身的染色，不是灯色
			float[] block = rgbOf(section.color());
			for (BlockPos light : section.lightsA()) {
				connectorLine(buffer, pose, camera, light, section.nodeA(), block);
			}
			for (BlockPos light : section.lightsB()) {
				connectorLine(buffer, pose, camera, light, section.nodeB(), block);
			}
		}

		// 还没提交的四连点：点到“节点 → 红绿灯”这一步就先画出这条线，不用等区间建好。
		// 已经是正式线的（灯在这一端的灯表里）就交给上面的循环画，这里不再重复画一条，
		// 免得上一步的预览线在删线之后还挂在屏幕上。
		// 预览线只认“两个目标都还在”的画：灯或节点被拆掉后，服务端会清掉这一步，
		// 客户端这一层再兜一次底，避免拆灯之后那条线还留在空气上。
		if (pendingLight != null && stillLight(minecraft.level, pendingLight)) {
			float[] rgb = rgbOf(pendingColor);
			if (pendingA != null && stillNode(minecraft.level, pendingA) && !hasLine(pendingLight, pendingA)) {
				connectorLine(buffer, pose, camera, pendingLight, pendingA, rgb);
			}
			if (pendingB != null && stillNode(minecraft.level, pendingB) && !hasLine(pendingLight, pendingB)) {
				connectorLine(buffer, pose, camera, pendingLight, pendingB, rgb);
			}
		}
	}

	/** 避让区间用：这个位置是不是本模组红绿灯区间绑过的灯（互斥只到灯，节点两边可共用）。 */
	public static boolean usesLight(BlockPos pos) {
		for (Section section : sections) {
			if (section.lightsA().contains(pos) || section.lightsB().contains(pos)) {
				return true;
			}
		}
		return false;
	}

	// ---------------------------------------------------------------- 避让区间用的公共绘制入口

	/** 避让区间用：A→B 的轨道折线（缓存；没装 MTR 就直接连直线）。 */
	static float[] railPolyline(BlockPos a, BlockPos b) {
		long cacheKey = key(a, b);
		float[] cached = polylines.get(cacheKey);
		if (cached != null) {
			return cached;
		}
		float[] built = null;
		if (mtrAvailable()) {
			try {
				built = MtrRails.sectionPolyline(a, b);
			} catch (Throwable ignored) {
				built = null;
			}
		}
		if (built == null || built.length < 6) {
			built = new float[] {
					a.getX() + 0.5F, a.getY() + 0.62F + SlabNodeSupport.offsetAtF(Minecraft.getInstance().level, a),
					a.getZ() + 0.5F,
					b.getX() + 0.5F, b.getY() + 0.62F + SlabNodeSupport.offsetAtF(Minecraft.getInstance().level, b),
					b.getZ() + 0.5F };
		}
		polylines.put(cacheKey, built);
		return built;
	}

	/** 避让区间用：把折线横移 {@code offset} 格画出来（和红绿灯区间的边线同一套画法）。 */
	static void drawPolyline(VertexConsumer buffer, PoseStack.Pose pose, Vec3 camera, float[] points, float offset,
			float[] rgb) {
		offsetLine(buffer, pose, camera, points, offset, rgb);
	}

	/** 避让区间用：两个方块中心之间的一条线。 */
	static void drawLine(VertexConsumer buffer, PoseStack.Pose pose, Vec3 camera, BlockPos from, BlockPos to,
			float[] rgb) {
		connectorLine(buffer, pose, camera, from, to, rgb);
	}

	/** 这个位置还是不是本模组的红绿灯（区块没加载就不画）。 */	private static boolean stillLight(net.minecraft.world.level.Level level, BlockPos pos) {
		return level.isLoaded(pos) && isLight(level.getBlockState(pos));
	}

	/** 这个位置还是不是 MTR 的区间节点。 */
	private static boolean stillNode(net.minecraft.world.level.Level level, BlockPos pos) {
		return level.isLoaded(pos) && isRailNode(level.getBlockState(pos));
	}

	/** 这盏灯是否已经作为正式线连在这个节点上了。 */
	private static boolean hasLine(BlockPos light, BlockPos node) {
		for (Section section : sections) {
			if (section.nodeA().equals(node) && section.lightsA().contains(light)) {
				return true;
			}
			if (section.nodeB().equals(node) && section.lightsB().contains(light)) {
				return true;
			}
		}
		return false;
	}

	/** 找同一根轨道反方向的绑定（B→A）。 */
	private static Section find(BlockPos a, BlockPos b) {
		for (Section section : sections) {
			if (section.nodeA().equals(a) && section.nodeB().equals(b)) {
				return section;
			}
		}
		return null;
	}

	/** 灯色对应的线颜色。共享常量：渲染每帧都会取，不要再每次新建数组。 */
	private static final float[] LINE_GREEN = { 0.25F, 1.0F, 0.40F };
	private static final float[] LINE_YELLOW = { 1.0F, 0.85F, 0.15F };
	private static final float[] LINE_RED = { 1.0F, 0.22F, 0.22F };
	private static final float[] LINE_OFF = { 0.62F, 0.62F, 0.62F };

	/** 灯当前颜色的 RGB：绿 / 黄 / 红 / 灭（灰）。 */
	private static float[] phaseColor(int phase) {
		return switch (phase) {
			case StopLink.PHASE_GREEN -> LINE_GREEN;
			case StopLink.PHASE_YELLOW -> LINE_YELLOW;
			case StopLink.PHASE_RED -> LINE_RED;
			default -> LINE_OFF;
		};
	}

	/**
	 * 轨道边线的颜色：绿灯最后 3 秒的闪烁阶段，线要和灯一起灭。
	 *
	 * <p>不闪的时候直接用服务端同步来的相位色；绿相位再额外看一眼绑在这条区间上的
	 * 有效绿灯（两端都绑了的那些）是否全都处在「灭」的半段——只要还有一盏亮着，线就保持绿色。</p>
	 */
	private static float[] edgeColor(Section section, float partialTick) {
		return lineDark(section, partialTick) ? phaseColor(StopLink.PHASE_OFF) : phaseColor(section.phase());
	}

	/** 这条绿线此刻是否该跟着灯一起灭（只有绿相位且所有有效绿灯都在闪烁的灭段才返回 true）。 */
	private static boolean lineDark(Section section, float partialTick) {
		if (section.phase() != StopLink.PHASE_GREEN) {
			return false;
		}
		final net.minecraft.world.level.Level level = Minecraft.getInstance().level;
		if (level == null) {
			return false;
		}
		final long gameTime = level.getGameTime();
		boolean anyGreen = false;
		for (BlockPos pos : section.lightsA()) {
			if (!section.lightsB().contains(pos)) {
				continue;
			}
			if (!(level.getBlockState(pos).getBlock() instanceof TrafficLightPlanBlock plan)) {
				continue;
			}
			Display display = CustomPhaseClientData.displayAt(level, pos, gameTime);
			int remaining;
			if (display != null) {
				remaining = CustomPhaseClientData.greenRemainingAt(level, pos, gameTime);
			} else {
				// 相位 6 的灯按按钮分组算，走带位置的版本；其余灯与 phaseOf 等价
				display = plan.phaseAt(level, pos, gameTime);
				remaining = plan.greenRemainingAt(level, pos, gameTime);
			}
			if (!display.isGreenFamily()) {
				continue;
			}
			anyGreen = true;
			if (!GreenFlash.isDark(remaining - partialTick)) {
				// 还有一盏绿灯在亮（不是闪烁的灭段）：线保持绿色
				return false;
			}
		}
		return anyGreen;
	}

	/** 阻塞区间颜色（信号连接器的染色）；未知时用中性灰。相同颜色只创建一次数组。 */
	private static float[] rgbOf(int color) {
		return lineColors.computeIfAbsent(color, StopBindingClient::decodeRgb);
	}

	private static float[] decodeRgb(int color) {
		if (color == 0) {
			return new float[] { 0.72F, 0.74F, 0.78F };
		}
		return new float[] {
				((color >> 16) & 0xFF) / 255.0F,
				((color >> 8) & 0xFF) / 255.0F,
				(color & 0xFF) / 255.0F };
	}

	/**
	 * 沿折线整体横移 {@code offset} 格后连成一条线（弯轨按每个点的切线取法线）。
	 *
	 * <p>横移结果写进复用缓冲 {@link #shiftedPoints}，按需扩容：这条线每帧每段都要重算一次，
	 * 每次都新建数组会在渲染线程上持续制造垃圾。只在客户端渲染线程使用，不可重入。</p>
	 */
	private static void offsetLine(VertexConsumer buffer, PoseStack.Pose pose, Vec3 camera, float[] points,
			float offset, float[] rgb) {
		int count = points.length / 3;
		if (count < 2) {
			return;
		}
		float[] shifted = shiftedPoints;
		if (shifted.length < points.length) {
			shifted = new float[Math.max(points.length, shifted.length * 2)];
			shiftedPoints = shifted;
		}
		for (int i = 0; i < count; i++) {
			int prev = Math.max(0, i - 1);
			int next = Math.min(count - 1, i + 1);
			float dx = points[next * 3] - points[prev * 3];
			float dz = points[next * 3 + 2] - points[prev * 3 + 2];
			float length = (float) Math.sqrt(dx * dx + dz * dz);
			float nx;
			float nz;
			if (length < 1.0E-4F) {
				nx = 1.0F;
				nz = 0.0F;
			} else {
				nx = -dz / length;
				nz = dx / length;
			}
			shifted[i * 3] = points[i * 3] + nx * offset;
			shifted[i * 3 + 1] = points[i * 3 + 1] + EDGE_LIFT;
			shifted[i * 3 + 2] = points[i * 3 + 2] + nz * offset;
		}
		for (int i = 0; i + 1 < count; i++) {
			line(buffer, pose, camera, rgb[0], rgb[1], rgb[2], 0.95F,
					shifted[i * 3], shifted[i * 3 + 1], shifted[i * 3 + 2],
					shifted[(i + 1) * 3], shifted[(i + 1) * 3 + 1], shifted[(i + 1) * 3 + 2]);
		}
	}

	/** 灯方块中心 → 节点方块中心的一条直线（半砖节点跟着下沉半格）。 */
	private static void connectorLine(VertexConsumer buffer, PoseStack.Pose pose, Vec3 camera, BlockPos light,
			BlockPos node, float[] rgb) {
		line(buffer, pose, camera, rgb[0], rgb[1], rgb[2], 0.8F,
				light.getX() + 0.5F, light.getY() + 0.5F, light.getZ() + 0.5F,
				node.getX() + 0.5F, nodeCenterY(node), node.getZ() + 0.5F);
	}

	private static void line(VertexConsumer buffer, PoseStack.Pose pose, Vec3 camera, float r, float g, float b,
			float alpha, float x1, float y1, float z1, float x2, float y2, float z2) {
		float dx = x2 - x1;
		float dy = y2 - y1;
		float dz = z2 - z1;
		float length = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
		if (length < 0.0001F) {
			return;
		}
		float nx = dx / length;
		float ny = dy / length;
		float nz = dz / length;
		buffer.vertex(pose.pose(), x1 - (float) camera.x, y1 - (float) camera.y, z1 - (float) camera.z)
				.color(r, g, b, alpha).normal(pose.normal(), nx, ny, nz).endVertex();
		buffer.vertex(pose.pose(), x2 - (float) camera.x, y2 - (float) camera.y, z2 - (float) camera.z)
				.color(r, g, b, alpha).normal(pose.normal(), nx, ny, nz).endVertex();
	}

	/** 内部的 MTR 访问层：单独成类，未安装 MTR 时连类都不会被加载。 */
	private static final class MtrRails {
		private MtrRails() {
		}

		/** 区间折线：优先“A、B 就是同一根轨道的两个端点”，否则退回通用串轨。 */
		static float[] sectionPolyline(BlockPos a, BlockPos b) {
			var data = org.mtr.mod.client.MinecraftClientData.getInstance();
			float[] direct = sameRail(data, a, b);
			if (direct != null) {
				return direct;
			}
			return polyline(a, b);
		}

		/** 找两端正好是 A、B（顺序不限）的那根轨道，按 A→B 采样。 */
		private static float[] sameRail(org.mtr.mod.client.MinecraftClientData data, BlockPos a, BlockPos b) {
			for (Object railObject : data.rails) {
				var rail = (org.mtr.core.data.Rail) railObject;
				double length = rail.railMath.getLength();
				if (length <= 0.0001D) {
					continue;
				}
				var start = rail.railMath.getPosition(0.0D, false);
				var end = rail.railMath.getPosition(length, false);
				boolean forward = nearNode(start, a) && nearNode(end, b);
				boolean backward = nearNode(start, b) && nearNode(end, a);
				if (!forward && !backward) {
					continue;
				}
				int samples = Math.max(2, (int) Math.min(600, Math.ceil(length * 4.0D)));
				float[] result = new float[(samples + 1) * 3];
				for (int i = 0; i <= samples; i++) {
					double t = backward ? 1.0D - (double) i / samples : (double) i / samples;
					var vector = rail.railMath.getPosition(length * t, false);
					result[i * 3] = (float) vector.x();
					result[i * 3 + 1] = (float) vector.y();
					result[i * 3 + 2] = (float) vector.z();
				}
				return result;
			}
			return null;
		}

		private static boolean nearNode(org.mtr.core.tool.Vector vector, BlockPos pos) {
			double dx = vector.x() - (pos.getX() + 0.5D);
			double dy = vector.y() - (pos.getY() + 0.5D);
			double dz = vector.z() - (pos.getZ() + 0.5D);
			return dx * dx + dy * dy + dz * dz <= 4.0D;
		}

		/** 通用折线：同一根轨道上截取 A→B 之间的部分，其次沿节点串轨。 */
		static float[] polyline(BlockPos a, BlockPos b) {
			var data = org.mtr.mod.client.MinecraftClientData.getInstance();
			float[] clipped = clippedPolyline(data, a, b);
			if (clipped != null) {
				return clipped;
			}
			return chainedPolyline(data, a, b);
		}

		/** 同一根轨道上截取 A→B 之间的折线；A、B 不在同一根轨道上时返回 null。 */
		private static float[] clippedPolyline(org.mtr.mod.client.MinecraftClientData data, BlockPos a, BlockPos b) {
			double tolerance = 1.5D * 1.5D;
			for (Object railObject : data.rails) {
				var rail = (org.mtr.core.data.Rail) railObject;
				double length = rail.railMath.getLength();
				if (length <= 0.0001D) {
					continue;
				}
				int samples = Math.max(2, (int) Math.min(400, Math.ceil(length * 4.0D)));
				List<float[]> points = new ArrayList<>(samples + 1);
				int indexA = -1;
				int indexB = -1;
				double bestA = Double.MAX_VALUE;
				double bestB = Double.MAX_VALUE;
				for (int i = 0; i <= samples; i++) {
					var vector = rail.railMath.getPosition(length * i / samples, false);
					float[] point = new float[] { (float) vector.x(), (float) vector.y(), (float) vector.z() };
					points.add(point);
					double distanceA = distanceSqr(point, a);
					double distanceB = distanceSqr(point, b);
					if (distanceA < bestA) {
						bestA = distanceA;
						indexA = i;
					}
					if (distanceB < bestB) {
						bestB = distanceB;
						indexB = i;
					}
				}
				if (indexA < 0 || indexB < 0 || bestA > tolerance || bestB > tolerance || indexA == indexB) {
					continue;
				}
				int from = Math.min(indexA, indexB);
				int to = Math.max(indexA, indexB);
				List<float[]> section = new ArrayList<>(points.subList(from, to + 1));
				if (indexA > indexB) {
					section = reversed(section);
				}
				if (section.size() < 2) {
					continue;
				}
				float[] result = new float[section.size() * 3];
				for (int i = 0; i < section.size(); i++) {
					float[] point = section.get(i);
					result[i * 3] = point[0];
					result[i * 3 + 1] = point[1];
					result[i * 3 + 2] = point[2];
				}
				return result;
			}
			return null;
		}

		/** 老算法：A、B 都是节点端点时，沿轨道图把中间的轨串起来采样。 */
		private static float[] chainedPolyline(org.mtr.mod.client.MinecraftClientData data, BlockPos a, BlockPos b) {
			List<Object> chain = new ArrayList<>();
			BlockPos cursor = a;
			for (int guard = 0; guard < 48 && !cursor.equals(b); guard++) {
				Object found = null;
				BlockPos next = null;
				for (Object railObject : data.rails) {
					if (chain.contains(railObject)) {
						continue;
					}
					BlockPos[] ends = endpoints(railObject);
					if (ends == null) {
						continue;
					}
					if (ends[0].equals(cursor)) {
						found = railObject;
						next = ends[1];
					} else if (ends[1].equals(cursor)) {
						found = railObject;
						next = ends[0];
					}
				}
				if (found == null) {
					return null;
				}
				chain.add(found);
				cursor = next;
				if (cursor.equals(b)) {
					break;
				}
			}
			if (!cursor.equals(b) || chain.isEmpty()) {
				return null;
			}

			List<float[]> points = new ArrayList<>();
			for (Object railObject : chain) {
				var rail = (org.mtr.core.data.Rail) railObject;
				double length = rail.railMath.getLength();
				if (length <= 0.0001D) {
					continue;
				}
				int samples = Math.max(2, (int) Math.ceil(length * 4.0D));
				List<float[]> row = new ArrayList<>(samples + 1);
				for (int i = 0; i <= samples; i++) {
					var vector = rail.railMath.getPosition(length * i / samples, false);
					row.add(new float[] { (float) vector.x(), (float) vector.y(), (float) vector.z() });
				}
				// 保证与上一段首尾相接：接不上就把这一段倒过来
				if (!points.isEmpty()) {
					float[] tail = points.get(points.size() - 1);
					float[] head = row.get(0);
					float[] last = row.get(row.size() - 1);
					if (distance(tail, head) > distance(tail, last)) {
						row = reversed(row);
					}
				}
				points.addAll(row);
			}
			if (points.size() < 2) {
				return null;
			}
			float[] result = new float[points.size() * 3];
			for (int i = 0; i < points.size(); i++) {
				float[] point = points.get(i);
				result[i * 3] = point[0];
				result[i * 3 + 1] = point[1];
				result[i * 3 + 2] = point[2];
			}
			return result;
		}

		private static double distanceSqr(float[] point, BlockPos pos) {
			double dx = point[0] - (pos.getX() + 0.5D);
			double dy = point[1] - (pos.getY() + 0.5D);
			double dz = point[2] - (pos.getZ() + 0.5D);
			return dx * dx + dy * dy + dz * dz;
		}

		private static BlockPos[] endpoints(Object railObject) {
			var rail = (org.mtr.core.data.Rail) railObject;
			double length = rail.railMath.getLength();
			var start = new org.mtr.core.data.Position(rail.railMath.getPosition(0.0D, false));
			var end = new org.mtr.core.data.Position(rail.railMath.getPosition(length, false));
			return new BlockPos[] {
					new BlockPos((int) start.getX(), (int) start.getY(), (int) start.getZ()),
					new BlockPos((int) end.getX(), (int) end.getY(), (int) end.getZ()) };
		}

		private static float distance(float[] a, float[] b) {
			float dx = a[0] - b[0];
			float dy = a[1] - b[1];
			float dz = a[2] - b[2];
			return dx * dx + dy * dy + dz * dz;
		}

		private static List<float[]> reversed(List<float[]> row) {
			List<float[]> result = new ArrayList<>(row.size());
			for (int i = row.size() - 1; i >= 0; i--) {
				result.add(row.get(i));
			}
			return result;
		}
	}
}
