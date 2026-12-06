package com.mzycab.mzyctransit.block;

import com.mojang.serialization.MapCodec;
import com.mzycab.mzyctransit.MzycTransit;
import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;

import java.util.function.Function;

/**
 * 新版无框人行道红绿灯，模型与碰撞箱来自 jinzai_traffic_light_r2.bbmodel。
 *
 * <p>这是“全能”占位块：石斧右键打开配置界面，界面里只有「直行」一个功能（人行灯只跟
 * 同向直行相位走），选好相位与南北/东西后就替换成 {@link TrafficLightR2PlanBlock}。</p>
 */
public class TrafficLightR2Block extends DirectionalModelBlock {
	public static final MapCodec<TrafficLightR2Block> CODEC = simpleCodec(TrafficLightR2Block::new);

	public TrafficLightR2Block(BlockBehaviour.Properties properties) {
		super(properties, ModelShapes.TRAFFIC_LIGHT_R2);
	}

	@Override
	protected MapCodec<? extends HorizontalDirectionalBlock> codec() {
		return CODEC;
	}

	/** 只有石斧才响应；界面纯客户端、不改动世界，服务端只把交互吃掉。 */
	@Override
	public ItemInteractionResult useItemOn(ItemStack itemStack, BlockState state, Level level, BlockPos pos,
			Player player, InteractionHand hand, BlockHitResult hit) {
		ItemStack stack = player.getItemInHand(hand);
		if (!stack.is(Items.STONE_AXE)) {
			return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
		}
		if (level.isClientSide) {
			Function<BlockPos, Boolean> opener = MzycTransit.UNIVERSAL_SCREEN_OPENER;
			opener.apply(pos);
		}
		return ItemInteractionResult.sidedSuccess(level.isClientSide);
	}
}
