package com.mzycab.mzyctransit.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mzycab.mzyctransit.MzycTransit;
import com.mzycab.mzyctransit.block.Display;
import com.mzycab.mzyctransit.block.GreenFlash;
import com.mzycab.mzyctransit.block.OverlayKind;
import com.mzycab.mzyctransit.block.PedestrianDisplay;
import com.mzycab.mzyctransit.block.TrafficLightC3Block;
import com.mzycab.mzyctransit.block.TrafficLightH10PlanBlock;
import com.mzycab.mzyctransit.block.TrafficLightOverlayBlock;
import com.mzycab.mzyctransit.block.TrafficLightPlanBlock;
import com.mzycab.mzyctransit.block.TrafficLightR2DisplayBlock;
import com.mzycab.mzyctransit.block.TrafficLightR2PlanBlock;
import com.mzycab.mzyctransit.block.entity.TrafficLightDisplayBlockEntity;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.block.BlockModelRenderState;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider.Context;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer.CrumblingOverlay;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

public class TrafficLightDisplayRenderer implements BlockEntityRenderer<TrafficLightDisplayBlockEntity, TrafficLightDisplayRenderer.State> {
   private static final int DISPLAY_COUNT = Display.values().length;
   private static final int KIND_COUNT = OverlayKind.values().length;
   private static final BlockState[] OVERLAY_STATES = new BlockState[KIND_COUNT * DISPLAY_COUNT * 4];
   private static final BlockState[] R2_STATES = new BlockState[PedestrianDisplay.values().length * 4];
   private static final double H10_RED_X = 16.93;
   private static final double H10_YELLOW_X = 7.93;
   private static final double H10_GREEN_X = -1.07;
   private static final double H10_LAMP_Y = 8.054;
   private static final double C3_LAMP_X = 8.0;
   private static final double C3_GREEN_Y = 0.0;
   private static final double C3_YELLOW_Y = 8.0;
   private static final double C3_RED_Y = 16.0;

   public TrafficLightDisplayRenderer(Context context) {
   }

   public TrafficLightDisplayRenderer.State createRenderState() {
      return new TrafficLightDisplayRenderer.State();
   }

   private static BlockState overlayState(OverlayKind kind, Display display, Direction facing) {
      int index = (kind.ordinal() * DISPLAY_COUNT + display.ordinal()) * 4 + facing.get2DDataValue();
      BlockState cached = OVERLAY_STATES[index];
      if (cached == null) {
         cached = (BlockState)((BlockState)((BlockState)MzycTransit.TRAFFIC_LIGHT_DISPLAY.defaultBlockState().setValue(TrafficLightOverlayBlock.KIND, kind))
               .setValue(TrafficLightOverlayBlock.DISPLAY, display))
            .setValue(TrafficLightOverlayBlock.FACING, facing);
         OVERLAY_STATES[index] = cached;
      }

      return cached;
   }

   private static BlockState r2State(PedestrianDisplay state, Direction facing) {
      int index = state.ordinal() * 4 + facing.get2DDataValue();
      BlockState cached = R2_STATES[index];
      if (cached == null) {
         cached = (BlockState)((BlockState)MzycTransit.TRAFFIC_LIGHT_R2_DISPLAY.defaultBlockState().setValue(TrafficLightR2DisplayBlock.STATE, state))
            .setValue(TrafficLightR2DisplayBlock.FACING, facing);
         R2_STATES[index] = cached;
      }

      return cached;
   }

   public int getViewDistance() {
      return 256;
   }

   public void extractRenderState(
      TrafficLightDisplayBlockEntity entity, TrafficLightDisplayRenderer.State state, float partialTick, Vec3 cameraPosition, CrumblingOverlay breakProgress
   ) {
      BlockEntityRenderer.super.extractRenderState(entity, state, partialTick, cameraPosition, breakProgress);
      state.primary.clear();
      state.secondary.clear();
      state.hasSecondary = false;
      state.offsetX = 0.0;
      state.offsetY = 0.0;
      state.offsetZ = 0.0;
      BlockState blockState = entity.getBlockState();
      if (blockState.getBlock() instanceof TrafficLightC3Block lightBlock) {
         if (blockState.getValue(TrafficLightC3Block.DISPLAY) != Display.OFF) {
            Level level = entity.getLevel();
            if (level != null) {
               BlockPos pos = entity.getBlockPos();
               long gameTime = level.getGameTime();
               if (lightBlock instanceof TrafficLightR2PlanBlock pedestrian) {
                  extractPedestrian(pedestrian, blockState, level, pos, gameTime, partialTick, state);
               } else {
                  OverlayKind kind = lightBlock.overlayKind();
                  if (kind != OverlayKind.NONE) {
                     Display display = lightBlock.phaseAt(level, pos, gameTime);
                     int greenRemaining = display.isGreenFamily() ? lightBlock.greenRemainingAt(level, pos, gameTime) : -1;
                     if (lightBlock instanceof TrafficLightPlanBlock plan && plan.preset() == 5) {
                        Display override = CustomPhaseClientData.displayAt(level, pos, gameTime);
                        if (override != null) {
                           display = override;
                           greenRemaining = override.isGreenFamily() ? CustomPhaseClientData.greenRemainingAt(level, pos, gameTime) : 0;
                        }
                     }

                     if (display != Display.FLASH_DARK && display != Display.OFF) {
                        Direction facing = (Direction)blockState.getValue(TrafficLightOverlayBlock.FACING);
                        boolean lampDark = GreenFlash.isDark((double)((float)greenRemaining - partialTick));
                        if (blockState.getBlock() instanceof TrafficLightH10PlanBlock) {
                           Display lens = baseColor(display);
                           if (!lampDark) {
                              applyHorizontalLampOffset(state, facing, lens);
                              addModel(state.primary, overlayState(kind, lens, facing));
                           }

                           if (lens != display && kind != OverlayKind.TRAM) {
                              state.hasSecondary = true;
                              addModel(state.secondary, overlayState(OverlayKind.DIGIT, display, facing));
                           }
                        } else if (lampDark) {
                           if (kind != OverlayKind.TRAM) {
                              addModel(state.primary, overlayState(OverlayKind.DIGIT, display, facing));
                           }
                        } else {
                           addModel(state.primary, overlayState(kind, display, facing));
                        }
                     }
                  }
               }
            }
         }
      }
   }

