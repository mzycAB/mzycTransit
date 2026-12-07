package com.mzycab.mzyctransit.block;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockBehaviour.Properties;

public class TrafficLightStaticBlock extends TrafficLightPlanBlock implements FixedPhaseLight {
   private final Display fixed;

   public TrafficLightStaticBlock(Properties properties) {
      this(properties, TrafficLightPlan.Function.STRAIGHT, TrafficLightPlan.StraightStyle.CIRCLE, Display.RED);
   }

   public TrafficLightStaticBlock(Properties properties, TrafficLightPlan.Function function, TrafficLightPlan.StraightStyle straightStyle, Display fixed) {
      this(properties, function, straightStyle, fixed, ModelShapes.TRAFFIC_LIGHT_C3);
   }

   public TrafficLightStaticBlock(
      Properties properties, TrafficLightPlan.Function function, TrafficLightPlan.StraightStyle straightStyle, Display fixed, double[][] boxes
   ) {
      super(properties, function, TrafficLightPlan.Axis.NS, 1, straightStyle, boxes);
      this.fixed = fixed;
   }

   @Override
   public Display fixedDisplay() {
      return this.fixed;
   }

   @Override
   public Display phaseOf(long gameTime) {
      return this.fixed;
   }

   @Override
   public int greenRemainingAt(Level level, BlockPos pos, long gameTime) {
      return -1;
   }
}
