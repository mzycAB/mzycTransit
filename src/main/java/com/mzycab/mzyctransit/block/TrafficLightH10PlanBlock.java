package com.mzycab.mzyctransit.block;

import com.mojang.serialization.MapCodec;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockBehaviour;

/**
 * 横向红绿灯的动态灯体：相位、灯面样式、开关机与显示承载实体全部继承自
 * {@link TrafficLightPlanBlock}，只把外壳形状表换成 h10。
 *
 * <p>h10 的三盏灯横向排布（灯面圆心 x ≈ -1.07 / 7.93 / 16.93，y ≈ 8.06，灯面平面 z = 12.9），
 * 灯镜直径与竖向红绿灯相同（5.5536），所以灯镜、箭头、数码管这些薄片仍然复用竖向那一套几何，
 * 只在渲染时按颜色平移到位——平移量集中在
 * {@link com.mzycab.mzyctransit.client.TrafficLightDisplayRenderer} 里。</p>
 */
public class TrafficLightH10PlanBlock extends TrafficLightPlanBlock {
	public static final MapCodec<TrafficLightH10PlanBlock> CODEC = simpleCodec(TrafficLightH10PlanBlock::new);

	/** 仅给 codec 用；实际注册的灯都用下面带参数的那个构造。 */
	public TrafficLightH10PlanBlock(BlockBehaviour.Properties properties) {
		this(properties, TrafficLightPlan.Function.STRAIGHT, TrafficLightPlan.Axis.NS, 1);
	}

	public TrafficLightH10PlanBlock(BlockBehaviour.Properties properties, TrafficLightPlan.Function function,
			TrafficLightPlan.Axis axis, int preset) {
		this(properties, function, axis, preset, TrafficLightPlan.StraightStyle.CIRCLE);
	}

	public TrafficLightH10PlanBlock(BlockBehaviour.Properties properties, TrafficLightPlan.Function function,
			TrafficLightPlan.Axis axis, int preset, boolean arrowStraight) {
		this(properties, function, axis, preset,
				arrowStraight ? TrafficLightPlan.StraightStyle.ARROW : TrafficLightPlan.StraightStyle.CIRCLE);
	}

	public TrafficLightH10PlanBlock(BlockBehaviour.Properties properties, TrafficLightPlan.Function function,
			TrafficLightPlan.Axis axis, int preset, TrafficLightPlan.StraightStyle straightStyle) {
		super(properties, function, axis, preset, straightStyle, ModelShapes.TRAFFIC_LIGHT_H10);
	}

	@Override
	protected MapCodec<? extends HorizontalDirectionalBlock> codec() {
		return CODEC;
	}
}
