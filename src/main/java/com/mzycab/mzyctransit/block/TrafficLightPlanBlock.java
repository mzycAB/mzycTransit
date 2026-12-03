package com.mzycab.mzyctransit.block;

import com.mojang.serialization.MapCodec;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockBehaviour;

/**
 * 竖向红绿灯的动态灯体：同一套三灯外壳，按“功能 + 方向 + 相位预设”区分成多道灯，
 * 相位由 {@link TrafficLightPlan} 按世界时钟推算，行为与开关键（石斧）都继承自
 * {@link TrafficLightC3Block}。
 *
 * <p>功能决定灯面：直行用圆形灯镜，左转 / 右转用对应箭头；调头的模型尚未制作，
 * 暂时借用左转箭头占位，相位也与同向同预设的左转灯一致。</p>
 */
public class TrafficLightPlanBlock extends TrafficLightC3Block {
	public static final MapCodec<TrafficLightPlanBlock> CODEC = simpleCodec(TrafficLightPlanBlock::new);

	private final TrafficLightPlan.Function function;
	private final TrafficLightPlan.Axis axis;
	private final int preset;
	/** 直行灯是否为箭头版（灯面用直行箭头而不是圆镜）。 */
	private final boolean arrowStraight;

	/** 仅给 codec 用；实际注册的 32 道灯都用下面带参数的那个构造。 */
	public TrafficLightPlanBlock(BlockBehaviour.Properties properties) {
		this(properties, TrafficLightPlan.Function.STRAIGHT, TrafficLightPlan.Axis.NS, 1);
	}

	public TrafficLightPlanBlock(BlockBehaviour.Properties properties, TrafficLightPlan.Function function,
			TrafficLightPlan.Axis axis, int preset) {
		this(properties, function, axis, preset, false);
	}

	public TrafficLightPlanBlock(BlockBehaviour.Properties properties, TrafficLightPlan.Function function,
			TrafficLightPlan.Axis axis, int preset, boolean arrowStraight) {
		super(properties);
		this.function = function;
		this.axis = axis;
		this.preset = preset;
		this.arrowStraight = arrowStraight;
	}

	@Override
	protected MapCodec<? extends HorizontalDirectionalBlock> codec() {
		return CODEC;
	}

	@Override
	public Display phaseOf(long gameTime) {
		return TrafficLightPlan.displayOf(this.preset, this.axis, this.function, gameTime);
	}

	@Override
	public OverlayKind overlayKind() {
		return switch (this.function) {
			case STRAIGHT -> this.arrowStraight ? OverlayKind.STRAIGHT : OverlayKind.C3;
			case RIGHT -> OverlayKind.RIGHT;
			case LEFT, UTURN -> OverlayKind.LEFT;
		};
	}
}
