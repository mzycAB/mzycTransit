package com.mzycab.mzyctransit.block;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockBehaviour;

/**
 * 竖向红绿灯的动态灯体：同一套三灯外壳，按“功能 + 方向 + 相位预设”区分成多道灯，
 * 相位由 {@link TrafficLightPlan} 按世界时钟推算，行为与开关键（石斧）都继承自
 * {@link TrafficLightC3Block}。
 *
 * <p>功能决定灯面：直行用圆形灯镜（或直行箭头、电车竖条），左转 / 右转 / 调头各用
 * 对应的箭头；调头箭头是 ∩ 形折回、箭头在左柄在右。</p>
 */
public class TrafficLightPlanBlock extends TrafficLightC3Block {
	private final TrafficLightPlan.Function function;
	private final TrafficLightPlan.Axis axis;
	private final int preset;
	/** 直行灯的灯面样式：圆圈 / 箭头 / 电车竖条；非直行功能忽略此字段。 */
	private final TrafficLightPlan.StraightStyle straightStyle;

	public TrafficLightPlanBlock(BlockBehaviour.Properties properties, TrafficLightPlan.Function function,
			TrafficLightPlan.Axis axis, int preset) {
		this(properties, function, axis, preset, TrafficLightPlan.StraightStyle.CIRCLE);
	}

	public TrafficLightPlanBlock(BlockBehaviour.Properties properties, TrafficLightPlan.Function function,
			TrafficLightPlan.Axis axis, int preset, TrafficLightPlan.StraightStyle straightStyle) {
		this(properties, function, axis, preset, straightStyle, ModelShapes.TRAFFIC_LIGHT_C3);
	}

	/** 指定包围盒：黄色红绿灯的相位灯用 c5 外壳的形状表，相位逻辑完全共用。 */
	protected TrafficLightPlanBlock(BlockBehaviour.Properties properties, TrafficLightPlan.Function function,
			TrafficLightPlan.Axis axis, int preset, TrafficLightPlan.StraightStyle straightStyle,
			double[][] boxes) {
		super(properties, boxes);
		this.function = function;
		this.axis = axis;
		this.preset = preset;
		this.straightStyle = straightStyle;
	}

	@Override
	public Display phaseOf(long gameTime) {
		return TrafficLightPlan.displayOf(this.preset, this.axis, this.function, gameTime);
	}

	/** 相位表灯的绿灯末段闪烁：剩余 tick 直接问本道灯的相位表。 */
	@Override
	public int greenRemainingAt(Level level, BlockPos pos, long gameTime) {
		return TrafficLightPlan.greenRemaining(this.preset, this.axis, this.function, gameTime);
	}

	/** 相位预设序号（1..5）；相位 5 为黄闪，也是自定义相位板的候选灯。 */
	public int preset() {
		return this.preset;
	}

	/** 灯的功能：直行 / 左转 / 右转 / 掉头，界面上的箭头按它画。 */
	public TrafficLightPlan.Function function() {
		return this.function;
	}

	/** 车道方向。 */
	public TrafficLightPlan.Axis axis() {
		return this.axis;
	}

	/** 直行灯的灯面样式。 */
	public TrafficLightPlan.StraightStyle straightStyle() {
		return this.straightStyle;
	}

	@Override
	public OverlayKind overlayKind() {
		return switch (this.function) {
			case STRAIGHT -> switch (this.straightStyle) {
				case CIRCLE -> OverlayKind.C3;
				case ARROW -> OverlayKind.STRAIGHT;
				case TRAM -> OverlayKind.TRAM;
			};
			case RIGHT -> OverlayKind.RIGHT;
			case LEFT -> OverlayKind.LEFT;
			case UTURN -> OverlayKind.UTURN;
		};
	}
}
