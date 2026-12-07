package com.mzycab.mzyctransit.item;

import com.mzycab.mzyctransit.MzycTransit;
import java.util.function.Function;
import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Item.Properties;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;

public class CustomPhaseBoardItem extends Item {
   public CustomPhaseBoardItem(Properties properties) {
      super(properties);
   }

   public InteractionResult use(Level level, Player player, InteractionHand hand) {
      if (level.isClientSide()) {
         open(player);
      }

      return level.isClientSide() ? InteractionResult.SUCCESS : InteractionResult.CONSUME;
   }

   public InteractionResult useOn(UseOnContext context) {
      Player player = context.getPlayer();
      if (context.getLevel().isClientSide() && player != null) {
         open(player);
      }

      return context.getLevel().isClientSide() ? InteractionResult.SUCCESS : InteractionResult.CONSUME;
   }

   public InteractionResult interactLivingEntity(ItemStack stack, Player player, LivingEntity target, InteractionHand hand) {
      if (player.level().isClientSide()) {
         open(player);
      }

      return player.level().isClientSide() ? InteractionResult.SUCCESS : InteractionResult.CONSUME;
   }

   private static void open(Player player) {
      Function<BlockPos, Boolean> opener = MzycTransit.CUSTOM_PHASE_SCREEN_OPENER;
      if (opener != null) {
         opener.apply(player.blockPosition());
      }
   }
}
