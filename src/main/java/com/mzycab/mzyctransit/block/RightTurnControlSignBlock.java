package com.mzycab.mzyctransit.block;

import com.mojang.serialization.MapCodec;
import com.mzycab.mzyctransit.MzycTransit;
import com.mzycab.mzyctransit.block.entity.RightTurnControlSignBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;

/**
 * 上海式「右转控制」牌：单独一件物品，放在竖直红绿灯右侧那一格里与灯头拼成一体。
 *
 * <p><b>为什么坐标要平移 +16：</b>牌面是按灯头方块坐标系建模的（x -3.667 ~ 3），
 * 贴着灯头左外缘、并往灯头那一格探进 3 像素。做成独立方块后它自己占灯头左边一格，
 * 所以模型整体 x +16 才是同一世界位置——玩家把牌子放在灯头右侧一格，画面就和直接
 * 并进灯头模型完全一样。</p>
 *
 * <p>牌体本身的方块模型只画白框 + 黑面；「右转控制」四个字是零厚度薄片，
 * 由 {@code RightTurnControlSignRenderer} 用全亮管线单独画（和红绿灯灯面同款自发光）。</p>
 */
public class RightTurnControlSignBlock extends DirectionalModelBlock implements EntityBlock {
	public static final MapCodec<RightTurnControlSignBlock> CODEC = simpleCodec(RightTurnControlSignBlock::new);

	/**
	 * 牌面在方块坐标系（north 朝向，x 已 +16）的包围盒：宽 6.667、高 25.5、厚 1.0
	 * （0.5 牌体 + 0.5 背板）。和模型完全一致，包括伸进灯头那一格的那一截。
	 */
	private static final double[][] BOXES = {
			{12.3333D, -4.5D, 14.0D, 19.0D, 21.0D, 15.0D}
	};

	public RightTurnControlSignBlock(BlockBehaviour.Properties properties) {
		super(properties, BOXES);
	}

	@Override
	protected MapCodec<? extends HorizontalDirectionalBlock> codec() {
		return CODEC;
	}

	/** 只作为文字自发光层的渲染挂载点，不带数据、不参与刻更新。 */
	@Override
	public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
		return new RightTurnControlSignBlockEntity(pos, state);
	}

	/**
	 * 石斧右键：打开屏蔽界面（只有一枚圆圈按钮）。屏蔽后这块牌子上的字不再发光。
	 * 其他物品右键一律放过去，不做任何事。
	 */
	@Override
	public ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
			Player player, InteractionHand hand, BlockHitResult hit) {
		if (!stack.is(Items.STONE_AXE)) {
			return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
		}
		if (level.isClientSide && MzycTransit.BAN_LIGHT_SCREEN_OPENER != null) {
			MzycTransit.BAN_LIGHT_SCREEN_OPENER.apply(pos);
		}
		return ItemInteractionResult.sidedSuccess(level.isClientSide);
	}
}
