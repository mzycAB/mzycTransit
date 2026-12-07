package com.mzycab.mzyctransit.traffic;

import com.mzycab.mzyctransit.block.Display;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.FriendlyByteBuf;

public final class CustomPhaseJunction {
   public static final int MAX_PHASES = 24;
   public static final int MIN_SECONDS = 1;
   public static final int MAX_SECONDS = 600;
   private static final int TICKS_PER_SECOND = 20;
   private static final int GAP_YELLOW_TICKS = 60;
   private static final int GAP_RED_TICKS = 20;
   private static final int GAP_TICKS = 80;
   private static final int GREEN_DIGITS = 10;
   private static final int RED_DIGITS = 15;
   private static final int DIGIT_STEP = 20;
   private static final byte COLOR_GREEN = 0;
   private static final byte COLOR_YELLOW = 1;
   private static final byte COLOR_RED = 2;
   private static final byte COLOR_UNSET = 3;
   private static final byte COLOR_OFF = 4;
   public static final int LIGHT_FLASH = 0;
   public static final int LIGHT_GREEN = 1;
   public static final int LIGHT_RED = 2;
   public static final int LIGHT_OFF = 3;
   private int id;
   private String name;
   private int color;
   private int minX;
   private int minZ;
   private int maxX;
   private int maxZ;
   private final List<CustomPhaseJunction.Phase> phases = new ArrayList<>();
   private transient CustomPhaseJunction.Schedule schedule;

   public CustomPhaseJunction(int id, String name, int color, int x1, int z1, int x2, int z2) {
      this.id = id;
      this.name = name == null ? "" : name;
      this.color = color & 16777215;
      this.minX = Math.min(x1, x2);
      this.maxX = Math.max(x1, x2);
      this.minZ = Math.min(z1, z2);
      this.maxZ = Math.max(z1, z2);
   }

   private static int clampSeconds(int seconds) {
      return Math.min(600, Math.max(1, seconds));
   }

   public int id() {
      return this.id;
   }

   public void setId(int id) {
      this.id = id;
   }

   public String name() {
      return this.name;
   }

   public void setName(String name) {
      this.name = name == null ? "" : name;
   }

   public int color() {
      return this.color;
   }

   public void setColor(int color) {
      this.color = color & 16777215;
   }

   public int minX() {
      return this.minX;
   }

   public int minZ() {
      return this.minZ;
   }

   public int maxX() {
      return this.maxX;
   }

   public int maxZ() {
      return this.maxZ;
   }

   public void setRect(int x1, int z1, int x2, int z2) {
      this.minX = Math.min(x1, x2);
      this.maxX = Math.max(x1, x2);
      this.minZ = Math.min(z1, z2);
      this.maxZ = Math.max(z1, z2);
      this.invalidate();
   }

   public int width() {
      return this.maxX - this.minX + 1;
   }

   public int depth() {
      return this.maxZ - this.minZ + 1;
   }

   public List<CustomPhaseJunction.Phase> phases() {
      return this.phases;
   }

   public boolean contains(int x, int z) {
      return x >= this.minX && x <= this.maxX && z >= this.minZ && z <= this.maxZ;
   }

   public boolean hasPhases() {
      return !this.phases.isEmpty();
   }

   public static long columnKey(int x, int z) {
      return BlockPos.asLong(x, 0, z);
   }

   public static int keyX(long key) {
      return BlockPos.getX(key);
   }

   public static int keyZ(long key) {
      return BlockPos.getZ(key);
   }

   public void invalidate() {
      this.schedule = null;
   }

   public Display display(long columnKey, long gameTime) {
      CustomPhaseJunction.Schedule plan = this.schedule();
      if (plan == null) {
         return null;
      } else {
         CustomPhaseJunction.Lane lane = plan.lanes.get(columnKey);
         if (lane == null) {
            return null;
         } else {
            int t = (int)Math.floorMod(gameTime, (long)plan.period);
            CustomPhaseJunction.Run run = lane.runAt(t);
            if (run.color == 3) {
               return null;
            } else if (run.color == 4) {
               return Display.OFF;
            } else {
               int digit = (remainingOf(plan, lane, run, t) + 20 - 1) / 20;
               switch (run.color) {
                  case 0:
                     return digit <= 10 ? Display.greenWith(digit) : Display.GREEN;
                  case 1:
                     return Display.YELLOW;
                  default:
                     return digit <= 15 ? Display.redWith(digit) : Display.RED;
               }
            }
         }
      }
   }

