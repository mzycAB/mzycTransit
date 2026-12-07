package com.mzycab.mzyctransit.block;

import net.minecraft.world.level.block.state.BlockBehaviour.Properties;

public class TrafficLightC5PlanBlock extends TrafficLightPlanBlock {
   public TrafficLightC5PlanBlock(Properties properties) {
      this(properties, TrafficLightPlan.Function.STRAIGHT, TrafficLightPlan.Axis.NS, 1);
   }

   public TrafficLightC5PlanBlock(Properties properties, TrafficLightPlan.Function function, TrafficLightPlan.Axis axis, int preset) {
      this(properties, function, axis, preset, TrafficLightPlan.StraightStyle.CIRCLE);
   }

   public TrafficLightC5PlanBlock(Properties properties, TrafficLightPlan.Function function, TrafficLightPlan.Axis axis, int preset, boolean arrowStraight) {
      this(properties, function, axis, preset, arrowStraight ? TrafficLightPlan.StraightStyle.ARROW : TrafficLightPlan.StraightStyle.CIRCLE);
   }

   public TrafficLightC5PlanBlock(
      Properties properties, TrafficLightPlan.Function function, TrafficLightPlan.Axis axis, int preset, TrafficLightPlan.StraightStyle straightStyle
   ) {
      super(properties, function, axis, preset, straightStyle, ModelShapes.TRAFFIC_LIGHT_C5);
   }
}
