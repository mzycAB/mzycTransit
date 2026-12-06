package com.mzycab.mzyctransit.item;

import com.mzycab.mzyctransit.MzycTransit;
import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;

import java.util.function.Function;

/**
 * 自定义相位板。
 *
 * <p>和 MTR 的铁路仪表板一样，它是一个<b>纯物品</b>，不是方块：拿在手里对着空气、
 * 方块、实体右键，都是直接打开红绿灯控制界面，不会把任何东西放到地上。</p>
 */
public class CustomPhaseBoardItem extends Item {
	public CustomPhaseBoardItem(Properties properties) {
		super(properties);
	}

	@Override
	public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
		if (level.isClientSide) {
			open(player);
		}
		return InteractionResultHolder.sidedSuccess(player.getItemInHand(hand), level.isClientSide);
	}

	@Override
	public InteractionResult useOn(UseOnContext context) {
		final Player player = context.getPlayer();
		if (context.getLevel().isClientSide && player != null) {
			open(player);
		}
		return InteractionResult.sidedSuccess(context.getLevel().isClientSide);
	}

	@Override
	public InteractionResult interactLivingEntity(ItemStack stack, Player player, LivingEntity target,
			InteractionHand hand) {
		if (player.level().isClientSide) {
			open(player);
		}
		return InteractionResult.sidedSuccess(player.level().isClientSide);
	}

	private static void open(Player player) {
		final Function<BlockPos, Boolean> opener = MzycTransit.CUSTOM_PHASE_SCREEN_OPENER;
		if (opener != null) {
			opener.apply(player.blockPosition());
		}
	}
}
