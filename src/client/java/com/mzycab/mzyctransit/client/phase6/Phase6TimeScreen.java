package com.mzycab.mzyctransit.client.phase6;

import com.mzycab.mzyctransit.net.RawPayload;
import com.mzycab.mzyctransit.phase6.Phase6Server;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.networking.v1.FriendlyByteBufs;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;

public class Phase6TimeScreen extends Screen {
   private final BlockPos pos;
   private EditBox field;
   private int seconds;

   public Phase6TimeScreen(BlockPos pos) {
      super(Component.literal("人行红绿灯绿灯时间"));
      this.pos = pos;
      Phase6ClientData.Group group = Phase6ClientData.groupAt(pos);
      int ticks = group == null ? 400 : group.pedGreenTicks();
      this.seconds = ticks / 20;
   }

   protected void init() {
      int centerX = this.width / 2;
      int centerY = this.height / 2;
      this.field = new EditBox(this.font, centerX - 70, centerY - 10, 140, 20, Component.literal("秒"));
      this.field.setMaxLength(6);
      this.field.setResponder(text -> {
         String digits = text.replaceAll("[^0-9]", "");
         if (!digits.equals(text)) {
            this.field.setValue(digits);
         }
      });
      this.field.setValue(String.valueOf(this.seconds));
      this.addRenderableWidget(this.field);
      this.setInitialFocus(this.field);
      this.addRenderableWidget(Button.builder(Component.literal("确定"), button -> this.apply()).bounds(centerX - 30, centerY + 22, 60, 20).build());
   }

   private void apply() {
      int value = this.parse();
      FriendlyByteBuf buf = FriendlyByteBufs.create();
      buf.writeBlockPos(this.pos);
      buf.writeVarInt(value);
      ClientPlayNetworking.send(RawPayload.of(Phase6Server.SET_TIME_CHANNEL, buf));
      this.onClose();
   }

   private int parse() {
      try {
         int value = Integer.parseInt(this.field.getValue().trim());
         return Math.max(3, value);
      } catch (NumberFormatException var2) {
         return this.seconds;
      }
   }

   public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
      super.extractRenderState(graphics, mouseX, mouseY, partialTick);
      graphics.centeredText(this.font, this.title, this.width / 2, this.height / 2 - 44, -1);
      if (Phase6ClientData.groupAt(this.pos) == null) {
         graphics.centeredText(this.font, Component.literal("这里还没接进按钮分组"), this.width / 2, this.height / 2 - 28, -32640);
      }
   }

   public boolean isPauseScreen() {
      return false;
   }

   public void extractBackground(GuiGraphicsExtractor guiGraphics, int mouseX, int mouseY, float partialTick) {
      guiGraphics.fill(0, 0, this.width, this.height, -1072689136);
   }
}
