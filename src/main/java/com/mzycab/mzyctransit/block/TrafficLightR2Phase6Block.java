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
 * 相位 6 的人行红绿灯：默认常红；所绑按钮一按、同组车道灯转红的那一刻转绿，
 * 亮人行绿灯时长（默认 20 秒，末 15 秒黄色读秒 15→01、同时人形按 1 秒周期闪）后转红，
 * 车道灯再多等 1 秒缓冲才回绿。
 */
public class TrafficLightR2Phase6Block extends TrafficLightR2PlanBlock implements Phase6Light {
	public static final MapCodec<TrafficLightR2Phase6Block> CODEC = simpleCodec(TrafficLightR2Phase6Block::new);

	/** 仅给 codec 用；实际注册的灯都用下面带参数的那个构造。 */
	public TrafficLightR2Phase6Block(BlockBehaviour.Properties properties) {
		this(properties, TrafficLightPlan.Axis.NS);
	}

	public TrafficLightR2Phase6Block(BlockBehaviour.Properties properties, TrafficLightPlan.Axis axis) {
		super(properties, axis, 1);
	}

	@Override
	protected MapCodec<? extends HorizontalDirectionalBlock> codec() {
		return CODEC;
	}

	/** 方块状态只区分开机 / 关机：相位 6 的人行灯开机后至少是红灯。 */
	@Override
	public Display phaseOf(long gameTime) {
		return Display.RED;
	}

	@Override
	public Display phaseAt(Level level, BlockPos pos, long gameTime) {
		Phase6View view = Phase6Lookup.view(level, pos);
		return Phase6Sequence.pedestrianDisplay(view.pedGreenTicks(), view.triggerTime(), gameTime);
	}

	/** 人行绿灯剩余 tick（绿灯读秒与末段闪烁都用它）；不跟相位表走。 */
	@Override
	public int greenRemaining(long gameTime) {
		return 0;
	}

	@Override
	public int greenRemainingAt(Level level, BlockPos pos, long gameTime) {
		Phase6View view = Phase6Lookup.view(level, pos);
		return Phase6Sequence.pedestrianGreenRemaining(view.pedGreenTicks(), view.triggerTime(), gameTime);
	}

	@Override
	public boolean pedestrian() {
		return true;
	}
}
