package com.mzycab.mzyctransit.client.phase6;

import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.PoseStack.Pose;
import com.mzycab.mzyctransit.MzycTransit;
import com.mzycab.mzyctransit.block.Display;
import com.mzycab.mzyctransit.block.GreenFlash;
import com.mzycab.mzyctransit.block.ManualButton;
import com.mzycab.mzyctransit.block.Phase6Light;
import com.mzycab.mzyctransit.block.TrafficLightC3Block;
import com.mzycab.mzyctransit.item.SignalConnectorItem;
import com.mzycab.mzyctransit.net.RawPayload;
import com.mzycab.mzyctransit.phase6.Phase6Lookup;
import com.mzycab.mzyctransit.phase6.Phase6Sequence;
import com.mzycab.mzyctransit.phase6.Phase6Server;
import com.mzycab.mzyctransit.phase6.Phase6View;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents.EndTick;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents.Disconnect;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents.Join;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

public final class Phase6ClientData {
   private static final List<Phase6ClientData.Group> GROUPS = new ArrayList<>();
   private static final int RENDER_RANGE_SQR = 9216;
   private static int retries;
   private static final float[] COLOR_GREEN = new float[]{0.25F, 1.0F, 0.4F};
   private static final float[] COLOR_YELLOW = new float[]{1.0F, 0.85F, 0.15F};
   private static final float[] COLOR_RED = new float[]{1.0F, 0.22F, 0.22F};
   private static final float[] COLOR_OFF = new float[]{0.62F, 0.62F, 0.62F};
   private static final float LINE_WIDTH = 1.0F;

   private Phase6ClientData() {
   }

   public static void init() {
      ClientPlayNetworking.registerGlobalReceiver(Phase6Server.SYNC_CHANNEL, (payload, context) -> {
         FriendlyByteBuf buf = payload.buf();
         int count = buf.readVarInt();
         List<Phase6ClientData.Group> parsed = new ArrayList<>(count);

         for (int i = 0; i < count; i++) {
            BlockPos button = buf.readBlockPos();
            String dimension = buf.readUtf();
            int ped = buf.readVarInt();
            long trigger = buf.readLong();
            int vehicles = buf.readVarInt();
            List<BlockPos> vehiclePositions = new ArrayList<>(vehicles);

            for (int v = 0; v < vehicles; v++) {
               vehiclePositions.add(buf.readBlockPos());
            }

            int pedestrians = buf.readVarInt();
            List<BlockPos> pedestrianPositions = new ArrayList<>(pedestrians);

            for (int p = 0; p < pedestrians; p++) {
               pedestrianPositions.add(buf.readBlockPos());
            }

            parsed.add(new Phase6ClientData.Group(button, dimension, ped, trigger, vehiclePositions, pedestrianPositions));
         }

         context.client().execute(() -> {
            GROUPS.clear();
            GROUPS.addAll(parsed);
         });
      });
      ClientPlayConnectionEvents.DISCONNECT.register((Disconnect)(handler, client) -> {
         GROUPS.clear();
         retries = 0;
      });
      ClientPlayConnectionEvents.JOIN.register((Join)(handler, sender, client) -> {
         retries = 2;
         request();
      });
      ClientTickEvents.END_CLIENT_TICK.register((EndTick)client -> {
         if (retries > 0 && client.level != null && client.level.getGameTime() % 40L == 0L) {
            retries--;
            request();
         }
      });
      Phase6Lookup.setClientSource((level, pos) -> viewAt(level, pos));
      LevelRenderEvents.AFTER_TRANSLUCENT_TERRAIN.register(Phase6ClientData::render);
   }

   public static Phase6View viewAt(Level level, BlockPos pos) {
      if (level != null && pos != null) {
         String dimension = level.dimension().identifier().toString();
         Phase6ClientData.Group best = null;

         for (Phase6ClientData.Group group : GROUPS) {
            if (group.dimension().equals(dimension) && group.contains(pos) && (best == null || group.triggerTime() > best.triggerTime())) {
               best = group;
            }
         }

         return best == null ? null : new Phase6View(best.pedGreenTicks(), best.triggerTime());
      } else {
         return null;
      }
   }

   private static void request() {
      if (Minecraft.getInstance().getConnection() != null) {
         ClientPlayNetworking.send(RawPayload.empty(Phase6Server.REQUEST_CHANNEL));
      }
   }

   private static boolean showsLinkItems(net.minecraft.world.item.ItemStack stack) {
      return !stack.isEmpty() && (stack.is(MzycTransit.TRAFFIC_LIGHT_BRUSH) || stack.getItem() instanceof SignalConnectorItem);
   }

