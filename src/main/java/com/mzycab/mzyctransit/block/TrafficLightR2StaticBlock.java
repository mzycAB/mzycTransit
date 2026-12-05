package com.mzycab.mzyctransit.block;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockBehaviour;

/**
 * 人行红绿灯的常亮灯体（相位 7）：外壳与显示层全部继承自
 * {@link TrafficLightR2PlanBlock}，只把人形固定在红或绿，不跟直行相位走。
 *
 * <p>常亮绿灯没有读秒：{@link #greenRemaining(long)} 恒为 0，渲染层因此既不画数字，
 * 也不会进入绿灯末段闪烁。</p>
 */
public class TrafficLightR2StaticBlock extends TrafficLightR2PlanBlock implements FixedPhaseLight {
	public static final MapCodec<TrafficLightR2StaticBlock> CODEC = simpleCodec(TrafficLightR2StaticBlock::new);

	private final Display fixed;

	/** 仅给 codec 用；实际注册的灯都用下面带参数的那个构造。 */
	public TrafficLightR2StaticBlock(BlockBehaviour.Properties properties) {
		this(properties, Display.RED);
	}

	public TrafficLightR2StaticBlock(BlockBehaviour.Properties properties, Display fixed) {
		// 常亮灯不参与相位表，preset 用 1 占位；相位由 fixed 直接给出
		super(properties, TrafficLightPlan.Axis.NS, 1);
		this.fixed = fixed;
	}

	@Override
	protected MapCodec<? extends HorizontalDirectionalBlock> codec() {
		return CODEC;
	}

	@Override
	public Display phaseOf(long gameTime) {
		return this.fixed;
	}

	/** 常亮灯没有读秒。 */
	@Override
	public int greenRemaining(long gameTime) {
		return 0;
	}

	@Override
	public int greenRemainingAt(Level level, BlockPos pos, long gameTime) {
		return 0;
	}

	@Override
	public Display fixedDisplay() {
		return this.fixed;
	}
}
