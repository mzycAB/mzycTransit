package com.mzycab.mzyctransit.block;

import com.mzycab.mzyctransit.phase6.Phase6Lookup;
import com.mzycab.mzyctransit.phase6.Phase6Sequence;
import com.mzycab.mzyctransit.phase6.Phase6View;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockBehaviour.Properties;

public class TrafficLightR2Phase6Block extends TrafficLightR2PlanBlock implements Phase6Light {
   public TrafficLightR2Phase6Block(Properties properties) {
      this(properties, TrafficLightPlan.Axis.NS);
   }

   public TrafficLightR2Phase6Block(Properties properties, TrafficLightPlan.Axis axis) {
      super(properties, axis, 1);
   }

   @Override
   public Display phaseOf(long gameTime) {
      return Display.RED;
   }

   @Override
   public Display phaseAt(Level level, BlockPos pos, long gameTime) {
      Phase6View view = Phase6Lookup.view(level, pos);
      return Phase6Sequence.pedestrianDisplay(view.pedGreenTicks(), view.triggerTime(), gameTime);
   }

   @Override
   public int greenRemaining(long gameTime) {
      return 0;
   }

   @Override
   public int greenRemainingAt(Level level, BlockPos pos, long gameTime) {
      Phase6View view = Phase6Lookup.view(level, pos);
      return Phase6Sequence.pedestrianGreenRemaining(view.pedGreenTicks(), view.triggerTime(), gameTime);
   }

   @Override
   public boolean pedestrian() {
      return true;
   }
}
