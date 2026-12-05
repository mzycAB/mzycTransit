package com.mzycab.mzyctransit.block;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockBehaviour;

/**
 * 横向红绿灯（h10）的常亮版本：外壳与三灯横排的显示平移逻辑继承自
 * {@link TrafficLightH10PlanBlock}，只把相位固定成一种颜色。
 *
 * <p>横向灯的三盏灯是横排的，灯镜由渲染器按颜色平移到对应格子；常亮状态下没有倒计时，
 * 所以只会画一枚灯镜，不会出现数字层。</p>
 */
public class TrafficLightH10StaticBlock extends TrafficLightH10PlanBlock implements FixedPhaseLight {
	public static final MapCodec<TrafficLightH10StaticBlock> CODEC = simpleCodec(TrafficLightH10StaticBlock::new);

	private final Display fixed;

	/** 仅给 codec 用；实际注册的灯都用下面带参数的那个构造。 */
	public TrafficLightH10StaticBlock(BlockBehaviour.Properties properties) {
		this(properties, TrafficLightPlan.Function.STRAIGHT, TrafficLightPlan.StraightStyle.CIRCLE, Display.RED);
	}

	public TrafficLightH10StaticBlock(BlockBehaviour.Properties properties, TrafficLightPlan.Function function,
			TrafficLightPlan.StraightStyle straightStyle, Display fixed) {
		super(properties, function, TrafficLightPlan.Axis.NS, 1, straightStyle);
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

	/** 常亮灯不闪。 */
	@Override
	public int greenRemainingAt(Level level, BlockPos pos, long gameTime) {
		return -1;
	}
}
