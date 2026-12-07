package com.mzycab.mzyctransit.traffic;

import com.mzycab.mzyctransit.net.RawPayload;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents.EndTick;
import net.fabricmc.fabric.api.networking.v1.FriendlyByteBufs;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents.Disconnect;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents.Join;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload.Type;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

public final class CustomPhaseNetworking {
   public static final Type<RawPayload> ACTION_CHANNEL = RawPayload.type("custom_phase_action");
   public static final Type<RawPayload> SYNC_CHANNEL = RawPayload.type("custom_phase_sync");
   public static final int OP_CREATE = 0;
   public static final int OP_UPDATE = 1;
   public static final int OP_DELETE = 2;
   private static final int MAX_JUNCTIONS = 128;
   private static final double MAX_EDIT_DISTANCE = 256.0;
   private static final Map<UUID, Identifier> LAST_DIMENSION = new HashMap<>();

   private CustomPhaseNetworking() {
   }

   public static void init() {
      RawPayload.registerC2S(ACTION_CHANNEL);
      RawPayload.registerS2C(SYNC_CHANNEL);
      ServerPlayNetworking.registerGlobalReceiver(ACTION_CHANNEL, (payload, context) -> {
         FriendlyByteBuf buf = payload.buf();
         int op = buf.readVarInt();
         int id = op == 2 ? buf.readVarInt() : -1;
         CustomPhaseJunction incoming = op == 2 ? null : CustomPhaseJunction.read(buf);
         ServerPlayer player = context.player();
         context.server().execute(() -> apply(player, op, id, incoming));
      });
      ServerPlayConnectionEvents.JOIN.register((Join)(handler, sender, server) -> {
         ServerPlayer player = handler.player;
         ServerLevel patt0$temp = player.level();
         if (patt0$temp instanceof ServerLevel) {
            LAST_DIMENSION.put(player.getUUID(), patt0$temp.dimension().identifier());
            send(player, patt0$temp, CustomPhaseData.get(patt0$temp));
         }
      });
      ServerTickEvents.END_SERVER_TICK.register((EndTick)server -> {
         for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            ServerLevel patt0$temp = player.level();
            if (patt0$temp instanceof ServerLevel) {
               Identifier dimension = patt0$temp.dimension().identifier();
               if (!dimension.equals(LAST_DIMENSION.get(player.getUUID()))) {
                  LAST_DIMENSION.put(player.getUUID(), dimension);
                  send(player, patt0$temp, CustomPhaseData.get(patt0$temp));
               }
            }
         }
      });
      ServerPlayConnectionEvents.DISCONNECT.register((Disconnect)(handler, server) -> LAST_DIMENSION.remove(handler.player.getUUID()));
   }

   private static void apply(ServerPlayer player, int op, int id, CustomPhaseJunction incoming) {
      ServerLevel data = player.level();
      if (data instanceof ServerLevel) {
         CustomPhaseData var9 = CustomPhaseData.get(data);
         boolean changed = false;
         if (op == 2) {
            changed = var9.remove(id);
         } else if (op == 0) {
            if (incoming != null && var9.junctions().size() < 128 && sanitize(player, incoming)) {
               incoming.setId(var9.allocateId());
               var9.add(incoming);
               changed = true;
            }
         } else if (op == 1) {
            CustomPhaseJunction existing = incoming == null ? null : var9.byId(incoming.id());
            if (existing != null && sanitize(player, incoming)) {
               incoming.setId(existing.id());
               int index = var9.junctions().indexOf(existing);
               if (index >= 0) {
                  var9.junctions().set(index, incoming);
                  var9.setDirty(true);
                  changed = true;
               }
            }
         }

         if (changed) {
            var9.setDirty(true);
            broadcast(player.level().getServer());
         }
      }
   }

   private static boolean sanitize(ServerPlayer player, CustomPhaseJunction junction) {
      double dx = Math.max(0.0, Math.max((double)junction.minX() - player.getX(), player.getX() - (double)(junction.maxX() + 1)));
      double dz = Math.max(0.0, Math.max((double)junction.minZ() - player.getZ(), player.getZ() - (double)(junction.maxZ() + 1)));
      if (dx * dx + dz * dz > 65536.0) {
         return false;
      } else {
         String name = junction.name() == null ? "" : junction.name().trim();
         if (name.isEmpty()) {
            name = "路口";
         }

         junction.setName(name.length() > 32 ? name.substring(0, 32) : name);
         if (junction.phases().size() > 24) {
            return false;
         } else {
            for (int i = 0; i < junction.phases().size(); i++) {
               CustomPhaseJunction.Phase phase = junction.phases().get(i);
               String phaseName = phase.name() == null ? "" : phase.name().trim();
               if (phaseName.isEmpty()) {
                  phaseName = "相位" + (i + 1);
               }

               phase.setName(phaseName.length() > 32 ? phaseName.substring(0, 32) : phaseName);
               Set<Long> green = phase.green();
               green.removeIf(key -> !junction.contains(CustomPhaseJunction.keyX(key), CustomPhaseJunction.keyZ(key)));
            }

            return true;
         }
      }
   }

   public static void broadcast(MinecraftServer server) {
      for (ServerPlayer player : server.getPlayerList().getPlayers()) {
         ServerLevel var4 = player.level();
         if (var4 instanceof ServerLevel) {
            send(player, var4, CustomPhaseData.get(var4));
         }
      }
   }

   private static void send(ServerPlayer player, ServerLevel level, CustomPhaseData data) {
      FriendlyByteBuf buf = FriendlyByteBufs.create();
      buf.writeUtf(level.dimension().identifier().toString(), 128);
      data.write(buf);
      ServerPlayNetworking.send(player, RawPayload.of(SYNC_CHANNEL, buf));
   }
}