   public void submit(TrafficLightDisplayRenderer.State state, PoseStack poseStack, SubmitNodeCollector submitNodeCollector, CameraRenderState camera) {
      if (!state.primary.isEmpty()) {
         boolean offset = state.offsetX != 0.0 || state.offsetY != 0.0 || state.offsetZ != 0.0;
         if (offset) {
            poseStack.pushPose();
            poseStack.translate(state.offsetX, state.offsetY, state.offsetZ);
         }

         submitParts(state.primary, poseStack, submitNodeCollector);
         if (offset) {
            poseStack.popPose();
         }
      }

      if (state.hasSecondary && !state.secondary.isEmpty()) {
         submitParts(state.secondary, poseStack, submitNodeCollector);
      }
   }

   private static void submitParts(List<BlockStateModelPart> parts, PoseStack poseStack, SubmitNodeCollector submitNodeCollector) {
      submitNodeCollector.submitBlockModel(poseStack, RenderTypes.cutoutMovingBlock(), parts, BlockModelRenderState.EMPTY_TINTS, 15728880, 0, 0);
   }

   private static void addModel(List<BlockStateModelPart> target, BlockState blockState) {
      BlockStateModel model = Minecraft.getInstance().getModelManager().getBlockStateModelSet().get(blockState);
      model.collectParts(RandomSource.create(0L), target);
   }

   private static void extractPedestrian(
      TrafficLightR2PlanBlock block,
      BlockState blockState,
      Level level,
      BlockPos pos,
      long gameTime,
      float partialTick,
      TrafficLightDisplayRenderer.State state
   ) {
      Display display = block.phaseAt(level, pos, gameTime);
      int greenRemaining = display.isGreenFamily() ? block.greenRemainingAt(level, pos, gameTime) : 0;
      boolean fromJunction = false;
      if (block.preset() == 5) {
         Display override = CustomPhaseClientData.displayAt(level, pos, gameTime);
         if (override != null) {
            display = override;
            fromJunction = true;
            greenRemaining = override.isGreenFamily() ? CustomPhaseClientData.greenRemainingAt(level, pos, gameTime) : 0;
         }
      }

      boolean counting = greenRemaining > 0 && greenRemaining <= 300;
      boolean lampDark = GreenFlash.isDark((double)((float)greenRemaining - partialTick));
      PedestrianDisplay lamp = display.isGreenFamily()
         ? (lampDark ? PedestrianDisplay.OFF : PedestrianDisplay.GREEN)
         : (display.isRedFamily() || (fromJunction && display.isYellow()) ? PedestrianDisplay.RED : PedestrianDisplay.OFF);
      Direction facing = (Direction)blockState.getValue(TrafficLightOverlayBlock.FACING);
      if (counting) {
         int digit = (greenRemaining + 20 - 1) / 20;
         addModel(state.primary, r2State(lampDark ? PedestrianDisplay.digitOf(digit) : PedestrianDisplay.countOf(digit), facing));
      } else {
         addModel(state.primary, r2State(lamp, facing));
      }
   }

   private static Display baseColor(Display display) {
      if (display.isGreenFamily()) {
         return Display.GREEN;
      } else {
         return display.isRedFamily() ? Display.RED : display;
      }
   }

   private static void applyHorizontalLampOffset(TrafficLightDisplayRenderer.State state, Direction facing, Display display) {
      double targetX;
      double sourceY;
      if (display.isRedFamily()) {
         targetX = 16.93;
         sourceY = 16.0;
      } else if (display.isGreenFamily()) {
         targetX = -1.07;
         sourceY = 0.0;
      } else {
         targetX = 7.93;
         sourceY = 8.0;
      }

      double dx = (targetX - 8.0) / 16.0;
      double dy = (8.054 - sourceY) / 16.0;

      state.offsetX = switch (facing) {
         case EAST -> 0.0;
         case SOUTH -> -dx;
         case WEST -> 0.0;
         default -> dx;
      };
      state.offsetY = dy;

      state.offsetZ = switch (facing) {
         case EAST -> dx;
         case WEST -> -dx;
         default -> 0.0;
      };
   }

   public static final class State extends BlockEntityRenderState {
      final List<BlockStateModelPart> primary = new ObjectArrayList();
      final List<BlockStateModelPart> secondary = new ObjectArrayList();
      boolean hasSecondary;
      double offsetX;
      double offsetY;
      double offsetZ;
   }
}
