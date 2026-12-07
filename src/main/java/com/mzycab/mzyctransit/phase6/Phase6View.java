package com.mzycab.mzyctransit.phase6;

public record Phase6View(int pedGreenTicks, long triggerTime) {
   public static final Phase6View IDLE = new Phase6View(400, -1L);
}
