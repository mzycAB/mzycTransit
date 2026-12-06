package com.mzycab.mzyctransit.block;

import com.mojang.serialization.MapCodec;
import com.mzycab.mzyctransit.phase6.Phase6Lookup;
import com.mzycab.mzyctransit.phase6.Phase6Sequence;
import com.mzycab.mzyctransit.phase6.Phase6View;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockBehaviour;

/**
 * 相位 6 的横向红绿灯：灯镜在渲染时按颜色平移到对应灯位，相位逻辑与
 * {@link TrafficLightPhase6Block} 完全相同。
 */
public class TrafficLightH10Phase6Block extends TrafficLightH10PlanBlock implements Phase6Light {
	public static final MapCodec<TrafficLightH10Phase6Block> CODEC = simpleCodec(TrafficLightH10Phase6Block::new);

	/** 仅给 codec 用；实际注册的灯都用下面带参数的那个构造。 */
	public TrafficLightH10Phase6Block(BlockBehaviour.Properties properties) {
		this(properties, TrafficLightPlan.Function.STRAIGHT, TrafficLightPlan.Axis.NS,
				TrafficLightPlan.StraightStyle.CIRCLE);
	}

	public TrafficLightH10Phase6Block(BlockBehaviour.Properties properties, TrafficLightPlan.Function function,
			TrafficLightPlan.Axis axis, TrafficLightPlan.StraightStyle straightStyle) {
		super(properties, function, axis, 1, straightStyle);
	}

	@Override
	protected MapCodec<? extends HorizontalDirectionalBlock> codec() {
		return CODEC;
	}

	@Override
	public Display phaseOf(long gameTime) {
		return Display.GREEN;
	}

	@Override
	public Display phaseAt(Level level, BlockPos pos, long gameTime) {
		Phase6View view = Phase6Lookup.view(level, pos);
		return Phase6Sequence.vehicleDisplay(view.pedGreenTicks(), view.triggerTime(), gameTime);
	}

	@Override
	public int greenRemainingAt(Level level, BlockPos pos, long gameTime) {
		Phase6View view = Phase6Lookup.view(level, pos);
		return Phase6Sequence.vehicleGreenRemaining(view.pedGreenTicks(), view.triggerTime(), gameTime);
	}

	@Override
	public boolean pedestrian() {
		return false;
	}
}
