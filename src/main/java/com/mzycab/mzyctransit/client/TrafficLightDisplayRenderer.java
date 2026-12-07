package com.mzycab.mzyctransit.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mzycab.mzyctransit.MzycTransit;
import com.mzycab.mzyctransit.block.Display;
import com.mzycab.mzyctransit.block.GreenFlash;
import com.mzycab.mzyctransit.block.OverlayKind;
import com.mzycab.mzyctransit.block.PedestrianDisplay;
import com.mzycab.mzyctransit.block.TrafficLightC3Block;
import com.mzycab.mzyctransit.block.TrafficLightH10PlanBlock;
import com.mzycab.mzyctransit.block.TrafficLightOverlayBlock;
import com.mzycab.mzyctransit.block.TrafficLightPlan;
import com.mzycab.mzyctransit.block.TrafficLightPlanBlock;
import com.mzycab.mzyctransit.block.TrafficLightR2DisplayBlock;
import com.mzycab.mzyctransit.block.TrafficLightR2PlanBlock;
import com.mzycab.mzyctransit.block.entity.TrafficLightDisplayBlockEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.block.BlockRenderDispatcher;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

/**
 * 红绿灯显示部件渲染器：按 (种类, 朝向, 当前相位) 从“显示部件索引方块”取一张
 * 已经烘焙好的薄片模型，画在灯腔里。
 *
 * <p>几何直接用原版烘焙管线出来的同一份数据（灯镜 / 箭头 / 数码管 都还是原来的
 * 位置、UV 与旋转），所以画面与“每个显示状态一套方块模型”的旧做法逐像素一致；
 * 区别只是它不再挂在方块状态上，因此每秒跳数字不会让所在区块段重建网格。</p>
 *
 * <p>相位由世界时钟现算，服务端不需要每秒同步 display 属性（该属性只区分亮/灭）。</p>
 */
public class TrafficLightDisplayRenderer implements BlockEntityRenderer<TrafficLightDisplayBlockEntity> {
	private static final int DISPLAY_COUNT = Display.values().length;
	private static final int KIND_COUNT = OverlayKind.values().length;

	/**
	 * 薄片状态缓存：{@code kind × display × facing} 共几百种组合，全是不可变的 BlockState，
	 * 每种只拼一次。渲染每帧调用时不再 {@code defaultBlockState().setValue(...)} 三次。
	 */
	private static final BlockState[] OVERLAY_STATES = new BlockState[KIND_COUNT * DISPLAY_COUNT * 4];
	/** 人行红绿灯显示层：18 种状态 × 4 朝向，同样每种只拼一次。 */
	private static final BlockState[] R2_STATES = new BlockState[PedestrianDisplay.values().length * 4];

	public TrafficLightDisplayRenderer(BlockEntityRendererProvider.Context context) {
	}

	private static BlockState overlayState(OverlayKind kind, Display display, Direction facing) {
		int index = (kind.ordinal() * DISPLAY_COUNT + display.ordinal()) * 4 + facing.get2DDataValue();
		BlockState cached = OVERLAY_STATES[index];
		if (cached == null) {
			cached = MzycTransit.TRAFFIC_LIGHT_DISPLAY.defaultBlockState()
					.setValue(TrafficLightOverlayBlock.KIND, kind)
					.setValue(TrafficLightOverlayBlock.DISPLAY, display)
					.setValue(TrafficLightOverlayBlock.FACING, facing);
			OVERLAY_STATES[index] = cached;
		}
		return cached;
	}

	private static BlockState r2State(PedestrianDisplay state, Direction facing) {
		int index = state.ordinal() * 4 + facing.get2DDataValue();
		BlockState cached = R2_STATES[index];
		if (cached == null) {
			cached = MzycTransit.TRAFFIC_LIGHT_R2_DISPLAY.defaultBlockState()
					.setValue(TrafficLightR2DisplayBlock.STATE, state)
					.setValue(TrafficLightR2DisplayBlock.FACING, facing);
			R2_STATES[index] = cached;
		}
		return cached;
	}

	/**
	 * 薄片过去是区块网格的一部分，几百格外也看得见灯色；改用方块实体渲染后受视距裁剪，
	 * 默认 64 格会让远处的灯只剩外壳，所以放宽到 256 格（仍受区块加载与雾效限制）。
	 */
	@Override
	public int getViewDistance() {
		return 256;
	}

