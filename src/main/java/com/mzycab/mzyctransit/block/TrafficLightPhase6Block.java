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
 * 相位 6 的车道灯（竖向 c3 / 黄色 c5 两个外形家族共用）：外壳、灯面样式、开关机与显示承载实体
 * 全部继承自 {@link TrafficLightPlanBlock}，相位换成“按钮触发”那一套。
 *
 * <p>没接按钮、或一次序列走完时保持绿灯；按下所绑按钮后：绿 10 秒读秒（末 3 秒闪）→ 黄 3 秒 →
 * 红（人行绿灯 + 1 秒缓冲，读秒 21→01）→ 回到常绿。</p>
 */
public class TrafficLightPhase6Block extends TrafficLightPlanBlock implements Phase6Light {
	public static final MapCodec<TrafficLightPhase6Block> CODEC = simpleCodec(TrafficLightPhase6Block::new);

	/** 仅给 codec 用；实际注册的灯都用下面带参数的那个构造。 */
	public TrafficLightPhase6Block(BlockBehaviour.Properties properties) {
		this(properties, TrafficLightPlan.Function.STRAIGHT, TrafficLightPlan.Axis.NS,
				TrafficLightPlan.StraightStyle.CIRCLE);
	}

	/** 竖向红绿灯（c3）外壳。 */
	public TrafficLightPhase6Block(BlockBehaviour.Properties properties, TrafficLightPlan.Function function,
			TrafficLightPlan.Axis axis, TrafficLightPlan.StraightStyle straightStyle) {
		this(properties, function, axis, straightStyle, ModelShapes.TRAFFIC_LIGHT_C3);
	}

	/** 指定包围盒：黄色红绿灯（c5）用这套形状表。 */
	public TrafficLightPhase6Block(BlockBehaviour.Properties properties, TrafficLightPlan.Function function,
			TrafficLightPlan.Axis axis, TrafficLightPlan.StraightStyle straightStyle, double[][] boxes) {
		super(properties, function, axis, 1, straightStyle, boxes);
	}

	@Override
	protected MapCodec<? extends HorizontalDirectionalBlock> codec() {
		return CODEC;
	}

	/** 方块状态只区分“开机 / 关机”：相位 6 的灯开机后至少是绿灯，所以默认按绿灯写。 */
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
