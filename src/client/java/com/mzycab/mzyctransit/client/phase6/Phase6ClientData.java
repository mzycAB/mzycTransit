package com.mzycab.mzyctransit.client.phase6;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mzycab.mzyctransit.block.Display;
import com.mzycab.mzyctransit.block.GreenFlash;
import com.mzycab.mzyctransit.block.Phase6Light;
import com.mzycab.mzyctransit.block.TrafficLightC3Block;
import com.mzycab.mzyctransit.phase6.Phase6Lookup;
import com.mzycab.mzyctransit.phase6.Phase6Sequence;
import com.mzycab.mzyctransit.phase6.Phase6Server;
import com.mzycab.mzyctransit.phase6.Phase6View;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

/**
 * 相位 6 的客户端镜像：接服务端同步下来的按钮分组表，供渲染与时长界面查询。
 *
 * <p>分组数量很少（一般就一两个路口几个按钮），整表同步最省事；客户端只读，不自己算时间，
 * 灯面统一由 {@code Phase6Sequence} 按“触发时刻 + 人行绿灯时长”推出来。</p>
 */
public final class Phase6ClientData {
	/** 客户端侧的一组：按钮、维度、人行绿灯时长（tick）、触发时刻、组内的灯。 */
	public record Group(BlockPos button, String dimension, int pedGreenTicks, long triggerTime,
			List<BlockPos> vehicles, List<BlockPos> pedestrians) {
		public boolean contains(BlockPos pos) {
			return button.equals(pos) || vehicles.contains(pos) || pedestrians.contains(pos);
		}
	}

	private static final List<Group> GROUPS = new ArrayList<>();
	/** 连线预览的最远距离（格）：离得远的组不画，省得满屏都是线。 */
	private static final int RENDER_RANGE_SQR = 96 * 96;
	/** 还差几次“补拉全表”（JOIN 时推的那份可能没到）。 */
	private static int retries;
	/**
	 * 维度 id 的字符串形式缓存。
	 *
	 * <p>{@code ResourceLocation.toString()} 每次都拼一个新字符串，而 {@link #viewAt} 是
	 * “每帧 × 每盏相位 6 的灯 × 两次（灯色 + 读秒）”的调用频率，逐次新建字符串纯属垃圾；
	 * 维度的 ResourceLocation 本身是常量，比一下引用/相等就能复用同一份字符串。</p>
	 */
	private static ResourceLocation cachedDimensionId;
	private static String cachedDimensionName;

	private static String dimensionName(Level level) {
		final ResourceLocation id = level.dimension().location();
		if (!id.equals(cachedDimensionId)) {
			cachedDimensionId = id;
			cachedDimensionName = id.toString();
		}
		return cachedDimensionName;
	}

	private Phase6ClientData() {
	}

