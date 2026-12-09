package com.mzycab.mzyctransit.block;

import com.mojang.serialization.MapCodec;
import com.mzycab.mzyctransit.MzycTransit;
import com.mzycab.mzyctransit.block.entity.RightTurnControlSignBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionHand;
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
 * 横向「右转控制」牌：挂在横向红绿灯（h10）下方那一格，顶端与灯头底边齐平拼成一体。
 *
 * <p>牌面按 h10 灯头坐标系建模：宽 28（与灯头同宽）、高 6.4、厚 0.5，顶端 y=3.5 贴住灯头底边。
 * 做成独立方块后它自己占灯头下面一格，所以模型整体 y +16 才是同一世界位置。</p>
 */
public class RightTurnControlWideSignBlock extends DirectionalModelBlock implements EntityBlock {
	public static final MapCodec<RightTurnControlWideSignBlock> CODEC =
			simpleCodec(RightTurnControlWideSignBlock::new);

	/**
	 * 牌面在方块坐标系（north 朝向，y 已 +16）的包围盒：宽 28、高 6.4、厚 1.0
	 * （0.5 牌体 + 0.5 背板）。只有 1 个盒子 —— 碰撞箱光栅化是 1×1×1 网格，
	 * 构造代价可忽略（见 {@link CollisionShapes}）。
	 */
	private static final double[][] BOXES = {
			{-6.0D, 13.1D, 14.0D, 22.0D, 19.5D, 15.0D}
	};

	public RightTurnControlWideSignBlock(BlockBehaviour.Properties properties) {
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
