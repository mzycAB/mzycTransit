package com.mzycab.mzyctransit.client;

import com.mzycab.mzyctransit.MzycTransit;
import com.mzycab.mzyctransit.block.TrafficLightC3Block;
import com.mzycab.mzyctransit.client.phase6.Phase6ClientData;
import com.mzycab.mzyctransit.client.phase6.Phase6TimeScreen;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.particle.v1.ParticleProviderRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.BlockEntityRendererRegistry;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.particle.TerrainParticle;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

public class MzycTransitClient implements ClientModInitializer {
   public void onInitializeClient() {
      MzycTransit.UNIVERSAL_SCREEN_OPENER = MzycTransitClient::openUniversalScreen;
      MzycTransit.CUSTOM_PHASE_SCREEN_OPENER = MzycTransitClient::openCustomPhaseScreen;
      MzycTransit.PHASE6_SCREEN_OPENER = MzycTransitClient::openPhase6Screen;
      CustomPhaseClientData.init();
      Phase6ClientData.init();
      ParticleProviderRegistry.getInstance()
         .register(
            MzycTransit.BLOCK_BREAK, (options, level, x, y, z, vx, vy, vz, random) -> new TerrainParticle(level, x, y, z, vx, vy, vz, options.getState())
         );
      BlockEntityRendererRegistry.register(MzycTransit.TRAFFIC_LIGHT_DISPLAY_BE, TrafficLightDisplayRenderer::new);
   }

   public static boolean openUniversalScreen(BlockPos pos) {
      try {
         Minecraft minecraft = Minecraft.getInstance();
         if (minecraft != null && minecraft.player != null && minecraft.level != null) {
            BlockState state = minecraft.level.getBlockState(pos);
            Direction facing = state.hasProperty(TrafficLightC3Block.FACING) ? (Direction)state.getValue(TrafficLightC3Block.FACING) : Direction.NORTH;
            Block origin = state.getBlock();
            Screen screen = new UniversalLightScreen(pos, facing, origin);
            minecraft.setScreenAndShow(screen);
            return minecraft.gui.screen() == screen;
         } else {
            return false;
         }
      } catch (RuntimeException var6) {
         MzycTransit.LOGGER.warn("打开全能红绿灯界面失败", var6);
         return false;
      }
   }

   public static boolean openPhase6Screen(BlockPos pos) {
      try {
         Minecraft minecraft = Minecraft.getInstance();
         if (minecraft != null && minecraft.player != null && minecraft.level != null) {
            Screen screen = new Phase6TimeScreen(pos);
            minecraft.setScreenAndShow(screen);
            return minecraft.gui.screen() == screen;
         } else {
            return false;
         }
      } catch (RuntimeException var3) {
         MzycTransit.LOGGER.warn("打开红绿灯刷子界面失败", var3);
         return false;
      }
   }

   public static boolean openCustomPhaseScreen(BlockPos pos) {
      try {
         Minecraft minecraft = Minecraft.getInstance();
         if (minecraft != null && minecraft.player != null && minecraft.level != null) {
            Screen screen = new CustomPhaseDashboardScreen(pos);
            minecraft.setScreenAndShow(screen);
            return minecraft.gui.screen() == screen;
         } else {
            return false;
         }
      } catch (LinkageError | RuntimeException var3) {
         MzycTransit.LOGGER.warn("打开自定义相位界面失败", var3);
         return false;
      }
   }
}
