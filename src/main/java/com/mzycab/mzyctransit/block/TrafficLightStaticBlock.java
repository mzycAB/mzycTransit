package com.mzycab.mzyctransit.block;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockBehaviour;

/**
 * 常亮红绿灯的灯体（竖向 c3 / 黄色 c5 两个外形家族共用）：
 * 外壳、碰撞箱、石斧开关机、显示承载实体全部继承自 {@link TrafficLightPlanBlock}，
 * 唯一区别是 {@link #phaseOf(long)} 恒定返回一个颜色，不跟相位表走。
 *
 * <p>相位号刻意留成 1 之外的占位值，配合 {@link FixedPhaseLight} 标记，渲染层不会拿它去查
 * 相位表里的“绿灯剩余 tick”，因此常亮绿灯也不会闪烁。</p>
 */
public class TrafficLightStaticBlock extends TrafficLightPlanBlock implements FixedPhaseLight {
	public static final MapCodec<TrafficLightStaticBlock> CODEC = simpleCodec(TrafficLightStaticBlock::new);

	/** 常亮灯不参与相位表，preset 只作占位；用 1 是为了任何按 1..5 取表的代码都不会越界。 */
	private static final int PLACEHOLDER_PRESET = 1;

	private final Display fixed;

	/** 仅给 codec 用；实际注册的灯都用下面带参数的那个构造。 */
	public TrafficLightStaticBlock(BlockBehaviour.Properties properties) {
		this(properties, TrafficLightPlan.Function.STRAIGHT, TrafficLightPlan.StraightStyle.CIRCLE, Display.RED);
	}

	/** 竖向红绿灯（c3）外壳。 */
	public TrafficLightStaticBlock(BlockBehaviour.Properties properties, TrafficLightPlan.Function function,
			TrafficLightPlan.StraightStyle straightStyle, Display fixed) {
		this(properties, function, straightStyle, fixed, ModelShapes.TRAFFIC_LIGHT_C3);
	}

	/** 指定包围盒：黄色红绿灯（c5）用这套形状表。 */
	public TrafficLightStaticBlock(BlockBehaviour.Properties properties, TrafficLightPlan.Function function,
			TrafficLightPlan.StraightStyle straightStyle, Display fixed, double[][] boxes) {
		super(properties, function, TrafficLightPlan.Axis.NS, PLACEHOLDER_PRESET, straightStyle, boxes);
		this.fixed = fixed;
	}

	@Override
	protected MapCodec<? extends HorizontalDirectionalBlock> codec() {
		return CODEC;
	}

	@Override
	public Display fixedDisplay() {
		return this.fixed;
	}

	@Override
	public Display phaseOf(long gameTime) {
		return this.fixed;
	}

	/** 常亮灯不闪：绿灯永远不进入末段闪烁。 */
	@Override
	public int greenRemainingAt(Level level, BlockPos pos, long gameTime) {
		return -1;
	}
}