   public int greenRemaining(long columnKey, long gameTime) {
      CustomPhaseJunction.Schedule plan = this.schedule();
      if (plan == null) {
         return -1;
      } else {
         CustomPhaseJunction.Lane lane = plan.lanes.get(columnKey);
         if (lane == null) {
            return -1;
         } else {
            int t = (int)Math.floorMod(gameTime, (long)plan.period);
            CustomPhaseJunction.Run run = lane.runAt(t);
            return run.color == 0 ? remainingOf(plan, lane, run, t) : -1;
         }
      }
   }

   private CustomPhaseJunction.Schedule schedule() {
      if (this.phases.isEmpty()) {
         return null;
      } else {
         if (this.schedule == null) {
            this.schedule = this.buildSchedule();
         }

         return this.schedule;
      }
   }

   private CustomPhaseJunction.Schedule buildSchedule() {
      int count = this.phases.size();
      int[] durations = new int[count];

      for (int i = 0; i < count; i++) {
         durations[i] = clampSeconds(this.phases.get(i).seconds()) * 20;
      }

      boolean[] gap = new boolean[count];
      Set<Long> columns = new LinkedHashSet<>();

      for (CustomPhaseJunction.Phase phase : this.phases) {
         columns.addAll(phase.green());
         columns.addAll(phase.red());
         columns.addAll(phase.off());
      }

      for (int i = 0; i < count; i++) {
         CustomPhaseJunction.Phase current = this.phases.get(i);
         CustomPhaseJunction.Phase next = this.phases.get((i + 1) % count);

         for (long key : current.green) {
            if (next.stateOf(key) != 1) {
               gap[i] = true;
               break;
            }
         }
      }

      int period = 0;

      for (int i = 0; i < count; i++) {
         period += durations[i];
         if (gap[i]) {
            period += 80;
         }
      }

      if (period <= 0) {
         return null;
      } else {
         Map<Long, CustomPhaseJunction.Lane> lanes = new HashMap<>();
         List<CustomPhaseJunction.Run> runs = new ArrayList<>(count * 2 + 2);

         for (long keyx : columns) {
            runs.clear();
            int cursor = 0;

            for (int ix = 0; ix < count; ix++) {
               boolean green = this.phases.get(ix).isGreen(keyx);
               byte base = (byte)(green ? 0 : (this.phases.get(ix).stateOf(keyx) == 2 ? 2 : (this.phases.get(ix).stateOf(keyx) == 3 ? 4 : 3)));
               cursor = appendRun(runs, cursor, base, durations[ix]);

               if (gap[ix]) {
                  boolean nextGreen = this.phases.get((ix + 1) % count).isGreen(keyx);
                  if (green && !nextGreen) {
                     cursor = appendRun(runs, cursor, (byte)1, 60);
                     cursor = appendRun(runs, cursor, (byte)2, 20);
                  } else {
                     cursor = appendRun(runs, cursor, base, 80);
                  }
               }
            }

            lanes.put(keyx, new CustomPhaseJunction.Lane(canonicalRuns(runs, period)));
         }

         return new CustomPhaseJunction.Schedule(period, lanes);
      }
   }

   private static int appendRun(List<CustomPhaseJunction.Run> runs, int cursor, byte color, int length) {
      if (length <= 0) {
         return cursor;
      } else {
         if (!runs.isEmpty()) {
            CustomPhaseJunction.Run last = runs.get(runs.size() - 1);
            if (last.color == color) {
               runs.set(runs.size() - 1, new CustomPhaseJunction.Run(last.start, last.length + length, color));
               return cursor + length;
            }
         }

         runs.add(new CustomPhaseJunction.Run(cursor, length, color));
         return cursor + length;
      }
   }

   private static CustomPhaseJunction.Run[] canonicalRuns(List<CustomPhaseJunction.Run> runs, int period) {
      if (runs.size() > 1 && runs.get(0).color == runs.get(runs.size() - 1).color) {
         CustomPhaseJunction.Run first = runs.remove(0);
         CustomPhaseJunction.Run last = runs.get(runs.size() - 1);
         runs.set(runs.size() - 1, new CustomPhaseJunction.Run(last.start, last.length + first.length, last.color));
      }

      return runs.toArray(new CustomPhaseJunction.Run[0]);
   }

