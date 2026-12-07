package com.mzycab.mzyctransit.phase6;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mzycab.mzyctransit.MzycTransit;
import com.mzycab.mzyctransit.block.ManualButton;
import com.mzycab.mzyctransit.block.Phase6Light;
import com.mzycab.mzyctransit.net.RawPayload;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents.ServerStarted;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents.ServerStopped;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.networking.v1.FriendlyByteBufs;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents.Disconnect;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents.Join;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload.Type;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.LevelResource;

public final class Phase6Server {
   public static final Type<RawPayload> SYNC_CHANNEL = RawPayload.type("phase6_sync");
   public static final Type<RawPayload> SET_TIME_CHANNEL = RawPayload.type("phase6_set_time");
   public static final Type<RawPayload> REQUEST_CHANNEL = RawPayload.type("phase6_request");
   private static final List<Phase6Server.Group> GROUPS = new ArrayList<>();
   private static final Map<UUID, BlockPos> PENDING_LIGHT = new HashMap<>();
   private static final Map<UUID, BlockPos> PENDING_BUTTON = new HashMap<>();
   private static final Map<String, ServerLevel> LEVELS = new HashMap<>();
   private static int levelsSignature;
   private static MinecraftServer server;

   private Phase6Server() {
   }

   public static void init() {
      ServerLifecycleEvents.SERVER_STARTED.register((ServerStarted)started -> {
         server = started;
         load(started);
         Phase6Lookup.setServerSource((level, pos) -> viewAt(level, pos));
         syncAll();
      });
      ServerLifecycleEvents.SERVER_STOPPED.register((ServerStopped)stopped -> {
         server = null;
         GROUPS.clear();
         PENDING_LIGHT.clear();
         PENDING_BUTTON.clear();
         LEVELS.clear();
         Phase6Lookup.setServerSource(null);
      });
      ServerPlayConnectionEvents.JOIN.register((Join)(handler, sender, joined) -> sendTo(handler.player));
      ServerPlayConnectionEvents.DISCONNECT.register((Disconnect)(handler, left) -> {
         PENDING_LIGHT.remove(handler.player.getUUID());
         PENDING_BUTTON.remove(handler.player.getUUID());
      });
      RawPayload.registerC2S(REQUEST_CHANNEL);
      RawPayload.registerC2S(SET_TIME_CHANNEL);
      RawPayload.registerS2C(SYNC_CHANNEL);
      ServerPlayNetworking.registerGlobalReceiver(REQUEST_CHANNEL, (payload, context) -> context.server().execute(() -> sendTo(context.player())));
      ServerPlayNetworking.registerGlobalReceiver(
         SET_TIME_CHANNEL,
         (payload, context) -> {
            FriendlyByteBuf buf = payload.buf();
            BlockPos pos = buf.readBlockPos();
            int seconds = buf.readVarInt();
            ServerPlayer player = context.player();
            context.server()
               .execute(
                  () -> setPedGreen(
                        player.level(),
                        pos,
                        seconds * 20,
                        player.distanceToSqr((double)pos.getX() + 0.5, (double)pos.getY() + 0.5, (double)pos.getZ() + 0.5) <= 4096.0
                     )
               );
         }
      );
      ServerTickEvents.END_SERVER_TICK.register(Phase6Server::pollButtons);
      UseBlockCallback.EVENT.register((UseBlockCallback)(player, level, hand, hitResult) -> {
         BlockState state = level.getBlockState(hitResult.getBlockPos());
         if (!(state.getBlock() instanceof ManualButton)) {
            return InteractionResult.PASS;
         } else {
            ItemStack stack = player.getItemInHand(hand);
            boolean brush = stack.is(MzycTransit.TRAFFIC_LIGHT_BRUSH);
            if (!brush) {
               return InteractionResult.PASS;
            } else if (level.isClientSide()) {
               if (brush) {
                  if (MzycTransit.PHASE6_SCREEN_OPENER != null) {
                     MzycTransit.PHASE6_SCREEN_OPENER.apply(hitResult.getBlockPos());
                  }

                  return InteractionResult.SUCCESS;
               } else {
                  return InteractionResult.PASS;
               }
            } else {
               return InteractionResult.SUCCESS;
            }
         }
      });
   }

