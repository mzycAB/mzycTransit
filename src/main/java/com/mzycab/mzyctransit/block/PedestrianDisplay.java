package com.mzycab.mzyctransit.block;

import net.minecraft.util.StringRepresentable;

public enum PedestrianDisplay implements StringRepresentable {
   RED("red"),
   GREEN("green"),
   OFF("off"),
   C15("c15"),
   C14("c14"),
   C13("c13"),
   C12("c12"),
   C11("c11"),
   C10("c10"),
   C09("c09"),
   C08("c08"),
   C07("c07"),
   C06("c06"),
   C05("c05"),
   C04("c04"),
   C03("c03"),
   C02("c02"),
   C01("c01"),
   D15("d15"),
   D14("d14"),
   D13("d13"),
   D12("d12"),
   D11("d11"),
   D10("d10"),
   D09("d09"),
   D08("d08"),
   D07("d07"),
   D06("d06"),
   D05("d05"),
   D04("d04"),
   D03("d03"),
   D02("d02"),
   D01("d01");

   private static final PedestrianDisplay[] COUNTS = new PedestrianDisplay[]{null, C01, C02, C03, C04, C05, C06, C07, C08, C09, C10, C11, C12, C13, C14, C15};
   private static final PedestrianDisplay[] DIGITS = new PedestrianDisplay[]{null, D01, D02, D03, D04, D05, D06, D07, D08, D09, D10, D11, D12, D13, D14, D15};
   private final String name;

   private PedestrianDisplay(String name) {
      this.name = name;
   }

   public static PedestrianDisplay countOf(int digit) {
      return COUNTS[Math.min(Math.max(digit, 1), 15)];
   }

   public static PedestrianDisplay digitOf(int digit) {
      return DIGITS[Math.min(Math.max(digit, 1), 15)];
   }

   public String getSerializedName() {
      return this.name;
   }
}