   private static int remainingOf(CustomPhaseJunction.Schedule plan, CustomPhaseJunction.Lane lane, CustomPhaseJunction.Run run, int t) {
      if (lane.runs.length == 1) {
         return plan.period + 400;
      } else {
         int end = run.start + run.length;
         return end > plan.period && t < run.start ? end - plan.period - t : end - t;
      }
   }

   public CustomPhaseJunction copy() {
      CustomPhaseJunction copy = new CustomPhaseJunction(this.id, this.name, this.color, this.minX, this.minZ, this.maxX, this.maxZ);

      for (CustomPhaseJunction.Phase phase : this.phases) {
         copy.phases.add(phase.copy());
      }

      return copy;
   }

   public CompoundTag save() {
      CompoundTag tag = new CompoundTag();
      tag.putInt("id", this.id);
      tag.putString("name", this.name);
      tag.putInt("color", this.color);
      tag.putInt("minX", this.minX);
      tag.putInt("minZ", this.minZ);
      tag.putInt("maxX", this.maxX);
      tag.putInt("maxZ", this.maxZ);
      ListTag list = new ListTag();

      for (CustomPhaseJunction.Phase phase : this.phases) {
         CompoundTag entry = new CompoundTag();
         entry.putString("name", phase.name);
         entry.putInt("color", phase.color);
         entry.putInt("seconds", phase.seconds);
         entry.putLongArray("green", toLongArray(phase.green));
         entry.putLongArray("red", toLongArray(phase.red));
         entry.putLongArray("off", toLongArray(phase.off));
         list.add(entry);
      }

      tag.put("phases", list);
      return tag;
   }

   public static CustomPhaseJunction load(CompoundTag tag) {
      CustomPhaseJunction junction = new CustomPhaseJunction(
         tag.getIntOr("id", 0),
         tag.getStringOr("name", ""),
         tag.getIntOr("color", 0),
         tag.getIntOr("minX", 0),
         tag.getIntOr("minZ", 0),
         tag.getIntOr("maxX", 0),
         tag.getIntOr("maxZ", 0)
      );
      ListTag list = tag.getListOrEmpty("phases");

      for (int i = 0; i < list.size(); i++) {
         CompoundTag entry = list.getCompoundOrEmpty(i);
         CustomPhaseJunction.Phase phase = new CustomPhaseJunction.Phase(
            entry.getStringOr("name", ""), entry.getIntOr("color", 0), entry.getIntOr("seconds", 1)
         );

         for (long key : entry.getLongArray("green").orElse(new long[0])) {
            phase.green.add(key);
         }

         for (long key : entry.getLongArray("red").orElse(new long[0])) {
            phase.red.add(key);
         }

         for (long key : entry.getLongArray("off").orElse(new long[0])) {
            phase.off.add(key);
         }

         junction.phases.add(phase);
      }

      return junction;
   }

   private static long[] toLongArray(Set<Long> keys) {
      long[] values = new long[keys.size()];
      int index = 0;

      for (long key : keys) {
         values[index++] = key;
      }

      return values;
   }

   public void write(FriendlyByteBuf buf) {
      buf.writeVarInt(this.id);
      buf.writeUtf(this.name, 64);
      buf.writeInt(this.color);
      buf.writeInt(this.minX);
      buf.writeInt(this.minZ);
      buf.writeInt(this.maxX);
      buf.writeInt(this.maxZ);
      buf.writeVarInt(this.phases.size());

      for (CustomPhaseJunction.Phase phase : this.phases) {
         buf.writeUtf(phase.name, 64);
         buf.writeInt(phase.color);
         buf.writeVarInt(phase.seconds);
         buf.writeVarInt(phase.green.size());

         for (long key : phase.green) {
            buf.writeLong(key);
         }

         buf.writeVarInt(phase.red.size());

         for (long key : phase.red) {
            buf.writeLong(key);
         }

         buf.writeVarInt(phase.off.size());

         for (long key : phase.off) {
            buf.writeLong(key);
         }
      }
   }

