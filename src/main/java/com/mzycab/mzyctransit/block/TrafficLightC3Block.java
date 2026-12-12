package com.mzycab.mzyctransit.block;

import com.mojang.serialization.MapCodec;
import com.mzycab.mzyctransit.MzycTransit;
import com.mzycab.mzyctransit.block.entity.TrafficLightDisplayBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.BlockHitResult;

/**
 * 竖向红绿灯的公共灯体：三灯外壳、碰撞箱、石斧交互（运作中开屏蔽界面 / 关着的灯开机）、
 * 显示承载实体都在这里，模型与碰撞箱来自 jinzai_traffic_light_c3.bbmodel。
 *
 * <p>具体相位由子类决定，实际注册的 32 道灯都是
 * {@link TrafficLightPlanBlock}，相位来自 {@link TrafficLightPlan} 的预设表。</p>
 *
 * <p><b>显示与性能：</b>灯镜、箭头与数码管这些发光薄片不进方块模型，而是由
 * {@link com.mzycab.mzyctransit.client.TrafficLightDisplayRenderer} 按
 * {@link #phaseOf(long)} 实时绘制，相位由客户端用世界时钟自行推算。因此服务端不再每秒
 * 改写 display 属性：状态不变，客户端就不会把所在区块段重新建网格（1.20.4 只在模型组
 * 变化时才标脏），城市里上百盏灯也不会再每秒触发一轮重建。display 属性如今只表示
 * “亮/灭”（关机 = {@link Display#OFF}），具体红黄绿与倒计时全由时钟决定。</p>
 */
public class TrafficLightC3Block extends DirectionalModelBlock implements EntityBlock {
	public static final MapCodec<TrafficLightC3Block> CODEC = simpleCodec(TrafficLightC3Block::new);

	/** 显示状态：关机 / 黄灯 / 绿灯倒计时 / 红灯倒计时。 */
	public static final EnumProperty<Display> DISPLAY = EnumProperty.create("display", Display.class);

	/**
	 * 封灯掩码的五个位。掩码本身存在 {@link TrafficLightDisplayBlockEntity} 里，<b>不进方块状态</b>：
	 * 放进方块状态会让每种灯的方块状态 ×32，拖慢模型烘焙与启动，也会让封灯触发区块网格重建。
	 *
	 * <p>五个灯面分别是 红灯 / 黄灯 / 绿灯 / 红色倒计时数字 / 绿色倒计时数字。
	 * 人行灯只有红人 / 绿人 / 黄 88（人行绿灯的读秒）三面，黄 88 归绿数字位。</p>
	 */
	public static final int BAN_RED = 1;
	public static final int BAN_YELLOW = 1 << 1;
	public static final int BAN_GREEN = 1 << 2;
	public static final int BAN_RED_DIGIT = 1 << 3;
	public static final int BAN_GREEN_DIGIT = 1 << 4;
	public static final int BAN_ALL = BAN_RED | BAN_YELLOW | BAN_GREEN | BAN_RED_DIGIT | BAN_GREEN_DIGIT;

	/** 相位时长（tick，20 tick = 1 秒）：绿 26 秒（倒数 10→01，每个数字 1 秒，01 保持到相位结束）→ 黄 3 秒 → 红 31 秒（倒数 15→01）。 */
	public static final int GREEN_TICKS = 520;
	public static final int YELLOW_TICKS = 60;
	public static final int RED_TICKS = 620;
	public static final int CYCLE_TICKS = GREEN_TICKS + YELLOW_TICKS + RED_TICKS;

	/** 倒计时每个数字持续 1 秒（20 tick），数完 01 后保持显示到本相位结束。 */
	public static final int COUNTDOWN_STEP_TICKS = 20;

	protected static final int GREEN_NUMBERS = 10;
	protected static final int RED_NUMBERS = 15;

	/** 薄片灯型：外壳内的灯镜 / 箭头用哪一套几何，由子类按功能覆盖。 */
	public OverlayKind overlayKind() {
		return OverlayKind.C3;
	}

	public TrafficLightC3Block(BlockBehaviour.Properties properties) {
		this(properties, ModelShapes.TRAFFIC_LIGHT_C3);
	}

	/**
	 * 指定包围盒的构造：黄色红绿灯（c5）与竖向红绿灯（c3）的灯腔、灯圈逐块一致，
	 * 只有外壳差十几块，所以两套灯共用这里的相位、开关机与显示承载实体，仅换形状表。
	 */
	protected TrafficLightC3Block(BlockBehaviour.Properties properties, double[][] boxes) {
		super(properties, boxes);
	}

