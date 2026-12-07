package com.mzycab.mzyctransit.block;

import java.util.Arrays;
import java.util.List;

public final class TrafficLightPlan {
   public static final int PRESET_COUNT = 5;
   public static final int FLASHING_PRESET = 5;
   private static final int FLASH_ON_TICKS = 20;
   private static final int FLASH_PERIOD_TICKS = 40;
   private static final int YELLOW_TICKS = 60;
   private static final int STRAIGHT_GREEN_TICKS = 520;
   private static final int LEFT_GREEN_TICKS = 220;
   private static final int STEP_TICKS = 20;
   private static final int GREEN_DIGITS = 10;
   private static final int RED_DIGITS = 15;
   private static final byte GREEN = 0;
   private static final byte YELLOW = 1;
   private static final byte RED = 2;
   private static final byte DARK = 3;
   private static final int AXIS_COUNT = TrafficLightPlan.Axis.values().length;
   private static final int FUNCTION_COUNT = TrafficLightPlan.Function.values().length;
   private static final List<List<TrafficLightPlan.Step>> PRESETS = List.of(
      List.of(step(TrafficLightPlan.Axis.NS, false), step(TrafficLightPlan.Axis.EW, false)),
      List.of(step(TrafficLightPlan.Axis.NS, false), step(TrafficLightPlan.Axis.NS, true), step(TrafficLightPlan.Axis.EW, false)),
      List.of(step(TrafficLightPlan.Axis.NS, false), step(TrafficLightPlan.Axis.EW, false), step(TrafficLightPlan.Axis.EW, true)),
      List.of(
         step(TrafficLightPlan.Axis.NS, false),
         step(TrafficLightPlan.Axis.NS, true),
         step(TrafficLightPlan.Axis.EW, false),
         step(TrafficLightPlan.Axis.EW, true)
      )
   );
   private static final int[][][][] SOURCES = buildSources();
   private static final TrafficLightPlan.Plan[] PLANS = buildPlans();

   private static TrafficLightPlan.Step step(TrafficLightPlan.Axis axis, boolean left) {
      return new TrafficLightPlan.Step(axis, left, left ? 220 : 520);
   }

   private TrafficLightPlan() {
   }

   private static int index(int preset, TrafficLightPlan.Axis axis, TrafficLightPlan.Function function) {
      return (preset - 1) * AXIS_COUNT * FUNCTION_COUNT + axis.ordinal() * FUNCTION_COUNT + function.ordinal();
   }

   public static boolean hasPhase(int preset, TrafficLightPlan.Axis axis, TrafficLightPlan.Function function) {
      return SOURCES[preset - 1][axis.ordinal()][function.ordinal()].length > 0;
   }

   public static Display displayOf(int preset, TrafficLightPlan.Axis axis, TrafficLightPlan.Function function, long gameTime) {
      if (preset == 5) {
         return Math.floorMod(gameTime, 40L) < 20L ? Display.YELLOW : Display.FLASH_DARK;
      } else {
         TrafficLightPlan.Plan plan = PLANS[index(preset, axis, function)];
         int t = (int)Math.floorMod(gameTime, (long)plan.period);
         byte color = plan.color[t];
         int digit = (plan.remaining[t] + 20 - 1) / 20;
         if (color == 0) {
            return digit <= 10 ? Display.greenWith(digit) : Display.GREEN;
         } else if (color == 1) {
            return Display.YELLOW;
         } else {
            return digit <= 15 ? Display.redWith(digit) : Display.RED;
         }
      }
   }

   public static int greenRemaining(int preset, TrafficLightPlan.Axis axis, TrafficLightPlan.Function function, long gameTime) {
      if (preset == 5) {
         return -1;
      } else {
         TrafficLightPlan.Plan plan = PLANS[index(preset, axis, function)];
         int t = (int)Math.floorMod(gameTime, (long)plan.period);
         return plan.color[t] == 0 ? plan.remaining[t] : -1;
      }
   }

   private static int[][][][] buildSources() {
      int[][][][] table = new int[5][AXIS_COUNT][FUNCTION_COUNT][];

      for (int p = 0; p < 5; p++) {
         for (int a = 0; a < AXIS_COUNT; a++) {
            for (int f = 0; f < FUNCTION_COUNT; f++) {
               table[p][a][f] = new int[0];
            }
         }
      }

      straightAndTurn(table, 0, 0, 1, -1, -1);
      straightAndTurn(table, 1, 0, 2, 1, -1);
      straightAndTurn(table, 2, 0, 1, -1, 2);
      straightAndTurn(table, 3, 0, 2, 1, 3);
      follow(table, 0, TrafficLightPlan.Axis.NS, TrafficLightPlan.Function.RIGHT, 0);
      follow(table, 0, TrafficLightPlan.Axis.EW, TrafficLightPlan.Function.RIGHT, 1);
      follow(table, 1, TrafficLightPlan.Axis.NS, TrafficLightPlan.Function.RIGHT, 1);
      follow(table, 1, TrafficLightPlan.Axis.EW, TrafficLightPlan.Function.RIGHT, 2);
      follow(table, 2, TrafficLightPlan.Axis.NS, TrafficLightPlan.Function.RIGHT, 0);
      follow(table, 2, TrafficLightPlan.Axis.EW, TrafficLightPlan.Function.RIGHT, 2);
      follow(table, 3, TrafficLightPlan.Axis.NS, TrafficLightPlan.Function.RIGHT, 1, 3);
      follow(table, 3, TrafficLightPlan.Axis.EW, TrafficLightPlan.Function.RIGHT, 1, 3);

      for (TrafficLightPlan.Axis axis : TrafficLightPlan.Axis.values()) {
         for (TrafficLightPlan.Function function : TrafficLightPlan.Function.values()) {
            follow(table, 4, axis, function, 0);
         }
      }

      return table;
   }

