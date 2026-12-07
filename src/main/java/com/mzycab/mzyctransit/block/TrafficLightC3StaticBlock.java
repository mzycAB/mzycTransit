package com.mzycab.mzyctransit.block;

import com.mzycab.mzyctransit.MzycTransit;
import java.util.function.Function;
import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.BlockBehaviour.Properties;
import net.minecraft.world.phys.BlockHitResult;

public class TrafficLightC3StaticBlock extends DirectionalModelBlock {
   public TrafficLightC3StaticBlock(Properties properties) {
      this(properties, ModelShapes.TRAFFIC_LIGHT_C3);
   }

   protected TrafficLightC3StaticBlock(Properties properties, double[][] boxes) {
      super(properties, boxes);
   }

   public InteractionResult useItemOn(ItemStack itemStack, BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
      ItemStack stack = player.getItemInHand(hand);
      if (!stack.is(Items.STONE_AXE)) {
         return InteractionResult.PASS;
      } else {
         if (level.isClientSide()) {
            Function<BlockPos, Boolean> opener = MzycTransit.UNIVERSAL_SCREEN_OPENER;
            opener.apply(pos);
         }

         return level.isClientSide() ? InteractionResult.SUCCESS : InteractionResult.CONSUME;
      }
   }
}
