package com.mzycab.mzyctransit.block;

import net.minecraft.util.StringRepresentable;

public enum Display implements StringRepresentable {
   OFF("off"),
   GREEN("green"),
   GREEN_10("green_10"),
   GREEN_09("green_09"),
   GREEN_08("green_08"),
   GREEN_07("green_07"),
   GREEN_06("green_06"),
   GREEN_05("green_05"),
   GREEN_04("green_04"),
   GREEN_03("green_03"),
   GREEN_02("green_02"),
   GREEN_01("green_01"),
   YELLOW("yellow"),
   FLASH_DARK("flash_dark"),
   RED("red"),
   RED_15("red_15"),
   RED_14("red_14"),
   RED_13("red_13"),
   RED_12("red_12"),
   RED_11("red_11"),
   RED_10("red_10"),
   RED_09("red_09"),
   RED_08("red_08"),
   RED_07("red_07"),
   RED_06("red_06"),
   RED_05("red_05"),
   RED_04("red_04"),
   RED_03("red_03"),
   RED_02("red_02"),
   RED_01("red_01");

   private static final Display[] GREENS = new Display[]{GREEN_10, GREEN_09, GREEN_08, GREEN_07, GREEN_06, GREEN_05, GREEN_04, GREEN_03, GREEN_02, GREEN_01};
   private static final Display[] REDS = new Display[]{
      RED_15, RED_14, RED_13, RED_12, RED_11, RED_10, RED_09, RED_08, RED_07, RED_06, RED_05, RED_04, RED_03, RED_02, RED_01
   };
   private final String name;
   private final boolean greenFamily;
   private final boolean redFamily;

   private Display(String name) {
      this.name = name;
      this.greenFamily = name.startsWith("green");
      this.redFamily = name.startsWith("red");
   }

   public boolean isGreenFamily() {
      return this.greenFamily;
   }

   public boolean isRedFamily() {
      return this.redFamily;
   }

   public boolean isYellow() {
      return this == YELLOW;
   }

   public static Display greenWith(int count) {
      return GREENS[10 - count];
   }

   public static Display redWith(int count) {
      if (count < 1) {
         count = 1;
      } else if (count > 15) {
         count = 15;
      }

      return REDS[15 - count];
   }

   public boolean isLit() {
      return this != OFF;
   }

   public String getSerializedName() {
      return this.name;
   }
}