   private static void straightAndTurn(int[][][][] table, int preset, int nsStraight, int ewStraight, int nsLeft, int ewLeft) {
      follow(table, preset, TrafficLightPlan.Axis.NS, TrafficLightPlan.Function.STRAIGHT, nsStraight);
      follow(table, preset, TrafficLightPlan.Axis.EW, TrafficLightPlan.Function.STRAIGHT, ewStraight);
      int nsTurn = nsLeft >= 0 ? nsLeft : nsStraight;
      int ewTurn = ewLeft >= 0 ? ewLeft : ewStraight;
      follow(table, preset, TrafficLightPlan.Axis.NS, TrafficLightPlan.Function.LEFT, nsTurn);
      follow(table, preset, TrafficLightPlan.Axis.NS, TrafficLightPlan.Function.UTURN, nsTurn);
      follow(table, preset, TrafficLightPlan.Axis.EW, TrafficLightPlan.Function.LEFT, ewTurn);
      follow(table, preset, TrafficLightPlan.Axis.EW, TrafficLightPlan.Function.UTURN, ewTurn);
   }

   private static void follow(int[][][][] table, int preset, TrafficLightPlan.Axis axis, TrafficLightPlan.Function function, int... steps) {
      table[preset][axis.ordinal()][function.ordinal()] = steps;
   }

   private static TrafficLightPlan.Plan[] buildPlans() {
      TrafficLightPlan.Plan[] plans = new TrafficLightPlan.Plan[5 * AXIS_COUNT * FUNCTION_COUNT];

      for (int preset = 1; preset <= 5; preset++) {
         for (TrafficLightPlan.Axis axis : TrafficLightPlan.Axis.values()) {
            for (TrafficLightPlan.Function function : TrafficLightPlan.Function.values()) {
               plans[index(preset, axis, function)] = buildPlan(preset, axis, function);
            }
         }
      }

      return plans;
   }

   private static TrafficLightPlan.Plan buildPlan(int preset, TrafficLightPlan.Axis axis, TrafficLightPlan.Function function) {
      if (preset == 5) {
         byte[] color = new byte[40];
         Arrays.fill(color, 0, 20, (byte)1);
         Arrays.fill(color, 20, 40, (byte)3);
         int[] remaining = new int[40];
         Arrays.fill(remaining, 440);
         return new TrafficLightPlan.Plan(40, color, remaining);
      } else {
         List<TrafficLightPlan.Step> steps = PRESETS.get(preset - 1);
         int[] starts = new int[steps.size()];
         int cursor = 0;

         for (int i = 0; i < steps.size(); i++) {
            starts[i] = cursor;
            cursor += steps.get(i).greenTicks() + 60;
         }

         int period = cursor;
         byte[] color = new byte[cursor];
         Arrays.fill(color, (byte)2);

         for (int i : SOURCES[preset - 1][axis.ordinal()][function.ordinal()]) {
            int greenStart = starts[i];
            int greenEnd = Math.min(greenStart + steps.get(i).greenTicks(), period);
            Arrays.fill(color, greenStart, greenEnd, (byte)0);
            Arrays.fill(color, greenEnd, Math.min(greenEnd + 60, period), (byte)1);
         }

         int[] remaining = new int[period];
         int head = -1;

         for (int t = 0; t < period; t++) {
            if (color[t] != color[(t + period - 1) % period]) {
               head = t;
               break;
            }
         }

         if (head < 0) {
            Arrays.fill(remaining, period);
         } else {
            int tx = head;
            int done = 0;

            while (done < period) {
               int span = 1;

               while (span < period && color[(tx + span) % period] == color[tx]) {
                  span++;
               }

               for (int k = 0; k < span; k++) {
                  remaining[(tx + k) % period] = span - k;
               }

               tx = (tx + span) % period;
               done += span;
            }
         }

         return new TrafficLightPlan.Plan(period, color, remaining);
      }
   }

   public static enum Axis {
      NS("ns"),
      EW("ew");

      private final String id;

      private Axis(String id) {
         this.id = id;
      }

      public String id() {
         return this.id;
      }
   }

   public static enum Function {
      STRAIGHT("straight"),
      LEFT("left"),
      RIGHT("right"),
      UTURN("uturn");

      private final String id;

      private Function(String id) {
         this.id = id;
      }

      public String id() {
         return this.id;
      }
   }

   private static final class Plan {
      private final int period;
      private final byte[] color;
      private final int[] remaining;

      private Plan(int period, byte[] color, int[] remaining) {
         this.period = period;
         this.color = color;
         this.remaining = remaining;
      }
   }

   private static record Step(TrafficLightPlan.Axis axis, boolean left, int greenTicks) {
   }

   public static enum StraightStyle {
      CIRCLE("circle"),
      ARROW("arrow"),
      TRAM("tram");

      private final String id;

      private StraightStyle(String id) {
         this.id = id;
      }

      public String id() {
         return this.id;
      }

      public static TrafficLightPlan.StraightStyle byId(String id) {
         for (TrafficLightPlan.StraightStyle style : values()) {
            if (style.id.equals(id)) {
               return style;
            }
         }

         return CIRCLE;
      }

      public static TrafficLightPlan.StraightStyle byOrdinal(int ordinal) {
         TrafficLightPlan.StraightStyle[] values = values();
         return ordinal >= 0 && ordinal < values.length ? values[ordinal] : CIRCLE;
      }
   }
}
