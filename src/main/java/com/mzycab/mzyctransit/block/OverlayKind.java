package com.mzycab.mzyctransit.block;

import net.minecraft.util.StringRepresentable;

public enum OverlayKind implements StringRepresentable {
   NONE("none"),
   C3("c3"),
   STRAIGHT("straight"),
   LEFT("left"),
   RIGHT("right"),
   UTURN("uturn"),
   TRAM("tram"),
   DIGIT("digit");

   private final String name;

   private OverlayKind(String name) {
      this.name = name;
   }

   public String getSerializedName() {
      return this.name;
   }
}
