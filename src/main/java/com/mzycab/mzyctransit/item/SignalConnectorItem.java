package com.mzycab.mzyctransit.item;

import com.mzycab.mzyctransit.block.ManualButton;
import com.mzycab.mzyctransit.block.Phase6Light;
import com.mzycab.mzyctransit.phase6.Phase6Server;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Item.Properties;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

public class SignalConnectorItem extends Item {
   private final boolean connector;

   public SignalConnectorItem(boolean connector, Properties properties) {
      super(properties);
      this.connector = connector;
   }

   public InteractionResult useOn(UseOnContext context) {
      Level level = context.getLevel();
      if (level.isClientSide()) {
         return InteractionResult.SUCCESS;
      } else {
         BlockPos pos = context.getClickedPos();
         BlockState state = level.getBlockState(pos);
         boolean light = state.getBlock() instanceof Phase6Light;
         boolean button = state.getBlock() instanceof ManualButton;
         if (!light && !button) {
            return InteractionResult.PASS;
         } else if (context.getPlayer() instanceof ServerPlayer serverPlayer) {
            if (this.connector) {
               if (light) {
                  Phase6Server.clickLight(serverPlayer, pos);
               } else {
                  Phase6Server.clickButton(serverPlayer, pos);
               }
            } else if (light) {
               Phase6Server.removeClickLight(serverPlayer, pos);
            } else {
               Phase6Server.removeClickButton(serverPlayer, pos);
            }

            return InteractionResult.SUCCESS;
         } else {
            return InteractionResult.PASS;
         }
      }
   }
}
