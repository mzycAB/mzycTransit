package com.mzycab.mzyctransit.phase6;

import com.mzycab.mzyctransit.block.Display;

public final class Phase6Sequence {
   public static final int GREEN_TICKS = 200;
   public static final int YELLOW_TICKS = 60;
   public static final int BUFFER_TICKS = 20;
   public static final int DEFAULT_PED_GREEN_TICKS = 400;
   public static final int MIN_PED_GREEN_TICKS = 60;

   private Phase6Sequence() {
   }

   public static int redTicks(int pedGreenTicks) {
      return clampPedGreen(pedGreenTicks) + 20;
   }

   public static int clampPedGreen(int ticks) {
      return Math.max(60, ticks);
   }

   public static int cycleTicks(int pedGreenTicks) {
      return 260 + redTicks(pedGreenTicks);
   }

   private static long elapsed(long triggerTime, long gameTime) {
      return gameTime - triggerTime;
   }

   public static boolean isIdle(int pedGreenTicks, long triggerTime, long gameTime) {
      if (triggerTime < 0L) {
         return true;
      } else {
         long t = elapsed(triggerTime, gameTime);
         return t < 0L || t >= (long)cycleTicks(pedGreenTicks);
      }
   }

   private static boolean idle(int pedGreenTicks, long triggerTime, long gameTime) {
      return isIdle(pedGreenTicks, triggerTime, gameTime);
   }

   private static int digitOf(long remainingTicks) {
      return (int)((remainingTicks + 19L) / 20L);
   }

   public static Display vehicleDisplay(int pedGreenTicks, long triggerTime, long gameTime) {
      if (idle(pedGreenTicks, triggerTime, gameTime)) {
         return Display.GREEN;
      } else {
         long t = elapsed(triggerTime, gameTime);
         if (t < 200L) {
            int digit = digitOf(200L - t);
            return digit <= 10 ? Display.greenWith(digit) : Display.GREEN;
         } else if (t < 260L) {
            return Display.YELLOW;
         } else {
            int digit = digitOf((long)cycleTicks(pedGreenTicks) - t);
            return digit <= 15 ? Display.redWith(digit) : Display.RED;
         }
      }
   }

   public static int vehicleGreenRemaining(int pedGreenTicks, long triggerTime, long gameTime) {
      if (idle(pedGreenTicks, triggerTime, gameTime)) {
         return -1;
      } else {
         long t = elapsed(triggerTime, gameTime);
         return t < 200L ? (int)(200L - t) : -1;
      }
   }

   public static Display pedestrianDisplay(int pedGreenTicks, long triggerTime, long gameTime) {
      return pedestrianGreenRemaining(pedGreenTicks, triggerTime, gameTime) > 0 ? Display.GREEN : Display.RED;
   }

   public static int pedestrianGreenRemaining(int pedGreenTicks, long triggerTime, long gameTime) {
      if (idle(pedGreenTicks, triggerTime, gameTime)) {
         return 0;
      } else {
         long t = elapsed(triggerTime, gameTime);
         long redStart = 260L;
         long pedEnd = redStart + (long)clampPedGreen(pedGreenTicks);
         return t >= redStart && t < pedEnd ? (int)(pedEnd - t) : 0;
      }
   }
}