   public static CustomPhaseJunction read(FriendlyByteBuf buf) {
      int id = buf.readVarInt();
      String name = buf.readUtf(64);
      int color = buf.readInt();
      int minX = buf.readInt();
      int minZ = buf.readInt();
      int maxX = buf.readInt();
      int maxZ = buf.readInt();
      CustomPhaseJunction junction = new CustomPhaseJunction(id, name, color, minX, minZ, maxX, maxZ);
      int count = Math.min(buf.readVarInt(), 24);

      for (int i = 0; i < count; i++) {
         CustomPhaseJunction.Phase phase = new CustomPhaseJunction.Phase(buf.readUtf(64), buf.readInt(), buf.readVarInt());
         int greenCount = Math.min(buf.readVarInt(), 4096);

         for (int k = 0; k < greenCount; k++) {
            phase.green.add(buf.readLong());
         }

         int redCount = Math.min(buf.readVarInt(), 4096);

         for (int k = 0; k < redCount; k++) {
            phase.red.add(buf.readLong());
         }

         int offCount = Math.min(buf.readVarInt(), 4096);

         for (int k = 0; k < offCount; k++) {
            phase.off.add(buf.readLong());
         }

         junction.phases.add(phase);
      }

      return junction;
   }

   public static final class Phase {
      private String name;
      private int color;
      private int seconds;
      private final Set<Long> green = new LinkedHashSet<>();
      private final Set<Long> red = new LinkedHashSet<>();
      private final Set<Long> off = new LinkedHashSet<>();

      public Phase(String name, int color, int seconds) {
         this.name = name == null ? "" : name;
         this.color = color & 16777215;
         this.seconds = CustomPhaseJunction.clampSeconds(seconds);
      }

      public String name() {
         return this.name;
      }

      public int color() {
         return this.color;
      }

      public int seconds() {
         return this.seconds;
      }

      public Set<Long> green() {
         return this.green;
      }

      public Set<Long> red() {
         return this.red;
      }

      public Set<Long> off() {
         return this.off;
      }

      public boolean isGreen(long columnKey) {
         return this.green.contains(columnKey);
      }

      public int stateOf(long columnKey) {
         if (this.green.contains(columnKey)) {
            return 1;
         } else if (this.red.contains(columnKey)) {
            return 2;
         } else {
            return this.off.contains(columnKey) ? 3 : 0;
         }
      }

      public void setState(long columnKey, int state) {
         this.green.remove(columnKey);
         this.red.remove(columnKey);
         this.off.remove(columnKey);
         if (state == 1) {
            this.green.add(columnKey);
         } else if (state == 2) {
            this.red.add(columnKey);
         } else if (state == 3) {
            this.off.add(columnKey);
         }
      }

      public void setName(String name) {
         this.name = name;
      }

      public void setColor(int color) {
         this.color = color & 16777215;
      }

      public void setSeconds(int seconds) {
         this.seconds = CustomPhaseJunction.clampSeconds(seconds);
      }

      public CustomPhaseJunction.Phase copy() {
         CustomPhaseJunction.Phase copy = new CustomPhaseJunction.Phase(this.name, this.color, this.seconds);
         copy.green.addAll(this.green);
         copy.red.addAll(this.red);
         copy.off.addAll(this.off);
         return copy;
      }
   }

   private static final class Run {
      private final int start;
      private final int length;
      private final byte color;

      private Run(int start, int length, byte color) {
         this.start = start;
         this.length = length;
         this.color = color;
      }
   }

   private static final class Lane {
      private final CustomPhaseJunction.Run[] runs;

      private Lane(CustomPhaseJunction.Run[] runs) {
         this.runs = runs;
      }

      private CustomPhaseJunction.Run runAt(int t) {
         if (this.runs[0].start > t) {
            return this.runs[this.runs.length - 1];
         } else {
            CustomPhaseJunction.Run found = this.runs[0];
            int low = 1;
            int high = this.runs.length - 1;

            while (low <= high) {
               int mid = low + high >>> 1;
               if (this.runs[mid].start <= t) {
                  found = this.runs[mid];
                  low = mid + 1;
               } else {
                  high = mid - 1;
               }
            }

            return found;
         }
      }
   }

   private static final class Schedule {
      private final int period;
      private final Map<Long, CustomPhaseJunction.Lane> lanes;

      private Schedule(int period, Map<Long, CustomPhaseJunction.Lane> lanes) {
         this.period = period;
         this.lanes = lanes;
      }
   }
}
