package com.mzycab.mzyctransit.block;

public final class GreenFlash {
   public static final int WINDOW_TICKS = 60;
   private static final double PERIOD_TICKS = 15.0;
   private static final double DARK_TICKS = 7.5;

   private GreenFlash() {
   }

   public static boolean isDark(int remaining) {
      return isDark((double)remaining);
   }

   public static boolean isDark(double remaining) {
      return !(remaining <= 0.0) && !(remaining > 60.0) ? (60.0 - remaining) % 15.0 < 7.5 : false;
   }
}
