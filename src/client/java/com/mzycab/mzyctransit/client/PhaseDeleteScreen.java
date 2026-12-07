package com.mzycab.mzyctransit.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

public class PhaseDeleteScreen extends Screen {
   private static final int BUTTON_WIDTH = 100;
   private static final int BUTTON_HALF_PADDING = 10;
   private final Screen parent;
   private final Runnable onDelete;
   private final String name;

   public PhaseDeleteScreen(Screen parent, String name, Runnable onDelete) {
      super(Component.literal("删除"));
      this.parent = parent;
      this.name = name;
      this.onDelete = onDelete;
   }

   protected void init() {
      this.addRenderableWidget(Button.builder(Component.translatable("gui.yes"), button -> {
         if (this.onDelete != null) {
            this.onDelete.run();
         }

         this.close();
      }).bounds(this.width / 2 - 100 - 10, this.height / 2, 100, 20).build());
      this.addRenderableWidget(
         Button.builder(Component.translatable("gui.no"), button -> this.close()).bounds(this.width / 2 + 10, this.height / 2, 100, 20).build()
      );
   }

   public void extractRenderState(GuiGraphicsExtractor guiGraphics, int mouseX, int mouseY, float partialTick) {
      super.extractRenderState(guiGraphics, mouseX, mouseY, partialTick);
      guiGraphics.centeredText(this.font, "确定要删除 " + this.name + " 吗？", this.width / 2, this.height / 2 - 40 + 6, -1);
   }

   private void close() {
      Minecraft.getInstance().setScreenAndShow(this.parent);
   }

   public void onClose() {
      this.close();
   }

   public boolean isPauseScreen() {
      return false;
   }

   public void extractBackground(GuiGraphicsExtractor guiGraphics, int mouseX, int mouseY, float partialTick) {
      guiGraphics.fill(0, 0, this.width, this.height, -1072689136);
   }
}