	/**
	 * 南北向相位表（绿灯开头）：绿 26 秒（前 16 秒只亮绿灯，最后 10 秒倒数 10→01，每数字 1 秒）
	 * → 黄 3 秒 → 红 31 秒（前 16 秒只亮红灯，最后 15 秒倒数 15→01）。
	 * 东西向子类覆写本方法换成 红 → 绿 → 黄。
	 */
	public Display phaseOf(long gameTime) {
		long t = Math.floorMod(gameTime, CYCLE_TICKS);
		if (t < GREEN_TICKS) {
			int digitsStart = GREEN_TICKS - GREEN_NUMBERS * COUNTDOWN_STEP_TICKS;
			if (t < digitsStart) {
				return Display.GREEN;
			}
			return Display.greenWith(GREEN_NUMBERS - (int) ((t - digitsStart) / COUNTDOWN_STEP_TICKS));
		}
		if (t < GREEN_TICKS + YELLOW_TICKS) {
			return Display.YELLOW;
		}
		long e = t - GREEN_TICKS - YELLOW_TICKS;
		int digitsStart = RED_TICKS - RED_NUMBERS * COUNTDOWN_STEP_TICKS;
		if (e < digitsStart) {
			return Display.RED;
		}
		return Display.redWith(RED_NUMBERS - (int) ((e - digitsStart) / COUNTDOWN_STEP_TICKS));
	}

	/**
	 * 写进方块状态的“亮灯”形态：相位 5 的黄闪熄灭半周期不是一个可保存的开关状态，
	 * 放置时统一记成黄灯，避免石斧把“暗着的一瞬间”误判成关机。
	 */
	public Display litPhaseOf(long gameTime) {
		Display display = phaseOf(gameTime);
		return display == Display.FLASH_DARK ? Display.YELLOW : display;
	}

	/**
	 * 带位置的相位查询：默认与 {@link #phaseOf(long)} 一致。
	 *
	 * <p>相位 6 的灯要做成“按按钮分组”的，而分组是跟位置绑的，所以渲染、拦车这些能拿到
	 * 位置的地方都走这一版；拿不到位置的老代码继续走 {@link #phaseOf(long)}。</p>
	 */
	public Display phaseAt(Level level, BlockPos pos, long gameTime) {
		return phaseOf(gameTime);
	}

	/**
	 * 绿灯末段闪烁用的“绿灯还剩多少 tick”；默认 -1 表示不闪。
	 *
	 * <p>相位表灯由 {@link TrafficLightPlanBlock} 覆写，相位 6 的灯按按钮分组算，
	 * 常亮灯恒为 -1。</p>
	 */
	public int greenRemainingAt(Level level, BlockPos pos, long gameTime) {
		return -1;
	}

	@Override
	protected MapCodec<? extends HorizontalDirectionalBlock> codec() {
		return CODEC;
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		super.createBlockStateDefinition(builder);
		builder.add(DISPLAY);
	}

	/**
	 * 当前显示形态的“灯”是否被封：红族查红灯位、绿族查绿灯位、纯黄查黄灯位。
	 * 黄闪的熄灭半周期本来就不画灯，交给调用方先挡掉。
	 */
	public static boolean lampBanned(Display display, int mask) {
		if (display.isRedFamily()) {
			return (mask & BAN_RED) != 0;
		}
		if (display.isGreenFamily()) {
			return (mask & BAN_GREEN) != 0;
		}
		return display.isYellow() && (mask & BAN_YELLOW) != 0;
	}

	/** 当前显示形态的倒计时数字是否被封：红族查红数字位、绿族查绿数字位。 */
	public static boolean digitsBanned(Display display, int mask) {
		if (display.isRedFamily()) {
			return (mask & BAN_RED_DIGIT) != 0;
		}
		if (display.isGreenFamily()) {
			return (mask & BAN_GREEN_DIGIT) != 0;
		}
		return false;
	}

	/** 显示承载实体：只作为方块实体渲染器的挂载点，不带数据、不参与刻更新。 */
	@Override
	public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
		return new TrafficLightDisplayBlockEntity(pos, state);
	}

	/**
	 * 放置时默认开启，写入当前的显示状态（仅用于“亮/灭”判断，画面由客户端按时钟实时推算）。
	 */
	@Override
	public BlockState getStateForPlacement(BlockPlaceContext context) {
		return super.getStateForPlacement(context)
				.setValue(DISPLAY, litPhaseOf(context.getLevel().getGameTime()));
	}

	/**
	 * 石斧右键：
	 * <ul>
	 *   <li><b>运作中的灯（相位 1..7）</b>：打开屏蔽红绿灯界面，每个灯面各封各的；服务端只把这次
	 *   交互吃掉，方块状态一点不动。</li>
	 *   <li><b>关着的灯</b>：开机，立即对齐全局时钟相位并进入自动循环。</li>
	 * </ul>
	 */
	@Override
	public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player,
			InteractionHand hand, BlockHitResult hit) {
		ItemStack stack = player.getItemInHand(hand);
		if (!stack.is(Items.STONE_AXE)) {
			return InteractionResult.PASS;
		}
		if (state.getValue(DISPLAY) != Display.OFF) {
			// 运作中的灯：石斧右键打开屏蔽界面（纯客户端，不改动世界）
			if (level.isClientSide && MzycTransit.BAN_LIGHT_SCREEN_OPENER != null) {
				MzycTransit.BAN_LIGHT_SCREEN_OPENER.apply(pos);
			}
			return InteractionResult.sidedSuccess(level.isClientSide);
		}
		if (!level.isClientSide) {
			level.setBlock(pos, state.setValue(DISPLAY, litPhaseOf(level.getGameTime())), Block.UPDATE_CLIENTS);
			level.playSound(null, pos, SoundEvents.AXE_STRIP, SoundSource.BLOCKS, 1.0F, 1.0F);
		}
		return InteractionResult.sidedSuccess(level.isClientSide);
	}
}
