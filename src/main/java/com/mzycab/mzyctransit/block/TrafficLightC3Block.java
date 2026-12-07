package com.mzycab.mzyctransit.block;

import com.mzycab.mzyctransit.block.entity.TrafficLightDisplayBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.BlockBehaviour.Properties;
import net.minecraft.world.level.block.state.StateDefinition.Builder;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.phys.BlockHitResult;

public class TrafficLightC3Block extends DirectionalModelBlock implements EntityBlock {
   public static final EnumProperty<Display> DISPLAY = EnumProperty.create("display", Display.class);
   public static final int GREEN_TICKS = 520;
   public static final int YELLOW_TICKS = 60;
   public static final int RED_TICKS = 620;
   public static final int CYCLE_TICKS = 1200;
   public static final int COUNTDOWN_STEP_TICKS = 20;
   protected static final int GREEN_NUMBERS = 10;
   protected static final int RED_NUMBERS = 15;

   public OverlayKind overlayKind() {
      return OverlayKind.C3;
   }

   public TrafficLightC3Block(Properties properties) {
      this(properties, ModelShapes.TRAFFIC_LIGHT_C3);
   }

   protected TrafficLightC3Block(Properties properties, double[][] boxes) {
      super(properties, boxes);
   }

   public Display phaseOf(long gameTime) {
      long t = (long)Math.floorMod(gameTime, 1200);
      if (t < 520L) {
         int digitsStart = 320;
         return t < (long)digitsStart ? Display.GREEN : Display.greenWith(10 - (int)((t - (long)digitsStart) / 20L));
      } else if (t < 580L) {
         return Display.YELLOW;
      } else {
         long e = t - 520L - 60L;
         int digitsStart = 320;
         return e < (long)digitsStart ? Display.RED : Display.redWith(15 - (int)((e - (long)digitsStart) / 20L));
      }
   }

   public Display litPhaseOf(long gameTime) {
      Display display = this.phaseOf(gameTime);
      return display == Display.FLASH_DARK ? Display.YELLOW : display;
   }

   public Display phaseAt(Level level, BlockPos pos, long gameTime) {
      return this.phaseOf(gameTime);
   }

   public int greenRemainingAt(Level level, BlockPos pos, long gameTime) {
      return -1;
   }

   @Override
   protected void createBlockStateDefinition(Builder<Block, BlockState> builder) {
      super.createBlockStateDefinition(builder);
      builder.add(new Property[]{DISPLAY});
   }

   public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
      return new TrafficLightDisplayBlockEntity(pos, state);
   }

   @Override
   public BlockState getStateForPlacement(BlockPlaceContext context) {
      return (BlockState)super.getStateForPlacement(context).setValue(DISPLAY, this.litPhaseOf(context.getLevel().getGameTime()));
   }

   public InteractionResult useItemOn(ItemStack itemStack, BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
      ItemStack stack = player.getItemInHand(hand);
      if (!stack.is(Items.STONE_AXE)) {
         return InteractionResult.PASS;
      } else {
         if (!level.isClientSide()) {
            boolean turningOn = state.getValue(DISPLAY) == Display.OFF;
            Display target = turningOn ? this.litPhaseOf(level.getGameTime()) : Display.OFF;
            level.setBlock(pos, (BlockState)state.setValue(DISPLAY, target), 2);
            level.playSound(null, pos, (SoundEvent)SoundEvents.AXE_STRIP.value(), SoundSource.BLOCKS, 1.0F, 1.0F);
         }

         return level.isClientSide() ? InteractionResult.SUCCESS : InteractionResult.CONSUME;
      }
   }
}