	@Override
	public void render(TrafficLightDisplayBlockEntity entity, float partialTick, PoseStack poseStack,
			MultiBufferSource bufferSource, int packedLight, int packedOverlay) {
		BlockState state = entity.getBlockState();
		if (!(state.getBlock() instanceof TrafficLightC3Block lightBlock)) {
			return;
		}
		if (state.getValue(TrafficLightC3Block.DISPLAY) == Display.OFF) {
			return;
		}
		Level level = entity.getLevel();
		if (level == null) {
			return;
		}
		// 人行红绿灯：两格人形 + 黄色读秒，走专属显示层
		if (lightBlock instanceof TrafficLightR2PlanBlock pedestrian) {
			renderPedestrian(pedestrian, state, level, entity.getBlockPos(), level.getGameTime(), partialTick,
					poseStack, bufferSource, packedOverlay);
			return;
		}
		OverlayKind kind = lightBlock.overlayKind();
		if (kind == OverlayKind.NONE) {
			return;
		}
		long gameTime = level.getGameTime();
		Display display = lightBlock.phaseAt(level, entity.getBlockPos(), gameTime);
		// 绿灯末段闪烁只改画面，不影响 display 语义；剩余 tick 由灯自己按相位（或按钮分组）算
		int greenRemaining = display.isGreenFamily()
				? lightBlock.greenRemainingAt(level, entity.getBlockPos(), gameTime)
				: -1;
		// 相位 5 的灯被自定义相位板接管后，画面改由路口当前相位决定。
		if (lightBlock instanceof TrafficLightPlanBlock plan && plan.preset() == TrafficLightPlan.FLASHING_PRESET) {
			Display override = CustomPhaseClientData.displayAt(level, entity.getBlockPos(), gameTime);
			if (override != null) {
				display = override;
				// 只有绿灯才需要再问一次剩余 tick（红/黄/关时路口一定返回 -1），省掉一次路口扫描
				greenRemaining = override.isGreenFamily()
						? CustomPhaseClientData.greenRemainingAt(level, entity.getBlockPos(), gameTime) : 0;
			}
		}
		// 黄闪的熄灭半周期、以及自定义相位里的“关”：一盏灯都不画，只留灯壳
		if (display == Display.FLASH_DARK || display == Display.OFF) {
			return;
		}
		Direction facing = state.getValue(TrafficLightOverlayBlock.FACING);
		// 灯镜 / 箭头 / 数码管 是自发光部件，统一给全亮：方块实体渲染拿到的是“方块所在格”的
		// 光照（灯座本身是实心方块，亮度为 0），若沿用会把灯面画成普通方块的样子；
		// 过去这些面在区块网格里取的是面外侧空气格的光照（被自身发光照到 15），故看起来是亮的。
		// 渲染器每次现取：资源重载会替换 BlockRenderDispatcher 实例，缓存下来会用到旧的那份。
		BlockRenderDispatcher renderer = Minecraft.getInstance().getBlockRenderer();
		// 绿灯最后 3 秒：灯镜 / 箭头灭-亮各 7.5 tick 交替 4 次。digital 数字不参与，始终显示。
		final boolean lampDark = GreenFlash.isDark(greenRemaining - partialTick);
		if (state.getBlock() instanceof TrafficLightH10PlanBlock) {
			// 横向红绿灯要分两层画：灯镜挪到当前颜色那一格，倒计时数码管留在中灯。
			Display lens = baseColor(display);
			if (!lampDark) {
				poseStack.pushPose();
				translateToHorizontalLamp(poseStack, facing, lens);
				renderer.renderSingleBlock(overlayState(kind, lens, facing),
						poseStack, bufferSource, LightTexture.FULL_BRIGHT, packedOverlay);
				poseStack.popPose();
			}
			if (lens != display && kind != OverlayKind.TRAM) {
				// 数码管与竖向红绿灯同在灯箱中心，不需要平移（横向中灯与竖向中灯只差 0.1 像素）
				renderer.renderSingleBlock(overlayState(OverlayKind.DIGIT, display, facing),
						poseStack, bufferSource, LightTexture.FULL_BRIGHT, packedOverlay);
			}
			return;
		}
		if (lampDark) {
			// 竖向 / 黄色红绿灯的灯镜与数字本来在同一张薄片上，熄灭的半段改画纯数码管那一层，
			// 这样只有灯 / 箭头在闪，读秒数字一直亮着。
			if (kind != OverlayKind.TRAM) {
				renderer.renderSingleBlock(overlayState(OverlayKind.DIGIT, display, facing),
						poseStack, bufferSource, LightTexture.FULL_BRIGHT, packedOverlay);
			}
			return;
		}
		renderer.renderSingleBlock(overlayState(kind, display, facing),
				poseStack, bufferSource, LightTexture.FULL_BRIGHT, packedOverlay);
	}

