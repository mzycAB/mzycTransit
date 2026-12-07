package com.mzycab.mzyctransit.block;

import com.mzycab.mzyctransit.item.SignalConnectorItem;
import com.mzycab.mzyctransit.item.TrafficLightBrushItem;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.BlockBehaviour.Properties;
import net.minecraft.world.level.block.state.StateDefinition.Builder;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

public class ManualButtonBlock extends DirectionalModelBlock implements ManualButton {
   public static final int PRESS_TICKS = 20;
   private final VoxelShape[] pressedShapes;
   private final boolean wallStyle;

   public ManualButtonBlock(Properties properties) {
      this(properties, true, ModelShapes.MANUAL_BUTTON, ModelShapes.MANUAL_BUTTON_PRESSED);
   }

   public ManualButtonBlock(Properties properties, boolean wallStyle, double[][] boxes, double[][] pressedBoxes) {
      super(properties, boxes);
      this.wallStyle = wallStyle;
      this.pressedShapes = shapesFor(pressedBoxes);
      this.registerDefaultState(
         (BlockState)((BlockState)((BlockState)this.stateDefinition.any()).setValue(FACING, Direction.NORTH)).setValue(PRESSED, Boolean.FALSE)
      );
   }

   @Override
   protected void createBlockStateDefinition(Builder<Block, BlockState> builder) {
      super.createBlockStateDefinition(builder);
      builder.add(new Property[]{PRESSED});
   }

   @Override
   public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
      return state.getValue(PRESSED) ? this.pressedShapes[((Direction)state.getValue(FACING)).get2DDataValue()] : super.getShape(state, level, pos, context);
   }

   @Override
   public BlockState getStateForPlacement(BlockPlaceContext context) {
      if (!this.wallStyle) {
         return super.getStateForPlacement(context);
      } else {
         Direction face = context.getClickedFace();
         return !face.getAxis().isHorizontal()
            ? super.getStateForPlacement(context)
            : (BlockState)((BlockState)this.defaultBlockState().setValue(FACING, face)).setValue(PRESSED, Boolean.FALSE);
      }
   }

   public InteractionResult useItemOn(ItemStack itemStack, BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
      if (isPhase6Tool(player.getItemInHand(hand))) {
         return InteractionResult.SUCCESS;
      } else if (itemStack.getItem() instanceof SignalConnectorItem) {
         return InteractionResult.PASS;
      } else if ((Boolean)state.getValue(PRESSED)) {
         return InteractionResult.CONSUME;
      } else {
         if (!level.isClientSide()) {
            level.setBlock(pos, (BlockState)state.setValue(PRESSED, Boolean.TRUE), 3);
            level.scheduleTick(pos, this, 20);
            level.playSound(null, pos, SoundEvents.STONE_BUTTON_CLICK_ON, SoundSource.BLOCKS, 0.3F, 0.6F);
         }

         return level.isClientSide() ? InteractionResult.SUCCESS : InteractionResult.CONSUME;
      }
   }

   public void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
      if ((Boolean)state.getValue(PRESSED)) {
         level.setBlock(pos, (BlockState)state.setValue(PRESSED, Boolean.FALSE), 3);
         level.playSound(null, pos, SoundEvents.STONE_BUTTON_CLICK_OFF, SoundSource.BLOCKS, 0.3F, 0.5F);
      }
   }

   private static boolean isPhase6Tool(ItemStack stack) {
      return stack.getItem() instanceof TrafficLightBrushItem;
   }
}
