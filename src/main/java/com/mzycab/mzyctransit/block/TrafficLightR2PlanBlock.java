package com.mzycab.mzyctransit.block;

import com.mojang.serialization.MapCodec;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockBehaviour;

/**
 * 人行红绿灯的相位灯体（jinzai_traffic_light_r2 外壳）。
 *
 * <p><b>相位只跟同向直行段走：</b>直行绿灯期间人行绿灯亮（最后 15 秒在灯面右侧显示黄色读秒
 * 15→01，同时人形从读秒出现起按 {@link GreenFlash#isPedestrianDark(double) 1 秒一周期}灭-亮闪，
 * 数字不跟着闪）；直行绿灯一结束（黄灯开始）人行灯立刻转红，红灯一直持续到下一次直行绿灯开始，
 * 所以「人行红灯 = 直行黄灯 + 直行红灯」，红灯不显示读秒。</p>
 *
 * <p>相位 5（给未配置路口用的占位相位）对行人没有意义：不亮人形，只让黄色 88 跟着黄闪
 * 节奏亮灭（灯还是“开机”状态）；被自定义相位板按路口相位接管后才亮绿 / 红，路口相位里
 * 设成“闪”的那一列同样回落到这套黄色 88。</p>
 */
public class TrafficLightR2PlanBlock extends TrafficLightC3Block {
	public static final MapCodec<TrafficLightR2PlanBlock> CODEC = simpleCodec(TrafficLightR2PlanBlock::new);

	/** 人行绿灯读秒窗口：绿灯最后 15 秒显示 15→01。 */
	public static final int COUNTDOWN_WINDOW_TICKS = 15 * 20;

	private final TrafficLightPlan.Axis axis;
	private final int preset;

	public TrafficLightR2PlanBlock(BlockBehaviour.Properties properties) {
		this(properties, TrafficLightPlan.Axis.NS, 1);
	}

	public TrafficLightR2PlanBlock(BlockBehaviour.Properties properties, TrafficLightPlan.Axis axis, int preset) {
		super(properties, ModelShapes.TRAFFIC_LIGHT_R2);
		this.axis = axis;
		this.preset = preset;
	}

	@Override
	protected MapCodec<? extends HorizontalDirectionalBlock> codec() {
		return CODEC;
	}

	@Override
	public Display phaseOf(long gameTime) {
		if (this.preset == TrafficLightPlan.FLASHING_PRESET) {
			// 相位 5 的人行灯仍记成“亮着但全灭”的灯壳（渲染层会在这之上画黄色 88），
			// 等自定义相位板接管这一列后才按路口相位亮绿 / 红。
			// 用 FLASH_DARK 而不是 OFF：OFF 在方块状态里代表“关机”，关机会让石斧
			// 开机时再次写回 OFF，灯就永远开不亮。
			return Display.FLASH_DARK;
		}
		return greenRemaining(gameTime) > 0 ? Display.GREEN : Display.RED;
	}

	/**
	 * 人行绿灯还剩多少 tick（0 = 已经是红灯）；相位 5 恒为 0。
	 *
	 * <p>直接复用同向直行灯的绿灯剩余量，因此“人行红灯 = 直行黄灯 + 直行红灯”天然成立。</p>
	 */
	public int greenRemaining(long gameTime) {
		if (this.preset == TrafficLightPlan.FLASHING_PRESET) {
			return 0;
		}
		return Math.max(0, TrafficLightPlan.greenRemaining(this.preset, this.axis,
				TrafficLightPlan.Function.STRAIGHT, gameTime));
	}

	/** 渲染层要的是带位置的版本：人行灯的绿灯剩余量只看自己那张相位表。 */
	@Override
	public int greenRemainingAt(net.minecraft.world.level.Level level, net.minecraft.core.BlockPos pos,
			long gameTime) {
		return greenRemaining(gameTime
				+ com.mzycab.mzyctransit.block.entity.TrafficLightDisplayBlockEntity.offsetAt(level, pos));
	}

	/**
	 * 带位置的相位查询：人行灯也吃“初始时间偏移”，和同向直行灯错开同样的量，绿波才不会错位。
	 * 相位 6 的人行灯（{@link TrafficLightR2Phase6Block}）自己重写了这一版，按按钮时间线走。
	 */
	@Override
	public Display phaseAt(net.minecraft.world.level.Level level, net.minecraft.core.BlockPos pos, long gameTime) {
		return phaseOf(gameTime
				+ com.mzycab.mzyctransit.block.entity.TrafficLightDisplayBlockEntity.offsetAt(level, pos));
	}

	public int preset() {
		return this.preset;
	}

	public TrafficLightPlan.Axis axis() {
		return this.axis;
	}

	/** 人行灯没有灯镜/箭头薄片，显示层由专属渲染分支按 {@link PedestrianDisplay} 画。 */
	@Override
	public OverlayKind overlayKind() {
		return OverlayKind.NONE;
	}
}
