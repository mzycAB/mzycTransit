package com.mzycab.mzyctransit.block;

import com.mojang.serialization.MapCodec;
import com.mzycab.mzyctransit.item.TrafficLightBrushItem;
import com.mzycab.mzyctransit.mtr.CopiedSignalItems;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * 手动红绿灯按钮（相位 6）：三个外形共用这一个类。
 *
 * <ul>
 *   <li><b>贴墙版</b>：模型背面是平的，<b>当成普通完整方块</b>用——六个面都能放、背后不需要有方块、
 *   贴着的墙拆了也不会掉；只是装在方块侧面时朝向会自动贴着点中的那一面。</li>
 *   <li><b>粗杆 / 细杆版</b>：模型里自带整段 16 px 杆体，放在杆列的哪一格都行，按钮落在杆的下段。</li>
 * </ul>
 *
 * <p><b>碰撞箱：</b>直接取建模里每个 cube 的真实包围盒（{@link ModelShapes}，由
 * {@code tools/rebuild_shapes.ps1} 生成），按下与未按下各一套，按 {@code FACING} 旋转。
 * 生成走 {@link CollisionShapes#of} 的一次性光栅化，<b>不用 {@code Shapes.or} 逐个合并</b>——
 * 后者会随盒子数量把离散网格反复重建，正是以前把启动拖到两分钟的根因。</p>
 *
 * <p><b>按下与回弹：</b>{@code PRESSED} 状态驱动模型切换，20 tick 后自动回弹，与原版石头按钮一致。
 * 拿着本模组的连接器 / 移除器 / 红绿灯刷子点按钮时<b>不按</b>，这几种工具要自己处理连线、删线、
 * 改人行绿灯时长。</p>
 */
public class ManualButtonBlock extends DirectionalModelBlock implements ManualButton {
	public static final MapCodec<ManualButtonBlock> CODEC = simpleCodec(ManualButtonBlock::new);

	/** 按下到回弹的时长：原版石头按钮就是 20 tick（木头按钮才是 30）。 */
	public static final int PRESS_TICKS = 20;

	/** 按下态的碰撞箱（圆钮缩回 0.59 px，几乎与黑底板齐平，比未按下浅一截）。 */
	private final VoxelShape[] pressedShapes;
	/** 是不是“贴墙”那一款：放在方块侧面时朝向贴着点中的那一面（不要求背后有支撑）。 */
	private final boolean wallStyle;

	/** 仅给 codec 用；实际注册的方块都用下面带参数的构造。 */
	public ManualButtonBlock(Properties properties) {
		this(properties, true, ModelShapes.MANUAL_BUTTON, ModelShapes.MANUAL_BUTTON_PRESSED);
	}

	/**
	 * @param wallStyle     true = 贴墙那一款（装在侧面时朝向贴合点中的面）
	 * @param boxes         未按下态的包围盒（{@link ModelShapes}，north 朝向）
	 * @param pressedBoxes  按下态的包围盒
	 */
	public ManualButtonBlock(Properties properties, boolean wallStyle, double[][] boxes, double[][] pressedBoxes) {
		super(properties, boxes);
		this.wallStyle = wallStyle;
		this.pressedShapes = shapesFor(pressedBoxes);
		this.registerDefaultState(this.stateDefinition.any()
				.setValue(FACING, Direction.NORTH)
				.setValue(PRESSED, Boolean.FALSE));
	}

	@Override
	protected MapCodec<? extends HorizontalDirectionalBlock> codec() {
		return CODEC;
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		super.createBlockStateDefinition(builder);
		builder.add(PRESSED);
	}

	// ---------------------------------------------------------------- 碰撞 / 选中轮廓

	@Override
	public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
		return state.getValue(PRESSED)
				? this.pressedShapes[state.getValue(FACING).get2DDataValue()]
				: super.getShape(state, level, pos, context);
	}

	// ---------------------------------------------------------------- 放置

	@Override
	public BlockState getStateForPlacement(BlockPlaceContext context) {
		if (!this.wallStyle) {
			return super.getStateForPlacement(context);
		}
		// 贴墙版：装在方块侧面时朝向就贴那个面（背面平贴墙面），
		// 装在顶面 / 底面（或悬空放）时和别的方块一样按玩家朝向转。
		Direction face = context.getClickedFace();
		if (!face.getAxis().isHorizontal()) {
			return super.getStateForPlacement(context);
		}
		return this.defaultBlockState().setValue(FACING, face).setValue(PRESSED, Boolean.FALSE);
	}

	// ---------------------------------------------------------------- 按下 / 回弹

	@Override
	public ItemInteractionResult useItemOn(ItemStack itemStack, BlockState state, Level level, BlockPos pos,
			Player player, InteractionHand hand, BlockHitResult hit) {
		if (isPhase6Tool(player.getItemInHand(hand))) {
			// 连接器 / 移除器 / 红绿灯刷子：这一下是连线、删线或改时长，绝不能把按钮按下去。
			// 只跳过方块的默认交互，物品自己的右键逻辑（MTR 连接器）照常执行。
			return ItemInteractionResult.SKIP_DEFAULT_BLOCK_INTERACTION;
		}
		if (state.getValue(PRESSED)) {
			return ItemInteractionResult.CONSUME;
		}
		if (!level.isClientSide) {
			level.setBlock(pos, state.setValue(PRESSED, Boolean.TRUE), Block.UPDATE_ALL);
			level.scheduleTick(pos, this, PRESS_TICKS);
			level.playSound(null, pos, SoundEvents.STONE_BUTTON_CLICK_ON, SoundSource.BLOCKS, 0.3F, 0.6F);
		}
		return ItemInteractionResult.sidedSuccess(level.isClientSide);
	}

	@Override
	public void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
		if (state.getValue(PRESSED)) {
			level.setBlock(pos, state.setValue(PRESSED, Boolean.FALSE), Block.UPDATE_ALL);
			level.playSound(null, pos, SoundEvents.STONE_BUTTON_CLICK_OFF, SoundSource.BLOCKS, 0.3F, 0.5F);
		}
	}

	/** 这三种工具点按钮是在干活（连线 / 删线 / 调时长），不是要按这颗按钮。 */
	private static boolean isPhase6Tool(ItemStack stack) {
		return stack.getItem() instanceof TrafficLightBrushItem || CopiedSignalItems.isModifier(stack);
	}
}
