package com.mzycab.mzyctransit.block;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockBehaviour.Properties;

public class TrafficLightH10StaticBlock extends TrafficLightH10PlanBlock implements FixedPhaseLight {
   private final Display fixed;

   public TrafficLightH10StaticBlock(Properties properties) {
      this(properties, TrafficLightPlan.Function.STRAIGHT, TrafficLightPlan.StraightStyle.CIRCLE, Display.RED);
   }

   public TrafficLightH10StaticBlock(Properties properties, TrafficLightPlan.Function function, TrafficLightPlan.StraightStyle straightStyle, Display fixed) {
      super(properties, function, TrafficLightPlan.Axis.NS, 1, straightStyle);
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
