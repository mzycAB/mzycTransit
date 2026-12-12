package com.mzycab.mzyctransit.block;

import com.mojang.serialization.MapCodec;
import com.mzycab.mzyctransit.block.entity.TrafficLightDisplayBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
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
	public static final MapCodec<TrafficLightPlanBlock> CODEC = simpleCodec(TrafficLightPlanBlock::new);

	private final TrafficLightPlan.Function function;
	private final TrafficLightPlan.Axis axis;
	private final int preset;
	/** 直行灯的灯面样式：圆圈 / 箭头 / 电车竖条；非直行功能忽略此字段。 */
	private final TrafficLightPlan.StraightStyle straightStyle;

	/** 仅给 codec 用；实际注册的灯都用下面带参数的那个构造。 */
	public TrafficLightPlanBlock(BlockBehaviour.Properties properties) {
		this(properties, TrafficLightPlan.Function.STRAIGHT, TrafficLightPlan.Axis.NS, 1);
	}

	public TrafficLightPlanBlock(BlockBehaviour.Properties properties, TrafficLightPlan.Function function,
			TrafficLightPlan.Axis axis, int preset) {
		this(properties, function, axis, preset, TrafficLightPlan.StraightStyle.CIRCLE);
	}

	/** 旧签名：{@code true} 表示箭头版直行，等价于 {@link TrafficLightPlan.StraightStyle#ARROW}。 */
	public TrafficLightPlanBlock(BlockBehaviour.Properties properties, TrafficLightPlan.Function function,
			TrafficLightPlan.Axis axis, int preset, boolean arrowStraight) {
		this(properties, function, axis, preset,
				arrowStraight ? TrafficLightPlan.StraightStyle.ARROW : TrafficLightPlan.StraightStyle.CIRCLE);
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
	protected MapCodec<? extends HorizontalDirectionalBlock> codec() {
		return CODEC;
	}

	@Override
	public Display phaseOf(long gameTime) {
		return TrafficLightPlan.displayOf(this.preset, this.axis, this.function, gameTime);
	}

	/**
	 * 带位置的相位查询：把这道灯的“初始时间偏移”加进时钟再算。
	 *
	 * <p>偏移存在显示承载实体里（石斧右键的屏蔽界面可改），只影响“按相位表自走”的灯；
	 * 相位 6 的子类自己重写了 {@link #phaseAt}，不会走到这里。相位 5 的黄闪本身与时刻无关，
	 * 被自定义相位板接管时又由路口统一给灯面，所以偏移在那两种情况下自然不生效。</p>
	 */
	@Override
	public Display phaseAt(Level level, BlockPos pos, long gameTime) {
		return phaseOf(gameTime + TrafficLightDisplayBlockEntity.offsetAt(level, pos));
	}

	/** 相位表灯的绿灯末段闪烁：剩余 tick 直接问本道灯的相位表（同样带上初始偏移）。 */
	@Override
	public int greenRemainingAt(Level level, BlockPos pos, long gameTime) {
		return TrafficLightPlan.greenRemaining(this.preset, this.axis, this.function,
				gameTime + TrafficLightDisplayBlockEntity.offsetAt(level, pos));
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
