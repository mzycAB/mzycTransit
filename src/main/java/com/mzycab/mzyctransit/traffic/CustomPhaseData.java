package com.mzycab.mzyctransit.traffic;

import com.mojang.serialization.Codec;
import com.mzycab.mzyctransit.block.Display;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.datafix.DataFixTypes;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;

public final class CustomPhaseData extends SavedData {
   public static final String DATA_NAME = "mzyc_custom_phase";
   private static final Codec<CustomPhaseData> CODEC = CompoundTag.CODEC.xmap(CustomPhaseData::fromTag, CustomPhaseData::toTag);
   private static final SavedDataType<CustomPhaseData> TYPE = new SavedDataType(
      Identifier.fromNamespaceAndPath("mzyctransit", "mzyc_custom_phase"), CustomPhaseData::new, CODEC, DataFixTypes.LEVEL
   );
   private final List<CustomPhaseJunction> junctions = new ArrayList<>();
   private int nextId = 1;

   public static CustomPhaseData get(ServerLevel level) {
      return (CustomPhaseData)level.getDataStorage().computeIfAbsent(TYPE);
   }

   private static CustomPhaseData fromTag(CompoundTag tag) {
      CustomPhaseData data = new CustomPhaseData();
      ListTag list = tag.getListOrEmpty("junctions");
      int maxId = 0;

      for (int i = 0; i < list.size(); i++) {
         CustomPhaseJunction junction = CustomPhaseJunction.load(list.getCompoundOrEmpty(i));
         data.junctions.add(junction);
         maxId = Math.max(maxId, junction.id());
      }

      data.nextId = Math.max(tag.getIntOr("nextId", 0), maxId + 1);
      return data;
   }

   private CompoundTag toTag() {
      CompoundTag tag = new CompoundTag();
      ListTag list = new ListTag();

      for (CustomPhaseJunction junction : this.junctions) {
         list.add(junction.save());
      }

      tag.put("junctions", list);
      tag.putInt("nextId", this.nextId);
      return tag;
   }

   public List<CustomPhaseJunction> junctions() {
      return this.junctions;
   }

   public CustomPhaseJunction byId(int id) {
      for (CustomPhaseJunction junction : this.junctions) {
         if (junction.id() == id) {
            return junction;
         }
      }

      return null;
   }

   public int allocateId() {
      return this.nextId++;
   }

   public void add(CustomPhaseJunction junction) {
      this.junctions.add(junction);
      this.setDirty(true);
   }

   public boolean remove(int id) {
      if (this.junctions.removeIf(junction -> junction.id() == id)) {
         this.setDirty(true);
         return true;
      } else {
         return false;
      }
   }

   public CustomPhaseJunction controlling(int x, int z) {
      for (CustomPhaseJunction junction : this.junctions) {
         if (junction.hasPhases() && junction.contains(x, z)) {
            return junction;
         }
      }

      return null;
   }

   public Display displayAt(BlockPos pos, long gameTime) {
      CustomPhaseJunction junction = this.controlling(pos.getX(), pos.getZ());
      return junction == null ? null : junction.display(CustomPhaseJunction.columnKey(pos.getX(), pos.getZ()), gameTime);
   }

   public int greenRemainingAt(BlockPos pos, long gameTime) {
      CustomPhaseJunction junction = this.controlling(pos.getX(), pos.getZ());
      return junction == null ? -1 : junction.greenRemaining(CustomPhaseJunction.columnKey(pos.getX(), pos.getZ()), gameTime);
   }

   public void write(FriendlyByteBuf buf) {
      buf.writeVarInt(this.junctions.size());

      for (CustomPhaseJunction junction : this.junctions) {
         junction.write(buf);
      }
   }

   public static CustomPhaseData read(FriendlyByteBuf buf) {
      CustomPhaseData data = new CustomPhaseData();
      int count = Math.min(buf.readVarInt(), 128);
      int maxId = 0;

      for (int i = 0; i < count; i++) {
         CustomPhaseJunction junction = CustomPhaseJunction.read(buf);
         data.junctions.add(junction);
         maxId = Math.max(maxId, junction.id());
      }

      data.nextId = maxId + 1;
      return data;
   }
}
