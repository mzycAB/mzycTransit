package com.mzycab.mzyctransit.item;

import com.mzycab.mzyctransit.MzycTransit;
import com.mzycab.mzyctransit.block.ManualButton;
import com.mzycab.mzyctransit.block.Phase6Light;
import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Item.Properties;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

public class TrafficLightBrushItem extends Item {
   public TrafficLightBrushItem(Properties properties) {
      super(properties);
   }

   public InteractionResult useOn(UseOnContext context) {
      Level level = context.getLevel();
      BlockPos pos = context.getClickedPos();
      BlockState state = level.getBlockState(pos);
      if (!(state.getBlock() instanceof Phase6Light) && !(state.getBlock() instanceof ManualButton)) {
         return InteractionResult.PASS;
      } else {
         if (level.isClientSide() && MzycTransit.PHASE6_SCREEN_OPENER != null) {
            MzycTransit.PHASE6_SCREEN_OPENER.apply(pos);
         }

         return level.isClientSide() ? InteractionResult.SUCCESS : InteractionResult.CONSUME;
      }
   }
}
