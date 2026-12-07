package com.mzycab.mzyctransit.block;

import com.mzycab.mzyctransit.phase6.Phase6Lookup;
import com.mzycab.mzyctransit.phase6.Phase6Sequence;
import com.mzycab.mzyctransit.phase6.Phase6View;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockBehaviour.Properties;

public class TrafficLightH10Phase6Block extends TrafficLightH10PlanBlock implements Phase6Light {
   public TrafficLightH10Phase6Block(Properties properties) {
      this(properties, TrafficLightPlan.Function.STRAIGHT, TrafficLightPlan.Axis.NS, TrafficLightPlan.StraightStyle.CIRCLE);
   }

   public TrafficLightH10Phase6Block(
      Properties properties, TrafficLightPlan.Function function, TrafficLightPlan.Axis axis, TrafficLightPlan.StraightStyle straightStyle
   ) {
      super(properties, function, axis, 1, straightStyle);
   }

   @Override
   public Display phaseOf(long gameTime) {
      return Display.GREEN;
   }

   @Override
   public Display phaseAt(Level level, BlockPos pos, long gameTime) {
      Phase6View view = Phase6Lookup.view(level, pos);
      return Phase6Sequence.vehicleDisplay(view.pedGreenTicks(), view.triggerTime(), gameTime);
   }

   @Override
   public int greenRemainingAt(Level level, BlockPos pos, long gameTime) {
      Phase6View view = Phase6Lookup.view(level, pos);
      return Phase6Sequence.vehicleGreenRemaining(view.pedGreenTicks(), view.triggerTime(), gameTime);
   }

   @Override
   public boolean pedestrian() {
      return false;
   }
}