   public static void clickLight(ServerPlayer player, BlockPos pos) {
      BlockPos button = PENDING_BUTTON.remove(player.getUUID());
      if (button != null && bind(player.level(), pos, button)) {
         PENDING_LIGHT.remove(player.getUUID());
      } else {
         PENDING_LIGHT.put(player.getUUID(), pos);
      }
   }

   public static void clickButton(ServerPlayer player, BlockPos pos) {
      BlockPos light = PENDING_LIGHT.remove(player.getUUID());
      if (light != null && bind(player.level(), light, pos)) {
         PENDING_BUTTON.remove(player.getUUID());
      } else {
         if (player.level().getBlockState(pos).getBlock() instanceof ManualButton) {
            PENDING_BUTTON.put(player.getUUID(), pos);
         }
      }
   }

   public static void removeClickLight(ServerPlayer player, BlockPos pos) {
      BlockPos button = PENDING_BUTTON.remove(player.getUUID());
      if (button != null && unbind(player.level(), pos, button)) {
         PENDING_LIGHT.remove(player.getUUID());
      } else {
         PENDING_LIGHT.put(player.getUUID(), pos);
      }
   }

   public static void removeClickButton(ServerPlayer player, BlockPos pos) {
      BlockPos light = PENDING_LIGHT.remove(player.getUUID());
      if (light != null && unbind(player.level(), light, pos)) {
         PENDING_BUTTON.remove(player.getUUID());
      } else {
         if (player.level().getBlockState(pos).getBlock() instanceof ManualButton) {
            PENDING_BUTTON.put(player.getUUID(), pos);
         }
      }
   }

   private static void pollButtons(MinecraftServer srv) {
      if (!GROUPS.isEmpty()) {
         Map<String, ServerLevel> levels = levelsByDimension(srv);
         boolean dirty = false;
         Iterator<Phase6Server.Group> iterator = GROUPS.iterator();

         while (iterator.hasNext()) {
            Phase6Server.Group group = iterator.next();
            ServerLevel level = levels.get(group.dimension);
            if (level != null && level.isLoaded(group.button)) {
               BlockState state = level.getBlockState(group.button);
               Block powered = state.getBlock();
               if (powered instanceof ManualButton) {
                  ManualButton button = (ManualButton)powered;
                  boolean poweredx = button.isPressed(state);
                  if (poweredx && !group.powered && canTrigger(group, level)) {
                     group.triggerTime = level.getGameTime();
                     dirty = true;
                  }

                  group.powered = poweredx;
               } else {
                  iterator.remove();
                  dirty = true;
               }
            } else {
               group.powered = false;
            }
         }

         if (dirty) {
            changed();
         }
      }
   }

   private static Map<String, ServerLevel> levelsByDimension(MinecraftServer srv) {
      int count = 0;
      int signature = 0;

      for (ServerLevel level : srv.getAllLevels()) {
         count++;
         signature += System.identityHashCode(level);
      }

      if (count == LEVELS.size() && signature == levelsSignature) {
         return LEVELS;
      } else {
         LEVELS.clear();

         for (ServerLevel level : srv.getAllLevels()) {
            LEVELS.put(level.dimension().identifier().toString(), level);
         }

         levelsSignature = signature;
         return LEVELS;
      }
   }

   private static boolean canTrigger(Phase6Server.Group group, ServerLevel level) {
      long now = level.getGameTime();
      boolean checked = false;

      for (BlockPos pos : group.vehicles) {
         if (level.isLoaded(pos)) {
            checked = true;
            if (!isIdleAt(level, pos, now)) {
               return false;
            }
         }
      }

      for (BlockPos posx : group.pedestrians) {
         if (level.isLoaded(posx)) {
            checked = true;
            if (!isIdleAt(level, posx, now)) {
               return false;
            }
         }
      }

      return checked || Phase6Sequence.isIdle(group.pedGreenTicks, group.triggerTime, now);
   }

   private static boolean isIdleAt(ServerLevel level, BlockPos pos, long now) {
      Phase6View view = viewAt(level, pos);
      return view == null || Phase6Sequence.isIdle(view.pedGreenTicks(), view.triggerTime(), now);
   }

