package com.mzycab.mzyctransit.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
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
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.BlockRenderDispatcher;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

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

	/**
	 * 灯面叠层：PIDS 同款「屏幕背光」管线。
	 * <p>
	 * {@code beacon_beam} 着色器只做「贴图 × 顶点色」，<b>不采样光照贴图、不算法线方向光</b>；
	 * 灯镜 / 箭头 / 数码管 / 人形因此不再受方块光照影响，任何时间、任何角度都是贴图原色。
	 * <p>
	 * 第二个参数 true → 半透明混合 + <b>只写颜色不写深度</b>。灯面在灯腔里、外壳是实心且已写深度，
	 * 所以背面由深度测试挡住；代价是灯面本身不再写深度（和玻璃等半透明物重叠时按绘制顺序叠加）。
	 */
	private static final RenderType LAMP_LAYER =
			RenderType.beaconBeam(TextureAtlas.LOCATION_BLOCKS, true);

	/**
	 * 灯面 quad 表缓存（按 BlockState）。
	 * <p>
	 * 灯面模型都是 multipart 的：{@code MultiPartBakedModel.getQuads} 每次调用都要新建一个
	 * ArrayList，并按命中的每个 selector 再 {@code RandomSource.create} 一次；而原版
	 * {@code ModelBlockRenderer.renderModel} 一层要查 6 个方向 + null 共 7 次。
	 * 一台灯每帧就是 7 个列表，H10 两层翻倍，站点多时全是每秒几万的短命对象。
	 * <p>
	 * 合并后的 quad 表是只读的，同一个 BakedModel 每次查询结果恒定（随机种子固定），所以按
	 * BlockState 缓存一份，每帧只做一次查表 + 顶点搬运。
	 * <p>
	 * 失效判定用「烘焙模型实例」：资源重载会重建 BakedModel，实例变了就重算。
	 * 不能用 {@code BlockRenderDispatcher} 实例判定——它重载时不会被替换，只是内部
	 * {@code BlockModelShaper.replaceCache} 换了 state→model 的表。
	 */
	private static final Map<BlockState, LampQuads> LAMP_QUADS = new IdentityHashMap<>();

	private static final class LampQuads {
		final BakedModel model;
		final List<BakedQuad> quads;

		LampQuads(BakedModel model, List<BakedQuad> quads) {
			this.model = model;
			this.quads = quads;
		}
	}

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
		// 封灯掩码：五个灯面（红 / 黄 / 绿 / 红数字 / 绿数字）各占一位，被封的灯面一律不画。
		// 掩码存在方块实体里（不进方块状态），同步与存档都由方块实体负责。
		int banned = entity.bannedMask();
		// 人行红绿灯：两格人形 + 黄色读秒，走专属显示层
		if (lightBlock instanceof TrafficLightR2PlanBlock pedestrian) {
			renderPedestrian(pedestrian, state, level, entity.getBlockPos(), level.getGameTime(), partialTick,
					banned, poseStack, bufferSource, packedOverlay);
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
		// 避让区间：列车进这一段时临时盖住相位板（绿读秒 / 黄 / 红读秒），列车走了自动交回。
		// 只有此刻本来就是绿的灯参与（红 / 黄 / 关 的灯不跟着避让变）。
		Display phaseDisplay = display;
		Display avoided = AvoidClient.displayAt(entity.getBlockPos(), phaseDisplay);
		if (avoided != null) {
			display = avoided;
			greenRemaining = -1;
		}
		// 黄闪的熄灭半周期、以及自定义相位里的“关”：一盏灯都不画，只留灯壳
		if (display == Display.FLASH_DARK || display == Display.OFF) {
			return;
		}
		// 绿灯最后 3 秒：灯镜 / 箭头灭-亮各 7.5 tick 交替 4 次。数字不参与，始终显示。
		final boolean lampDark = GreenFlash.isDark(greenRemaining - partialTick);
		// 灯镜与倒计时数字各封各的：红灯位只管灯镜，红数字位只管数字；
		// 绿灯最后 3 秒的“灭”半段也只灭灯镜，不连累数字。
		final Display lens = baseColor(display);
		final boolean lampHidden = lampDark || TrafficLightC3Block.lampBanned(display, banned);
		final boolean digitsShown = display != lens && kind != OverlayKind.TRAM
				&& !TrafficLightC3Block.digitsBanned(display, banned);
		Direction facing = state.getValue(TrafficLightOverlayBlock.FACING);
		// 灯镜 / 箭头 / 数码管 / 人形统一走 PIDS 同款「屏幕背光」管线（见 LAMP_LAYER）：
		// 几何仍是原版烘焙模型（与旧 renderSingleBlock 逐像素一致），只是换掉 RenderType，
		// 不再采样光照贴图，夜里 / 白天 / 光影包下都按贴图原色出图。
		// 壳子本身已不发光（litLightDecor 去掉了 15 级光照），世界照明回到常态。
		if (state.getBlock() instanceof TrafficLightH10PlanBlock) {
			// 横向红绿灯分两层画：灯镜挪到当前颜色那一格，倒计时数码管留在中灯。
			// 灯镜与数字分别判断，封一个不影响另一个。
			if (!lampHidden) {
				poseStack.pushPose();
				translateToHorizontalLamp(poseStack, facing, lens);
				renderLamp(overlayState(kind, lens, facing), poseStack, bufferSource, packedOverlay);
				poseStack.popPose();
			}
			if (digitsShown) {
				renderLamp(overlayState(OverlayKind.DIGIT, display, facing),
						poseStack, bufferSource, packedOverlay);
			}
			return;
		}
		if (lampHidden) {
			// 灯镜 / 箭头被封，或正处在绿灯闪烁的熄灭半段：只画读秒数字那一层。
			// 数字也被封（或本来就没数字）就什么都不画。
			if (digitsShown) {
				renderLamp(overlayState(OverlayKind.DIGIT, display, facing),
						poseStack, bufferSource, packedOverlay);
			}
			return;
		}
		// 灯镜要亮：数字被封（或本来就没有数字）时只画纯色灯镜，否则画带数字的整层。
		renderLamp(overlayState(kind, digitsShown ? display : lens, facing),
				poseStack, bufferSource, packedOverlay);
	}

	/**
	 * 人行红绿灯：上下两格人形 + 绿灯最后 15 秒的黄色读秒。
	 *
	 * <p>人形绿灯从读秒出现（最后 15 秒）起就灭-亮闪：灭 10 tick / 亮 10 tick，1 秒一个周期；
	 * 读秒数字不跟着闪，读秒开始之前的绿灯前段是常亮绿人。
	 * 红灯不读秒，红灯时长本身就是“直行黄灯 + 直行红灯”。</p>
	 *
	 * <p>封灯：红人 / 绿人各由红、绿灯位管；人行灯的黄色 88 是<b>人行绿灯的读秒</b>，
	 * 所以归绿数字位（界面上就是“黄色 88”）。红数字位对人行灯没有意义（红灯不读秒）。</p>
	 */
	private static void renderPedestrian(TrafficLightR2PlanBlock block, BlockState state, Level level,
			BlockPos pos, long gameTime, float partialTick, int banned, PoseStack poseStack,
			MultiBufferSource bufferSource, int packedOverlay) {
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
		// 避让区间：这段时间这盏人形灯整段跟避让走（绿读秒 / 黄 / 红）；只有此刻为绿的才参与
		Display avoided = AvoidClient.displayAt(pos, display);
		if (avoided != null) {
			display = avoided;
			fromJunction = true;
			greenRemaining = -1;
		}
		// 相位 5 没被路口接管（含路口相位里被设成“闪”的列）：行人没有人形可亮，
		// 只让黄色 88 跟着黄闪节奏亮灭，和同组车灯的黄闪同一拍。
		if (block.preset() == TrafficLightPlan.FLASHING_PRESET && !fromJunction) {
			final boolean on = Math.floorMod(gameTime, (long) TrafficLightPlan.FLASH_PERIOD_TICKS)
					< TrafficLightPlan.FLASH_ON_TICKS;
			if (on && (banned & TrafficLightC3Block.BAN_GREEN_DIGIT) == 0) {
				renderLamp(r2State(PedestrianDisplay.S88,
						state.getValue(TrafficLightOverlayBlock.FACING)), poseStack, bufferSource, packedOverlay);
			}
			return;
		}
		// 读秒窗口内人形改用“靠左缩窄”的一版，好让右边的黄色数字有位置；窗口外人形居中
		final boolean counting = greenRemaining > 0 && greenRemaining <= TrafficLightR2PlanBlock.COUNTDOWN_WINDOW_TICKS;
		// 人行绿灯从 15 秒读秒开始就闪，1 秒一个周期（灭 10 tick / 亮 10 tick）；数字不跟着闪
		final boolean lampDark = GreenFlash.isPedestrianDark(greenRemaining - partialTick);
		// 路口给出黄灯时车流已在收尾，行人必须停：人行灯显示红灯而不是灭掉。
		// （相位 5 未被接管的那种“只需要闪”的情况，已经在上面按黄色 88 处理并返回。）
		PedestrianDisplay lamp = display.isGreenFamily()
				? (lampDark ? PedestrianDisplay.OFF : PedestrianDisplay.GREEN)
				: (display.isRedFamily() || (fromJunction && display.isYellow()))
						? PedestrianDisplay.RED : PedestrianDisplay.OFF;
		// 人被红 / 绿灯位管；黄色 88 是人行绿灯的读秒，归绿数字位。两者各封各的：
		// 封人形不影响读秒，封读秒也不影响人形。
		if ((lamp == PedestrianDisplay.GREEN && (banned & TrafficLightC3Block.BAN_GREEN) != 0)
				|| (lamp == PedestrianDisplay.RED && (banned & TrafficLightC3Block.BAN_RED) != 0)) {
			lamp = PedestrianDisplay.OFF;
		}
		final boolean digitBanned = (banned & TrafficLightC3Block.BAN_GREEN_DIGIT) != 0;
		final Direction facing = state.getValue(TrafficLightOverlayBlock.FACING);
		if (counting) {
			// 读秒：人形和数字是同一个模型的两个部件，一定在同一格、数字一定在人形右边。
			// 四种组合分开画：人+数字 / 只有人 / 只有数字 / 都没有。
			int digit = (greenRemaining + TrafficLightC3Block.COUNTDOWN_STEP_TICKS - 1)
					/ TrafficLightC3Block.COUNTDOWN_STEP_TICKS;
			if (lamp == PedestrianDisplay.OFF) {
				if (!digitBanned) {
					renderLamp(r2State(PedestrianDisplay.digitOf(digit), facing), poseStack, bufferSource,
							packedOverlay);
				}
				return;
			}
			renderLamp(r2State(digitBanned ? PedestrianDisplay.GREEN
					: PedestrianDisplay.countOf(digit), facing), poseStack, bufferSource, packedOverlay);
			return;
		}
		if (lamp == PedestrianDisplay.OFF) {
			return;
		}
		renderLamp(r2State(lamp, facing), poseStack, bufferSource, packedOverlay);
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
	 * 画一层灯面：PIDS 同款「屏幕背光」。
	 * <p>
	 * 几何来自<b>同一份烘焙模型</b>（{@code getBlockModel} + 每方向 {@code getQuads}），
	 * 顶点逐条 {@code putBulkData} 出去，等价于原版
	 * {@code ModelBlockRenderer.renderModel(pose, consumer, state, model, 1,1,1, FULL_BRIGHT, overlay)}：
	 * 顶点色 1/1/1（颜色即使 tinted 也会被 clamp 成 1）、光照 {@link LightTexture#FULL_BRIGHT}、
	 * overlay 原样透传，所以几何、UV、旋转、破坏裂纹与旧管线完全一致。
	 * 区别只在 consumer 取自 {@link #LAMP_LAYER}（信标光柱着色器，不采样光照贴图、不做方向光）。
	 * <p>
	 * 不做任何外浮：灯片在模型里是独立的零厚度面（z = 12.9），壳体的元素里没有同一 z 的面，
	 * 本来就不共面，外浮只会有把灯片顶出灯腔的风险。
	 */
	private static void renderLamp(BlockState state, PoseStack poseStack, MultiBufferSource bufferSource,
			int packedOverlay) {
		// 每次现取：模型表与资源重载相关，缓存下来会用到旧的那份。
		BlockRenderDispatcher renderer = Minecraft.getInstance().getBlockRenderer();
		BakedModel model = renderer.getBlockModel(state);
		VertexConsumer consumer = bufferSource.getBuffer(LAMP_LAYER);
		PoseStack.Pose pose = poseStack.last();
		for (BakedQuad quad : lampQuads(model, state)) {
			consumer.putBulkData(pose, quad, 1.0F, 1.0F, 1.0F, LightTexture.FULL_BRIGHT, packedOverlay);
		}
	}

	/**
	 * 取该状态的灯面 quad 表（6 个方向 + null，顺序与原版一致），按 BlockState 缓存。
	 * 随机种子固定为原版用的 42 且逐个方向重置，所以缓存结果与原版每帧现算逐条相同。
	 */
	private static List<BakedQuad> lampQuads(BakedModel model, BlockState state) {
		LampQuads cached = LAMP_QUADS.get(state);
		if (cached != null && cached.model == model) {
			return cached.quads;
		}
		List<BakedQuad> quads = new ArrayList<>();
		RandomSource random = RandomSource.create(42L);
		for (Direction direction : Direction.values()) {
			random.setSeed(42L);
			quads.addAll(model.getQuads(state, direction, random));
		}
		random.setSeed(42L);
		quads.addAll(model.getQuads(state, null, random));
		List<BakedQuad> result = List.copyOf(quads);
		LAMP_QUADS.put(state, new LampQuads(model, result));
		return result;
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
