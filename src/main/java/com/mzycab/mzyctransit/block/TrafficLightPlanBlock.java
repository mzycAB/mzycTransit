package com.mzycab.mzyctransit.block;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockBehaviour.Properties;

public class TrafficLightPlanBlock extends TrafficLightC3Block {
   private final TrafficLightPlan.Function function;
   private final TrafficLightPlan.Axis axis;
   private final int preset;
   private final TrafficLightPlan.StraightStyle straightStyle;

   public TrafficLightPlanBlock(Properties properties) {
      this(properties, TrafficLightPlan.Function.STRAIGHT, TrafficLightPlan.Axis.NS, 1);
   }

   public TrafficLightPlanBlock(Properties properties, TrafficLightPlan.Function function, TrafficLightPlan.Axis axis, int preset) {
      this(properties, function, axis, preset, TrafficLightPlan.StraightStyle.CIRCLE);
   }

   public TrafficLightPlanBlock(Properties properties, TrafficLightPlan.Function function, TrafficLightPlan.Axis axis, int preset, boolean arrowStraight) {
      this(properties, function, axis, preset, arrowStraight ? TrafficLightPlan.StraightStyle.ARROW : TrafficLightPlan.StraightStyle.CIRCLE);
   }

   public TrafficLightPlanBlock(
      Properties properties, TrafficLightPlan.Function function, TrafficLightPlan.Axis axis, int preset, TrafficLightPlan.StraightStyle straightStyle
   ) {
      this(properties, function, axis, preset, straightStyle, ModelShapes.TRAFFIC_LIGHT_C3);
   }

   protected TrafficLightPlanBlock(
      Properties properties,
      TrafficLightPlan.Function function,
      TrafficLightPlan.Axis axis,
      int preset,
      TrafficLightPlan.StraightStyle straightStyle,
      double[][] boxes
   ) {
      super(properties, boxes);
      this.function = function;
      this.axis = axis;
      this.preset = preset;
      this.straightStyle = straightStyle;
   }

   @Override
   public Display phaseOf(long gameTime) {
      return TrafficLightPlan.displayOf(this.preset, this.axis, this.function, gameTime);
   }

   @Override
   public int greenRemainingAt(Level level, BlockPos pos, long gameTime) {
      return TrafficLightPlan.greenRemaining(this.preset, this.axis, this.function, gameTime);
   }

   public int preset() {
      return this.preset;
   }

   public TrafficLightPlan.Function function() {
      return this.function;
   }

   public TrafficLightPlan.Axis axis() {
      return this.axis;
   }

   public TrafficLightPlan.StraightStyle straightStyle() {
      return this.straightStyle;
   }

   @Override
   public OverlayKind overlayKind() {
      return switch (this.function) {
         case STRAIGHT -> {
            switch (this.straightStyle) {
               case CIRCLE:
                  yield OverlayKind.C3;
               case ARROW:
                  yield OverlayKind.STRAIGHT;
               case TRAM:
                  yield OverlayKind.TRAM;
               default:
                  throw new MatchException(null, null);
            }
         }
         case RIGHT -> OverlayKind.RIGHT;
         case LEFT -> OverlayKind.LEFT;
         case UTURN -> OverlayKind.UTURN;
      };
   }
}