	public static void init() {
		ClientPlayNetworking.registerGlobalReceiver(Phase6Server.SYNC_CHANNEL,
				(client, handler, buf, sender) -> {
					int count = buf.readVarInt();
					List<Group> parsed = new ArrayList<>(count);
					for (int i = 0; i < count; i++) {
						BlockPos button = buf.readBlockPos();
						String dimension = buf.readUtf();
						int ped = buf.readVarInt();
						long trigger = buf.readLong();
						int vehicles = buf.readVarInt();
						List<BlockPos> vehiclePositions = new ArrayList<>(vehicles);
						for (int v = 0; v < vehicles; v++) {
							vehiclePositions.add(buf.readBlockPos());
						}
						int pedestrians = buf.readVarInt();
						List<BlockPos> pedestrianPositions = new ArrayList<>(pedestrians);
						for (int p = 0; p < pedestrians; p++) {
							pedestrianPositions.add(buf.readBlockPos());
						}
						parsed.add(new Group(button, dimension, ped, trigger, vehiclePositions, pedestrianPositions));
					}
					client.execute(() -> {
						GROUPS.clear();
						GROUPS.addAll(parsed);
					});
				});
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
			GROUPS.clear();
			retries = 0;
		});
		// 进来先要一次全表；JOIN 那一刻服务端推的那份万一没到（握手还没就绪），再补两次。
		ClientPlayConnectionEvents.JOIN.register((handler, sender, client) -> {
			retries = 2;
			request();
		});
		ClientTickEvents.END_CLIENT_TICK.register(client -> {
			if (retries > 0 && client.level != null && client.level.getGameTime() % 40L == 0L) {
				retries--;
				request();
			}
		});
		Phase6Lookup.setClientSource((level, pos) -> viewAt(level, pos));
		WorldRenderEvents.AFTER_TRANSLUCENT.register(Phase6ClientData::render);
	}

	/**
	 * 这个位置（灯或按钮）当前按哪一组的时间线走。
	 *
	 * <p>一盏灯可以接多颗按钮：取触发时刻最新的那一组，和按下任意一颗按钮就触发的手感一致。</p>
	 */
	public static Phase6View viewAt(Level level, BlockPos pos) {
		if (level == null || pos == null) {
			return null;
		}
		final String dimension = dimensionName(level);
		Group best = null;
		for (Group group : GROUPS) {
			if (!group.dimension().equals(dimension) || !group.contains(pos)) {
				continue;
			}
			if (best == null || group.triggerTime() > best.triggerTime()) {
				best = group;
			}
		}
		return best == null ? null : new Phase6View(best.pedGreenTicks(), best.triggerTime());
	}

	/** 主动向服务端要一次全表。 */
	private static void request() {
		if (Minecraft.getInstance().getConnection() == null) {
			return;
		}
		ClientPlayNetworking.send(Phase6Server.REQUEST_CHANNEL, PacketByteBufs.create());
	}

	/**
	 * 拿着区间创建器 / 删除器时，把“按钮 ↔ 组里每一盏灯”的连线画出来，
	 * 和 MTR 区间线一样只是预览，看得见就说明这盏灯确实接在这颗按钮上。
	 *
	 * <p>线的颜色跟着那盏灯自己的灯色走（绿 / 黄 / 红 / 灭），绿灯末段的闪烁灭段也一起灭，
	 * 这样不用盯着灯面就知道这条线后面是哪盏灯。</p>
	 */
	private static void render(WorldRenderContext context) {
		if (context.consumers() == null) {
			return;
		}
		Minecraft minecraft = Minecraft.getInstance();
		if (minecraft.player == null || minecraft.level == null || GROUPS.isEmpty()) {
			return;
		}
		if (!com.mzycab.mzyctransit.client.StopBindingClient.showsLinkItems()) {
			return;
		}
		String dimension = dimensionName(minecraft.level);
		Vec3 camera = context.camera().getPosition();
		VertexConsumer buffer = context.consumers().getBuffer(RenderType.lines());
		// 坐标约定和 StopBindingClient 的区间线完全一致：这批顶点是塞进 LevelRenderer 的
		// MultiBufferSource、等它统一冲刷时才提交的，冲刷那一刻 RenderSystem 的模型视图矩阵
		// 已经带着相机旋转，所以顶点位姿必须给单位矩阵，坐标按“世界坐标 - 相机位置”传。
		// context.matrixStack() 在 AFTER_TRANSLUCENT（1.20.4）本身就停在“相机旋转”那一层，
		// 拿它当顶点位姿等于把相机旋转套了两遍 —— 线就会跟着视角乱飘、越转越偏。
		PoseStack matrices = new PoseStack();
		PoseStack.Pose pose = matrices.last();
		BlockPos playerPos = minecraft.player.blockPosition();
		float partialTick = context.tickDelta();
		// 灯色一帧只取一次时间，逐灯再取会白算几十次
		long gameTime = minecraft.level.getGameTime();
		for (Group group : GROUPS) {
			if (!group.dimension().equals(dimension) || group.button().distSqr(playerPos) > RENDER_RANGE_SQR) {
				continue;
			}
			// 和区间线一样：端点方块已经没了（拆掉/区块没加载）就不画，免得线挂在空气上
			if (!minecraft.level.isLoaded(group.button())
					|| !(minecraft.level.getBlockState(group.button()).getBlock() instanceof com.mzycab.mzyctransit.block.ManualButton)) {
				continue;
			}
			for (BlockPos light : group.vehicles()) {
				drawLink(buffer, pose, camera, minecraft.level, group, light, gameTime, partialTick);
			}
			for (BlockPos light : group.pedestrians()) {
				drawLink(buffer, pose, camera, minecraft.level, group, light, gameTime, partialTick);
			}
		}
	}

	/** 画一根“按钮 ↔ 灯”的线；灯方块只在这里取一次状态，颜色和连线共用。 */
	private static void drawLink(VertexConsumer buffer, PoseStack.Pose pose, Vec3 camera, Level level,
			Group group, BlockPos light, long gameTime, float partialTick) {
		if (!level.isLoaded(light)) {
			return;
		}
		var state = level.getBlockState(light);
		if (!(state.getBlock() instanceof Phase6Light)) {
			return;
		}
		line(buffer, pose, camera, group.button(), light, lightColor(level, state, light, gameTime, partialTick));
	}

	/**
	 * 这根“按钮 ↔ 灯”的线此刻的颜色：直接取那盏灯当前的灯面（含绿灯末段的闪烁灭段：
	 * 人行灯随 15 秒读秒按 1 秒周期闪，车灯末 3 秒闪）。
	 *
	 * <p>灯可能同时接在多颗按钮上，所以按它自己“最新触发的那一组”算，和灯面保持一致。</p>
	 */
	private static float[] lightColor(Level level, BlockState state, BlockPos lightPos, long gameTime,
			float partialTick) {
		if (!(state.getBlock() instanceof Phase6Light light)) {
			return COLOR_OFF;
		}
		// 关机的灯不亮，线也跟着灭
		if (state.hasProperty(TrafficLightC3Block.DISPLAY)
				&& state.getValue(TrafficLightC3Block.DISPLAY) == Display.OFF) {
			return COLOR_OFF;
		}
		Phase6View view = viewAt(level, lightPos);
		if (view == null) {
			return COLOR_OFF;
		}
		int pedGreenTicks = view.pedGreenTicks();
		long triggerTime = view.triggerTime();
		final Display display;
		final int remaining;
		if (light.pedestrian()) {
			display = Phase6Sequence.pedestrianDisplay(pedGreenTicks, triggerTime, gameTime);
			remaining = Phase6Sequence.pedestrianGreenRemaining(pedGreenTicks, triggerTime, gameTime);
		} else {
			display = Phase6Sequence.vehicleDisplay(pedGreenTicks, triggerTime, gameTime);
			remaining = Phase6Sequence.vehicleGreenRemaining(pedGreenTicks, triggerTime, gameTime);
		}
		if (display.isGreenFamily()) {
			// 人行绿灯随 15 秒读秒按 1 秒周期闪；车灯仍是最后 3 秒闪
			final boolean dark = light.pedestrian()
					? GreenFlash.isPedestrianDark(remaining - partialTick)
					: GreenFlash.isDark(remaining - partialTick);
			return dark ? COLOR_OFF : COLOR_GREEN;
		}
		if (display.isYellow()) {
			return COLOR_YELLOW;
		}
		if (display.isRedFamily()) {
			return COLOR_RED;
		}
		return COLOR_OFF;
	}

	/** 灯色 → 线色：和 MTR 区间边线用的是同一套色值。 */
	private static final float[] COLOR_GREEN = { 0.25F, 1.0F, 0.40F };
	private static final float[] COLOR_YELLOW = { 1.0F, 0.85F, 0.15F };
	private static final float[] COLOR_RED = { 1.0F, 0.22F, 0.22F };
	private static final float[] COLOR_OFF = { 0.62F, 0.62F, 0.62F };

	private static void line(VertexConsumer buffer, PoseStack.Pose pose, Vec3 camera, BlockPos button,
			BlockPos light, float[] rgb) {
		float x1 = button.getX() + 0.5F;
		float y1 = button.getY() + 0.5F;
		float z1 = button.getZ() + 0.5F;
		float x2 = light.getX() + 0.5F;
		float y2 = light.getY() + 0.5F;
		float z2 = light.getZ() + 0.5F;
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
		// 颜色 = 这盏灯此刻的灯色，一眼看出这条线后面是绿、黄、红还是灭
		buffer.vertex(pose.pose(), x1 - (float) camera.x, y1 - (float) camera.y, z1 - (float) camera.z)
				.color(rgb[0], rgb[1], rgb[2], 0.8F).normal(pose.normal(), nx, ny, nz).endVertex();
		buffer.vertex(pose.pose(), x2 - (float) camera.x, y2 - (float) camera.y, z2 - (float) camera.z)
				.color(rgb[0], rgb[1], rgb[2], 0.8F).normal(pose.normal(), nx, ny, nz).endVertex();
	}

	/** 查这个位置所在的分组（按维度过滤）。 */
	public static Group groupAt(Level level, BlockPos pos) {
		if (level == null || pos == null) {
			return null;
		}
		String dimension = dimensionName(level);
		for (Group group : GROUPS) {
			if (group.dimension().equals(dimension) && group.contains(pos)) {
				return group;
			}
		}
		return null;
	}

	/** 给界面用：按当前客户端维度查。 */
	public static Group groupAt(BlockPos pos) {
		return groupAt(net.minecraft.client.Minecraft.getInstance().level, pos);
	}
}