   private static void render(LevelRenderContext context) {
      Minecraft minecraft = Minecraft.getInstance();
      com.mojang.blaze3d.vertex.PoseStack levelPose = context.poseStack();
      if (levelPose == null) {
         return;
      }

      if (minecraft.player != null && minecraft.level != null && !GROUPS.isEmpty()) {
         if (showsLinkItems(minecraft.player.getMainHandItem()) || showsLinkItems(minecraft.player.getOffhandItem())) {
            Level level = minecraft.level;
            String dimension = level.dimension().identifier().toString();
            Vec3 camera = context.levelState().cameraRenderState.pos;
            float partialTick = context.levelState().worldPartialTicks;
            long gameTime = level.getGameTime();
            BlockPos playerPos = minecraft.player.blockPosition();
            context.submitNodeCollector()
               .submitCustomGeometry(
                  levelPose,
                  RenderTypes.lines(),
                  (pose, buffer) -> {
                     for (Phase6ClientData.Group group : GROUPS) {
                        if (group.dimension().equals(dimension)
                           && !(group.button().distSqr(playerPos) > 9216.0)
                           && level.isLoaded(group.button())
                           && level.getBlockState(group.button()).getBlock() instanceof ManualButton) {
                           for (BlockPos light : group.vehicles()) {
                              drawLink(buffer, pose, camera, level, group, light, gameTime, partialTick);
                           }

                           for (BlockPos light : group.pedestrians()) {
                              drawLink(buffer, pose, camera, level, group, light, gameTime, partialTick);
                           }
                        }
                     }
                  }
               );
         }
      }
   }

   private static void drawLink(
      VertexConsumer buffer, Pose pose, Vec3 camera, Level level, Phase6ClientData.Group group, BlockPos light, long gameTime, float partialTick
   ) {
      if (level.isLoaded(light)) {
         BlockState state = level.getBlockState(light);
         if (state.getBlock() instanceof Phase6Light) {
            line(buffer, pose, camera, group.button(), light, lightColor(level, state, light, gameTime, partialTick));
         }
      }
   }

   private static float[] lightColor(Level level, BlockState state, BlockPos lightPos, long gameTime, float partialTick) {
      if (state.getBlock() instanceof Phase6Light light) {
         if (state.hasProperty(TrafficLightC3Block.DISPLAY) && state.getValue(TrafficLightC3Block.DISPLAY) == Display.OFF) {
            return COLOR_OFF;
         } else {
            Phase6View view = viewAt(level, lightPos);
            if (view == null) {
               return COLOR_OFF;
            } else {
               int pedGreenTicks = view.pedGreenTicks();
               long triggerTime = view.triggerTime();
               Display display;
               int remaining;
               if (light.pedestrian()) {
                  display = Phase6Sequence.pedestrianDisplay(pedGreenTicks, triggerTime, gameTime);
                  remaining = Phase6Sequence.pedestrianGreenRemaining(pedGreenTicks, triggerTime, gameTime);
               } else {
                  display = Phase6Sequence.vehicleDisplay(pedGreenTicks, triggerTime, gameTime);
                  remaining = Phase6Sequence.vehicleGreenRemaining(pedGreenTicks, triggerTime, gameTime);
               }

               if (display.isGreenFamily()) {
                  return GreenFlash.isDark((double)((float)remaining - partialTick)) ? COLOR_OFF : COLOR_GREEN;
               } else if (display.isYellow()) {
                  return COLOR_YELLOW;
               } else {
                  return display.isRedFamily() ? COLOR_RED : COLOR_OFF;
               }
            }
         }
      } else {
         return COLOR_OFF;
      }
   }

   private static void line(VertexConsumer buffer, Pose pose, Vec3 camera, BlockPos button, BlockPos light, float[] rgb) {
      float x1 = (float)button.getX() + 0.5F;
      float y1 = (float)button.getY() + 0.5F;
      float z1 = (float)button.getZ() + 0.5F;
      float x2 = (float)light.getX() + 0.5F;
      float y2 = (float)light.getY() + 0.5F;
      float z2 = (float)light.getZ() + 0.5F;
      float dx = x2 - x1;
      float dy = y2 - y1;
      float dz = z2 - z1;
      float length = (float)Math.sqrt((double)(dx * dx + dy * dy + dz * dz));
      if (!(length < 1.0E-4F)) {
         float nx = dx / length;
         float ny = dy / length;
         float nz = dz / length;
         buffer.addVertex(pose.pose(), x1 - (float)camera.x, y1 - (float)camera.y, z1 - (float)camera.z)
            .setColor(rgb[0], rgb[1], rgb[2], 0.8F)
            .setNormal(pose, nx, ny, nz)
            .setLineWidth(LINE_WIDTH);
         buffer.addVertex(pose.pose(), x2 - (float)camera.x, y2 - (float)camera.y, z2 - (float)camera.z)
            .setColor(rgb[0], rgb[1], rgb[2], 0.8F)
            .setNormal(pose, nx, ny, nz)
            .setLineWidth(LINE_WIDTH);
      }
   }

   public static Phase6ClientData.Group groupAt(Level level, BlockPos pos) {
      if (level != null && pos != null) {
         String dimension = level.dimension().identifier().toString();

         for (Phase6ClientData.Group group : GROUPS) {
            if (group.dimension().equals(dimension) && group.contains(pos)) {
               return group;
            }
         }

         return null;
      } else {
         return null;
      }
   }

   public static Phase6ClientData.Group groupAt(BlockPos pos) {
      return groupAt(Minecraft.getInstance().level, pos);
   }

   public static record Group(BlockPos button, String dimension, int pedGreenTicks, long triggerTime, List<BlockPos> vehicles, List<BlockPos> pedestrians) {
      public boolean contains(BlockPos pos) {
         return this.button.equals(pos) || this.vehicles.contains(pos) || this.pedestrians.contains(pos);
      }
   }
}
