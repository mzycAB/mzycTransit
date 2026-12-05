package com.mzycab.mzyctransit.block;

import com.mojang.serialization.MapCodec;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockBehaviour;

/**
 * 黄色红绿灯的动态灯体：相位、灯面样式、开关机与显示承载实体全部继承自
 * {@link TrafficLightPlanBlock}，只把外壳形状表换成 c5。
 *
 * <p>c5 与 c3 的灯腔、灯圈逐块一致（灯面圆心与灯镜直径也相同），因此灯镜、箭头、
 * 数码管这些薄片可以直接沿用竖向红绿灯的几何，不需要任何位移或缩放。</p>
 */
public class TrafficLightC5PlanBlock extends TrafficLightPlanBlock {
	public static final MapCodec<TrafficLightC5PlanBlock> CODEC = simpleCodec(TrafficLightC5PlanBlock::new);

	/** 仅给 codec 用；实际注册的灯都用下面带参数的那个构造。 */
	public TrafficLightC5PlanBlock(BlockBehaviour.Properties properties) {
		this(properties, TrafficLightPlan.Function.STRAIGHT, TrafficLightPlan.Axis.NS, 1);
	}

	public TrafficLightC5PlanBlock(BlockBehaviour.Properties properties, TrafficLightPlan.Function function,
			TrafficLightPlan.Axis axis, int preset) {
		this(properties, function, axis, preset, TrafficLightPlan.StraightStyle.CIRCLE);
	}

	public TrafficLightC5PlanBlock(BlockBehaviour.Properties properties, TrafficLightPlan.Function function,
			TrafficLightPlan.Axis axis, int preset, boolean arrowStraight) {
		this(properties, function, axis, preset,
				arrowStraight ? TrafficLightPlan.StraightStyle.ARROW : TrafficLightPlan.StraightStyle.CIRCLE);
	}

	public TrafficLightC5PlanBlock(BlockBehaviour.Properties properties, TrafficLightPlan.Function function,
			TrafficLightPlan.Axis axis, int preset, TrafficLightPlan.StraightStyle straightStyle) {
		super(properties, function, axis, preset, straightStyle, ModelShapes.TRAFFIC_LIGHT_C5);
	}

	@Override
	protected MapCodec<? extends HorizontalDirectionalBlock> codec() {
		return CODEC;
	}
}
