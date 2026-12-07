package com.mzycab.mzyctransit.block;

import net.minecraft.world.level.block.state.BlockBehaviour.Properties;

public class TrafficLightH10PlanBlock extends TrafficLightPlanBlock {
   public TrafficLightH10PlanBlock(Properties properties) {
      this(properties, TrafficLightPlan.Function.STRAIGHT, TrafficLightPlan.Axis.NS, 1);
   }

   public TrafficLightH10PlanBlock(Properties properties, TrafficLightPlan.Function function, TrafficLightPlan.Axis axis, int preset) {
      this(properties, function, axis, preset, TrafficLightPlan.StraightStyle.CIRCLE);
   }

   public TrafficLightH10PlanBlock(Properties properties, TrafficLightPlan.Function function, TrafficLightPlan.Axis axis, int preset, boolean arrowStraight) {
      this(properties, function, axis, preset, arrowStraight ? TrafficLightPlan.StraightStyle.ARROW : TrafficLightPlan.StraightStyle.CIRCLE);
   }

   public TrafficLightH10PlanBlock(
      Properties properties, TrafficLightPlan.Function function, TrafficLightPlan.Axis axis, int preset, TrafficLightPlan.StraightStyle straightStyle
   ) {
      super(properties, function, axis, preset, straightStyle, ModelShapes.TRAFFIC_LIGHT_H10);
   }
}