   public static void setPedGreen(Level level, BlockPos pos, int ticks, boolean allowed) {
      if (allowed && level != null && pos != null) {
         String dimension = level.dimension().identifier().toString();
         int value = Phase6Sequence.clampPedGreen(ticks);
         boolean dirty = false;

         for (Phase6Server.Group group : GROUPS) {
            if (group.dimension.equals(dimension) && group.contains(pos) && group.pedGreenTicks != value) {
               group.pedGreenTicks = value;
               dirty = true;
            }
         }

         if (dirty) {
            changed();
         }
      }
   }

   private static Phase6View viewAt(Level level, BlockPos pos) {
      if (level != null && pos != null) {
         String dimension = level.dimension().identifier().toString();
         Phase6Server.Group best = null;

         for (Phase6Server.Group group : GROUPS) {
            if (group.dimension.equals(dimension) && group.contains(pos) && (best == null || group.triggerTime > best.triggerTime)) {
               best = group;
            }
         }

         return best == null ? null : new Phase6View(best.pedGreenTicks, best.triggerTime);
      } else {
         return null;
      }
   }

   private static boolean bind(Level level, BlockPos lightPos, BlockPos buttonPos) {
      BlockState lightState = level.getBlockState(lightPos);
      if (!(lightState.getBlock() instanceof Phase6Light marker)) {
         return false;
      } else if (!(level.getBlockState(buttonPos).getBlock() instanceof ManualButton)) {
         return false;
      } else {
         String dimension = level.dimension().identifier().toString();
         Phase6Server.Group group = null;

         for (Phase6Server.Group candidate : GROUPS) {
            if (candidate.dimension.equals(dimension) && candidate.button.equals(buttonPos)) {
               group = candidate;
               break;
            }
         }

         if (group == null) {
            group = new Phase6Server.Group(buttonPos, dimension);
            GROUPS.add(group);
         }

         List<BlockPos> bucket = marker.pedestrian() ? group.pedestrians : group.vehicles;
         if (bucket.contains(lightPos)) {
            return true;
         } else {
            if (group.vehicles.isEmpty() && group.pedestrians.isEmpty()) {
               for (Phase6Server.Group candidatex : GROUPS) {
                  if (candidatex != group && candidatex.dimension.equals(dimension) && candidatex.contains(lightPos)) {
                     group.pedGreenTicks = candidatex.pedGreenTicks;
                     break;
                  }
               }
            }

            bucket.add(lightPos);
            changed();
            return true;
         }
      }
   }

   private static void changed() {
      save();
      syncAll();
   }

   public static boolean unbind(Level level, BlockPos lightPos, BlockPos buttonPos) {
      if (level != null && lightPos != null && buttonPos != null) {
         String dimension = level.dimension().identifier().toString();

         for (int i = 0; i < GROUPS.size(); i++) {
            Phase6Server.Group group = GROUPS.get(i);
            if (group.dimension.equals(dimension) && group.button.equals(buttonPos)) {
               boolean removed = group.vehicles.remove(lightPos);
               removed |= group.pedestrians.remove(lightPos);
               if (!removed) {
                  return false;
               }

               if (group.vehicles.isEmpty() && group.pedestrians.isEmpty()) {
                  GROUPS.remove(i);
               }

               changed();
               return true;
            }
         }

         return false;
      } else {
         return false;
      }
   }

