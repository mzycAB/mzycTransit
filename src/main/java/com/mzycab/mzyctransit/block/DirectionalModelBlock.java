package com.mzycab.mzyctransit.block;

import com.mzycab.mzyctransit.MzycTransit;
import java.util.IdentityHashMap;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Direction.Plane;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.BlockBehaviour.Properties;
import net.minecraft.world.level.block.state.StateDefinition.Builder;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

public abstract class DirectionalModelBlock extends HorizontalDirectionalBlock {
   private static final int BREAK_PARTICLE_COUNT = 16;
   private static final Map<double[][], VoxelShape[]> SHAPES_BY_BOXES = new IdentityHashMap<>();
   private final VoxelShape[] shapes;

   protected DirectionalModelBlock(Properties properties, double[][] boxes) {
      super(properties);
      this.registerDefaultState((BlockState)((BlockState)this.stateDefinition.any()).setValue(FACING, Direction.NORTH));
      this.shapes = shapesFor(boxes);
   }

   static VoxelShape[] shapesFor(double[][] boxes) {
      VoxelShape[] cached = SHAPES_BY_BOXES.get(boxes);
      if (cached != null) {
         return cached;
      } else {
         VoxelShape[] built = new VoxelShape[4];

         for (Direction direction : Plane.HORIZONTAL) {
            double[][] rotated = new double[boxes.length][];

            for (int i = 0; i < boxes.length; i++) {
               rotated[i] = rotate(direction, boxes[i]);
            }

            built[direction.get2DDataValue()] = CollisionShapes.of(rotated);
         }

         SHAPES_BY_BOXES.put(boxes, built);
         return built;
      }
   }

   static double[] rotate(Direction direction, double[] box) {
      double x0 = box[0];
      double y0 = box[1];
      double z0 = box[2];
      double x1 = box[3];
      double y1 = box[4];
      double z1 = box[5];

      return switch (direction) {
         case EAST -> new double[]{16.0 - z1, y0, x0, 16.0 - z0, y1, x1};
         case SOUTH -> new double[]{16.0 - x1, y0, 16.0 - z1, 16.0 - x0, y1, 16.0 - z0};
         case WEST -> new double[]{z0, y0, 16.0 - x1, z1, y1, 16.0 - x0};
         default -> new double[]{x0, y0, z0, x1, y1, z1};
      };
   }

   protected void affectNeighborsAfterRemoval(BlockState state, ServerLevel level, BlockPos pos, boolean movedByPiston) {
      if (level.getBlockState(pos).isAir() && !state.shouldSpawnTerrainParticles()) {
         AABB bounds = state.getShape(level, pos).bounds();
         double centerX = (double)pos.getX() + (bounds.minX + bounds.maxX) * 0.5;
         double centerY = (double)pos.getY() + (bounds.minY + bounds.maxY) * 0.5;
         double centerZ = (double)pos.getZ() + (bounds.minZ + bounds.maxZ) * 0.5;
         double spreadX = Math.max(0.1, (bounds.maxX - bounds.minX) * 0.5);
         double spreadY = Math.max(0.1, (bounds.maxY - bounds.minY) * 0.5);
         double spreadZ = Math.max(0.1, (bounds.maxZ - bounds.minZ) * 0.5);
         level.sendParticles(new BlockParticleOption(MzycTransit.BLOCK_BREAK, state), centerX, centerY, centerZ, 16, spreadX, spreadY, spreadZ, 0.02);
      }

      super.affectNeighborsAfterRemoval(state, level, pos, movedByPiston);
   }

   protected void createBlockStateDefinition(Builder<Block, BlockState> builder) {
      builder.add(new Property[]{FACING});
   }

   public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
      return this.shapes[((Direction)state.getValue(FACING)).get2DDataValue()];
   }

   public BlockState getStateForPlacement(BlockPlaceContext context) {
      return (BlockState)this.defaultBlockState().setValue(FACING, context.getHorizontalDirection().getOpposite());
   }
}
