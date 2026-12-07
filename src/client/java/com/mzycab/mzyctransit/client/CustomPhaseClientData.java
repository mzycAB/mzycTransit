package com.mzycab.mzyctransit.client;

import com.mzycab.mzyctransit.block.Display;
import com.mzycab.mzyctransit.net.RawPayload;
import com.mzycab.mzyctransit.traffic.CustomPhaseData;
import com.mzycab.mzyctransit.traffic.CustomPhaseJunction;
import com.mzycab.mzyctransit.traffic.CustomPhaseNetworking;
import java.util.List;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.networking.v1.FriendlyByteBufs;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.Level;

public final class CustomPhaseClientData {
   private static Identifier dimension = null;
   private static CustomPhaseData data = new CustomPhaseData();
   private static int revision;

   private CustomPhaseClientData() {
   }

   public static void init() {
      ClientPlayNetworking.registerGlobalReceiver(CustomPhaseNetworking.SYNC_CHANNEL, (payload, context) -> {
         FriendlyByteBuf buf = payload.buf();
         String dim = buf.readUtf(128);
         Identifier dimId = Identifier.tryParse(dim);
         CustomPhaseData incoming = CustomPhaseData.read(buf);
         context.client().execute(() -> {
            dimension = dimId;
            data = incoming;
            revision++;
         });
      });
   }

   public static int revision() {
      return revision;
   }

   public static List<CustomPhaseJunction> junctions() {
      return data.junctions();
   }

   public static CustomPhaseData data() {
      return data;
   }

   public static CustomPhaseData dataOf(Level level) {
      return level != null && level.dimension().identifier().equals(dimension) ? data : null;
   }

   public static Display displayAt(Level level, BlockPos pos, long gameTime) {
      CustomPhaseData current = dataOf(level);
      return current == null ? null : current.displayAt(pos, gameTime);
   }

   public static int greenRemainingAt(Level level, BlockPos pos, long gameTime) {
      CustomPhaseData current = dataOf(level);
      return current == null ? -1 : current.greenRemainingAt(pos, gameTime);
   }

   public static void sendCreate(CustomPhaseJunction junction) {
      send(0, junction, -1);
   }

   public static void sendUpdate(CustomPhaseJunction junction) {
      send(1, junction, -1);
   }

   public static void sendDelete(int id) {
      send(2, null, id);
   }

   private static void send(int op, CustomPhaseJunction junction, int id) {
      FriendlyByteBuf buf = FriendlyByteBufs.create();
      buf.writeVarInt(op);
      if (op == 2) {
         buf.writeVarInt(id);
      } else {
         junction.write(buf);
      }

      ClientPlayNetworking.send(RawPayload.of(CustomPhaseNetworking.ACTION_CHANNEL, buf));
   }
}
