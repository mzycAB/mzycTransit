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
 * 竖向红绿灯-全能：常灭静态版，没有动态循环，模型与碰撞箱复用竖向红绿灯的熄灭态。
 *
 * <p>石斧右键打开配置界面：不修改任何方块状态，界面打开与否均不在聊天栏输出任何提示。</p>
 */
public class TrafficLightC3StaticBlock extends DirectionalModelBlock {
	public static final MapCodec<TrafficLightC3StaticBlock> CODEC = simpleCodec(TrafficLightC3StaticBlock::new);

	public TrafficLightC3StaticBlock(BlockBehaviour.Properties properties) {
		this(properties, ModelShapes.TRAFFIC_LIGHT_C3);
	}

	/** 指定包围盒：黄色红绿灯的全能块用 c5 的形状表，交互与竖向红绿灯完全一致。 */
	protected TrafficLightC3StaticBlock(BlockBehaviour.Properties properties, double[][] boxes) {
		super(properties, boxes);
	}

	@Override
	protected MapCodec<? extends HorizontalDirectionalBlock> codec() {
		return CODEC;
	}

	/**
	 * 只有石斧才响应；界面纯客户端、不改动世界，所以服务端只把交互吃掉（避免二次触发）。
	 */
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