	/**
	 * 人行红绿灯：上下两格人形 + 绿灯最后 15 秒的黄色读秒。
	 *
	 * <p>灯格人形跟普通绿灯一样，最后 3 秒灭-亮各 7.5 tick；读秒数字不跟着闪。
	 * 红灯不读秒，红灯时长本身就是“直行黄灯 + 直行红灯”。</p>
	 */
	private static void renderPedestrian(TrafficLightR2PlanBlock block, BlockState state, Level level,
			BlockPos pos, long gameTime, float partialTick, PoseStack poseStack, MultiBufferSource bufferSource,
			int packedOverlay) {
		Display display = block.phaseAt(level, pos, gameTime);
		int greenRemaining = display.isGreenFamily() ? block.greenRemainingAt(level, pos, gameTime) : 0;
		// 相位 5 的人行灯也参与自定义相位：被路口接管时灯面完全听路口的（绿 / 红 / 黄 / 关）。
		boolean fromJunction = false;
		if (block.preset() == TrafficLightPlan.FLASHING_PRESET) {
			Display override = CustomPhaseClientData.displayAt(level, pos, gameTime);
			if (override != null) {
				display = override;
				fromJunction = true;
				greenRemaining = override.isGreenFamily()
						? CustomPhaseClientData.greenRemainingAt(level, pos, gameTime) : 0;
			}
		}
		// 读秒窗口内人形改用“靠左缩窄”的一版，好让右边的黄色数字有位置；窗口外人形居中
		final boolean counting = greenRemaining > 0 && greenRemaining <= TrafficLightR2PlanBlock.COUNTDOWN_WINDOW_TICKS;
		final boolean lampDark = GreenFlash.isDark(greenRemaining - partialTick);
		// 路口给出黄灯时车流已在收尾，行人必须停：人行灯显示红灯而不是灭掉。
		// 未被路口接管的相位 5 人行灯仍是原来的“默认不亮”，不受这里影响。
		final PedestrianDisplay lamp = display.isGreenFamily()
				? (lampDark ? PedestrianDisplay.OFF : PedestrianDisplay.GREEN)
				: (display.isRedFamily() || (fromJunction && display.isYellow()))
						? PedestrianDisplay.RED : PedestrianDisplay.OFF;
		final Direction facing = state.getValue(TrafficLightOverlayBlock.FACING);
		final BlockRenderDispatcher renderer = Minecraft.getInstance().getBlockRenderer();
		if (counting) {
			// 读秒：人形和数字是同一个模型的两个部件，一定在同一格、数字一定在人形右边。
			// 闪烁的“灭”半段换只画数字的那一层，人形熄掉、数字不跟着闪。
			int digit = (greenRemaining + TrafficLightC3Block.COUNTDOWN_STEP_TICKS - 1)
					/ TrafficLightC3Block.COUNTDOWN_STEP_TICKS;
			renderer.renderSingleBlock(r2State(lampDark ? PedestrianDisplay.digitOf(digit)
					: PedestrianDisplay.countOf(digit), facing), poseStack, bufferSource,
					LightTexture.FULL_BRIGHT, packedOverlay);
			return;
		}
		renderer.renderSingleBlock(r2State(lamp, facing), poseStack, bufferSource, LightTexture.FULL_BRIGHT,
				packedOverlay);
	}

	/** 把带倒计时的显示压回纯色：GREEN_05 → GREEN、RED_15 → RED，其余原样。 */
	private static Display baseColor(Display display) {
		if (display.isGreenFamily()) {
			return Display.GREEN;
		}
		if (display.isRedFamily()) {
			return Display.RED;
		}
		return display;
	}

	/**
	 * 横向红绿灯的灯位：三盏灯沿 x 排开，灯面圆心（像素，north 朝向下）
	 * x = -1.07 / 7.93 / 16.93、y = 8.054、灯面平面 z = 12.9；
	 * 竖向红绿灯的薄片是按 x = 8、y = 0 / 8 / 16、z = 12.9 做的，灯镜直径两边相同（5.5536）。
	 *
	 * <p>三灯的左右顺序按国家标准「红、黄、绿 从左到右」：灯面朝 -z，观察者站在 -z 侧朝 +z 看，
	 * 此时 +x 在左手边，所以红灯落在 x 最大的那一格。</p>
	 */
	private static final double H10_RED_X = 16.93D;
	private static final double H10_YELLOW_X = 7.93D;
	private static final double H10_GREEN_X = -1.07D;
	private static final double H10_LAMP_Y = 8.054D;

	/** 竖向红绿灯薄片的灯面圆心。 */
	private static final double C3_LAMP_X = 8.0D;
	private static final double C3_GREEN_Y = 0.0D;
	private static final double C3_YELLOW_Y = 8.0D;
	private static final double C3_RED_Y = 16.0D;

	/**
	 * 把薄片坐标系从竖向灯位搬到横向灯位：偏移量是模型局部坐标（north 朝向），
	 * 所以要按方块朝向做与 blockstate 相同的 y 轴旋转，否则朝东/西/南摆的灯会错位。
	 */
	private static void translateToHorizontalLamp(PoseStack poseStack, Direction facing, Display display) {
		double targetX;
		double sourceY;
		if (display.isRedFamily()) {
			targetX = H10_RED_X;
			sourceY = C3_RED_Y;
		} else if (display.isGreenFamily()) {
			targetX = H10_GREEN_X;
			sourceY = C3_GREEN_Y;
		} else {
			// 黄灯在中灯位（倒计时数字已拆成单独一层，不走这里）
			targetX = H10_YELLOW_X;
			sourceY = C3_YELLOW_Y;
		}
		double dx = (targetX - C3_LAMP_X) / 16.0D;
		double dy = (H10_LAMP_Y - sourceY) / 16.0D;
		double rx = switch (facing) {
			case EAST -> 0.0D;
			case SOUTH -> -dx;
			case WEST -> 0.0D;
			default -> dx;
		};
		double rz = switch (facing) {
			case EAST -> dx;
			case WEST -> -dx;
			default -> 0.0D;
		};
		poseStack.translate(rx, dy, rz);
	}
}