   private static void syncAll() {
      if (server != null) {
         for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            sendTo(player);
         }
      }
   }

   public static void sendTo(ServerPlayer player) {
      FriendlyByteBuf buf = FriendlyByteBufs.create();
      buf.writeVarInt(GROUPS.size());

      for (Phase6Server.Group group : GROUPS) {
         buf.writeBlockPos(group.button);
         buf.writeUtf(group.dimension);
         buf.writeVarInt(group.pedGreenTicks);
         buf.writeLong(group.triggerTime);
         buf.writeVarInt(group.vehicles.size());

         for (BlockPos pos : group.vehicles) {
            buf.writeBlockPos(pos);
         }

         buf.writeVarInt(group.pedestrians.size());

         for (BlockPos pos : group.pedestrians) {
            buf.writeBlockPos(pos);
         }
      }

      ServerPlayNetworking.send(player, RawPayload.of(SYNC_CHANNEL, buf));
   }

   private static Path file(MinecraftServer srv) {
      return srv.getWorldPath(LevelResource.ROOT).resolve("mzycTransit-phase6.json");
   }

   private static void load(MinecraftServer srv) {
      GROUPS.clear();
      Path path = file(srv);
      if (Files.exists(path)) {
         try {
            JsonObject root = JsonParser.parseString(Files.readString(path, StandardCharsets.UTF_8)).getAsJsonObject();
            int format = root.has("format") ? root.get("format").getAsInt() : 1;
            if (format < 2) {
               MzycTransit.LOGGER.info("[相位6] 旧版分组表（原版按钮时代）已整表丢弃，等玩家用新的手动按钮重新配对");
               save();
               return;
            }

            JsonArray array = root.getAsJsonArray("groups");
            if (array == null) {
               return;
            }

            for (JsonElement element : array) {
               JsonObject entry = element.getAsJsonObject();
               BlockPos button = readPos(entry.getAsJsonArray("button"));
               if (button != null) {
                  String dimension = entry.has("dim") ? entry.get("dim").getAsString() : "minecraft:overworld";
                  Phase6Server.Group group = new Phase6Server.Group(button, dimension);
                  group.pedGreenTicks = Phase6Sequence.clampPedGreen(entry.has("ped") ? entry.get("ped").getAsInt() : 400);
                  group.triggerTime = entry.has("trigger") ? entry.get("trigger").getAsLong() : -1L;
                  readPosList(entry.getAsJsonArray("vehicles"), group.vehicles);
                  readPosList(entry.getAsJsonArray("pedestrians"), group.pedestrians);
                  GROUPS.add(group);
               }
            }
         } catch (RuntimeException | IOException var11) {
            MzycTransit.LOGGER.warn("读取相位 6 按钮分组失败，本次以空表启动", var11);
         }
      }
   }

   private static void save() {
      if (server != null) {
         JsonObject root = new JsonObject();
         root.addProperty("format", 2);
         JsonArray array = new JsonArray();

         for (Phase6Server.Group group : GROUPS) {
            JsonObject entry = new JsonObject();
            entry.add("button", writePos(group.button));
            entry.addProperty("dim", group.dimension);
            entry.addProperty("ped", group.pedGreenTicks);
            entry.addProperty("trigger", group.triggerTime);
            entry.add("vehicles", writePosList(group.vehicles));
            entry.add("pedestrians", writePosList(group.pedestrians));
            array.add(entry);
         }

         root.add("groups", array);

         try {
            Path path = file(server);
            Files.createDirectories(path.getParent());
            Files.writeString(path, root.toString(), StandardCharsets.UTF_8);
         } catch (IOException var5) {
            MzycTransit.LOGGER.warn("保存相位 6 按钮分组失败", var5);
         }
      }
   }

   private static BlockPos readPos(JsonArray array) {
      return array != null && array.size() >= 3 ? new BlockPos(array.get(0).getAsInt(), array.get(1).getAsInt(), array.get(2).getAsInt()) : null;
   }

   private static void readPosList(JsonArray array, List<BlockPos> target) {
      if (array != null) {
         for (JsonElement element : array) {
            if (element != null && element.isJsonArray()) {
               BlockPos pos = readPos(element.getAsJsonArray());
               if (pos != null) {
                  target.add(pos);
               }
            }
         }
      }
   }

   private static JsonArray writePos(BlockPos pos) {
      JsonArray array = new JsonArray();
      array.add(pos.getX());
      array.add(pos.getY());
      array.add(pos.getZ());
      return array;
   }

   private static JsonArray writePosList(List<BlockPos> positions) {
      JsonArray array = new JsonArray();

      for (BlockPos pos : positions) {
         array.add(writePos(pos));
      }

      return array;
   }

   public static final class Group {
      private final BlockPos button;
      private final String dimension;
      private final List<BlockPos> vehicles = new ArrayList<>();
      private final List<BlockPos> pedestrians = new ArrayList<>();
      private int pedGreenTicks = 400;
      private long triggerTime = -1L;
      private boolean powered;

      private Group(BlockPos button, String dimension) {
         this.button = button;
         this.dimension = dimension;
      }

      private boolean contains(BlockPos pos) {
         return this.button.equals(pos) || this.vehicles.contains(pos) || this.pedestrians.contains(pos);
      }
   }
}
