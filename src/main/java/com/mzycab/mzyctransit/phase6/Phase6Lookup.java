package com.mzycab.mzyctransit.phase6;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;

public final class Phase6Lookup {
   private static volatile Phase6Lookup.Source clientSource;
   private static volatile Phase6Lookup.Source serverSource;

   private Phase6Lookup() {
   }

   public static void setClientSource(Phase6Lookup.Source source) {
      clientSource = source;
   }

   public static void setServerSource(Phase6Lookup.Source source) {
      serverSource = source;
   }

   public static Phase6View view(Level level, BlockPos pos) {
      Phase6Lookup.Source source = level.isClientSide() ? clientSource : serverSource;
      if (source != null && pos != null) {
         Phase6View view = source.at(level, pos);
         return view == null ? Phase6View.IDLE : view;
      } else {
         return Phase6View.IDLE;
      }
   }

   public interface Source {
      Phase6View at(Level var1, BlockPos var2);
   }
}
