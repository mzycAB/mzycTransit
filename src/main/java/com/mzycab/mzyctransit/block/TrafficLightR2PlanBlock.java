package com.mzycab.mzyctransit.block;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockBehaviour.Properties;

public class TrafficLightR2PlanBlock extends TrafficLightC3Block {
   public static final int COUNTDOWN_WINDOW_TICKS = 300;
   private final TrafficLightPlan.Axis axis;
   private final int preset;

   public TrafficLightR2PlanBlock(Properties properties) {
      this(properties, TrafficLightPlan.Axis.NS, 1);
   }

   public TrafficLightR2PlanBlock(Properties properties, TrafficLightPlan.Axis axis, int preset) {
      super(properties, ModelShapes.TRAFFIC_LIGHT_R2);
      this.axis = axis;
      this.preset = preset;
   }

   @Override
   public Display phaseOf(long gameTime) {
      if (this.preset == 5) {
         return Display.FLASH_DARK;
      } else {
         return this.greenRemaining(gameTime) > 0 ? Display.GREEN : Display.RED;
      }
   }

   public int greenRemaining(long gameTime) {
      return this.preset == 5 ? 0 : Math.max(0, TrafficLightPlan.greenRemaining(this.preset, this.axis, TrafficLightPlan.Function.STRAIGHT, gameTime));
   }

   @Override
   public int greenRemainingAt(Level level, BlockPos pos, long gameTime) {
      return this.greenRemaining(gameTime);
   }

   public int preset() {
      return this.preset;
   }

   public TrafficLightPlan.Axis axis() {
      return this.axis;
   }

   @Override
   public OverlayKind overlayKind() {
      return OverlayKind.NONE;
   }
}
