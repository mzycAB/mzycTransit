package com.mzycab.mzyctransit.client;

import com.mojang.blaze3d.platform.NativeImage;
import java.awt.Color;
import java.util.Locale;
import java.util.function.Consumer;
import java.util.function.IntConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;

public class PhaseColorScreen extends Screen {
   private static final int RIGHT_WIDTH = 60;
   private static final int SATURATION_BRIGHTNESS_X = 20;
   private static final int SATURATION_BRIGHTNESS_Y = 20;
   private final Screen parent;
   private final IntConsumer onPicked;
   private final int oldColor;
   private float hue;
   private float saturation;
   private float brightness;
   private PhaseColorScreen.Drag drag = PhaseColorScreen.Drag.NONE;
   private EditBox hexField;
   private EditBox redField;
   private EditBox greenField;
   private EditBox blueField;
   private Button resetButton;
   private boolean updatingText;
   private DynamicTexture svTexture;
   private NativeImage svImage;
   private Identifier svId;
   private float svHue = Float.NaN;
   private int svWidth = -1;
   private int svHeight = -1;

   public PhaseColorScreen(Screen parent, int color, IntConsumer onPicked) {
      super(Component.literal("颜色"));
      this.parent = parent;
      this.onPicked = onPicked;
      this.oldColor = color & 16777215;
      this.setHsb(this.oldColor);
   }

   private int mainWidth() {
      return Math.max(8, this.width - 100 - 60);
   }

   private int mainHeight() {
      return Math.max(8, this.height - 40);
   }

   protected void init() {
      int startX = 80 + this.mainWidth();
      int mainHeight = this.mainHeight();
      this.hexField = (EditBox)this.addRenderableWidget(new EditBox(this.font, startX + 2, 36, 56, 20, Component.empty()));
      this.hexField.setMaxLength(6);
      restrict(this.hexField, "[0-9A-Fa-f]*", this::onHexTyped);
      this.redField = (EditBox)this.addRenderableWidget(new EditBox(this.font, startX + 2, 80, 56, 20, Component.empty()));
      this.redField.setMaxLength(3);
      restrict(this.redField, "\\d*", text -> this.onChannelTyped(text, 16));
      this.greenField = (EditBox)this.addRenderableWidget(new EditBox(this.font, startX + 2, 104, 56, 20, Component.empty()));
      this.greenField.setMaxLength(3);
      restrict(this.greenField, "\\d*", text -> this.onChannelTyped(text, 8));
      this.blueField = (EditBox)this.addRenderableWidget(new EditBox(this.font, startX + 2, 128, 56, 20, Component.empty()));
      this.blueField.setMaxLength(3);
      restrict(this.blueField, "\\d*", text -> this.onChannelTyped(text, 0));
      this.resetButton = (Button)this.addRenderableWidget(Button.builder(Component.literal("重置"), button -> {
         this.setHsb(this.oldColor);
         button.active = false;
      }).bounds(startX, mainHeight, 60, 20).build());
      this.setColorText(this.currentColor(), false);
   }

   public void extractRenderState(GuiGraphicsExtractor guiGraphics, int mouseX, int mouseY, float partialTick) {
      super.extractRenderState(guiGraphics, mouseX, mouseY, partialTick);
      int mainWidth = this.mainWidth();
      int mainHeight = this.mainHeight();
      int rightCenter = 80 + mainWidth + 30;
      guiGraphics.centeredText(this.font, "颜色", rightCenter, 20, -1);
      guiGraphics.centeredText(this.font, "RGB", rightCenter, 64, -1);
      this.ensureSvTexture(mainWidth, mainHeight);
      guiGraphics.blit(this.svId, 20, 20, 20 + mainWidth, 20 + mainHeight, 0.0F, 1.0F, 0.0F, 1.0F);

      for (int i = 0; i < mainHeight; i++) {
         int color = Color.HSBtoRGB((float)i / (float)(mainHeight - 1), 1.0F, 1.0F);
         guiGraphics.fill(40 + mainWidth, 20 + i, 60 + mainWidth, 20 + i + 1, color);
      }

      int selected = Color.HSBtoRGB(this.hue, this.saturation, this.brightness);
      guiGraphics.fill(80 + mainWidth + 1, 157, 80 + mainWidth + 60 - 1, mainHeight - 1, selected);
      int selectedHue = Math.round(this.hue * (float)(mainHeight - 1));
      guiGraphics.fill(40 + mainWidth, 20 + selectedHue - 1, 60 + mainWidth, 20 + selectedHue + 2, -16777216);
      guiGraphics.fill(40 + mainWidth, 20 + selectedHue, 60 + mainWidth, 20 + selectedHue + 1, -1);
      int selectedSaturation = Math.round(this.saturation * (float)(mainWidth - 1));
      int selectedBrightness = Math.round(this.brightness * (float)(mainHeight - 1));
      int markerX = 20 + selectedSaturation;
      int markerY = 20 + mainHeight - selectedBrightness;
      guiGraphics.fill(markerX - 1, markerY - 1, markerX + 2, markerY, -16777216);
      guiGraphics.fill(markerX, markerY - 2, markerX + 1, markerY + 1, -16777216);
      guiGraphics.fill(markerX, markerY - 1, markerX + 1, markerY, -1);
   }

   private int currentColor() {
      return Color.HSBtoRGB(this.hue, this.saturation, this.brightness) & 16777215;
   }

   private void setHsb(int color) {
      float[] hsb = Color.RGBtoHSB(color >> 16 & 0xFF, color >> 8 & 0xFF, color & 0xFF, null);
      this.hue = hsb[0];
      this.saturation = hsb[1];
      this.brightness = hsb[2];
   }

   private void setColorText(int color, boolean padZero) {
      this.updatingText = true;

      try {
         String hex = Integer.toHexString(color & 16777215).toUpperCase(Locale.ENGLISH);
         if (padZero) {
            while (hex.length() < 6) {
               hex = "0" + hex;
            }
         }

         if (this.hexField != null) {
            this.hexField.setValue(hex);
            this.redField.setValue(String.valueOf(color >> 16 & 0xFF));
            this.greenField.setValue(String.valueOf(color >> 8 & 0xFF));
            this.blueField.setValue(String.valueOf(color & 0xFF));
            if (this.resetButton != null) {
               this.resetButton.active = (color & 16777215) != this.oldColor;
            }
         }
      } finally {
         this.updatingText = false;
      }
   }

   private void onHexTyped(String text) {
      if (!this.updatingText && !text.isEmpty()) {
         try {
            int value = Integer.parseInt(text, 16);
            if (value != this.currentColor()) {
               this.setHsb(value);
               this.setColorText(value, true);
            }
         } catch (NumberFormatException var3) {
         }
      }
   }

   private void onChannelTyped(String text, int shift) {
      if (!this.updatingText && !text.isEmpty()) {
         try {
            int value = Integer.parseInt(text);
            int current = this.currentColor();
            if ((current >> shift & 0xFF) != value) {
               this.setHsb((current & ~(255 << shift)) + (Math.min(255, value) << shift));
               this.setColorText(this.currentColor(), false);
            }
         } catch (NumberFormatException var5) {
         }
      }
   }

   private void ensureSvTexture(int mainWidth, int mainHeight) {
      if (this.svTexture == null || this.svWidth != mainWidth || this.svHeight != mainHeight || !(Math.abs(this.svHue - this.hue) < 5.0E-4F)) {
         if (this.svTexture != null) {
            Minecraft.getInstance().getTextureManager().release(this.svId);
            this.svTexture.close();
         }

         this.svImage = new NativeImage(mainWidth, mainHeight, false);

         for (int x = 0; x < mainWidth; x++) {
            float s = (float)x / (float)(mainWidth - 1);

            for (int y = 0; y < mainHeight; y++) {
               float b = 1.0F - (float)y / (float)(mainHeight - 1);
               int rgb = Color.HSBtoRGB(this.hue, s, b);
               this.svImage.setPixelABGR(x, y, 0xFF000000 | (rgb & 0xFF) << 16 | (rgb >> 8 & 0xFF) << 8 | rgb >> 16 & 0xFF);
            }
         }

         this.svTexture = new DynamicTexture(() -> "mzyctransit color picker", this.svImage);
         this.svId = Identifier.fromNamespaceAndPath("mzyctransit", "color_picker/" + mainWidth + "x" + mainHeight);
         Minecraft.getInstance().getTextureManager().register(this.svId, this.svTexture);
         this.svWidth = mainWidth;
         this.svHeight = mainHeight;
         this.svHue = this.hue;
      }
   }

   public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
      double mouseX = event.x();
      double mouseY = event.y();
      int mainWidth = this.mainWidth();
      int mainHeight = this.mainHeight();
      this.drag = PhaseColorScreen.Drag.NONE;
      if (mouseY >= 20.0 && mouseY < (double)(20 + mainHeight)) {
         if (mouseX >= 20.0 && mouseX < (double)(20 + mainWidth)) {
            this.drag = PhaseColorScreen.Drag.SATURATION_BRIGHTNESS;
         } else if (mouseX >= (double)(40 + mainWidth) && mouseX < (double)(60 + mainWidth)) {
            this.drag = PhaseColorScreen.Drag.HUE;
         }
      }

      if (this.drag != PhaseColorScreen.Drag.NONE) {
         this.selectColor(mouseX, mouseY);
         return true;
      } else {
         return super.mouseClicked(event, doubleClick);
      }
   }

   public boolean mouseDragged(MouseButtonEvent event, double dragX, double dragY) {
      if (this.drag != PhaseColorScreen.Drag.NONE) {
         this.selectColor(event.x(), event.y());
         return true;
      } else {
         return super.mouseDragged(event, dragX, dragY);
      }
   }

   public boolean mouseReleased(MouseButtonEvent event) {
      this.drag = PhaseColorScreen.Drag.NONE;
      return super.mouseReleased(event);
   }

   private static void restrict(EditBox field, String allowed, Consumer<String> onText) {
      field.setResponder(text -> {
         if (!text.matches(allowed)) {
            String cleaned = text.replaceAll("[^0-9A-Fa-f]", "");
            field.setValue(cleaned);
         } else {
            onText.accept(text);
         }
      });
   }

   private void selectColor(double mouseX, double mouseY) {
      int mainWidth = this.mainWidth();
      int mainHeight = this.mainHeight();
      if (this.drag == PhaseColorScreen.Drag.SATURATION_BRIGHTNESS) {
         this.saturation = (float)Mth.clamp((mouseX - 20.0) / (double)mainWidth, 0.0, 1.0);
         this.brightness = 1.0F - (float)Mth.clamp((mouseY - 20.0) / (double)mainHeight, 0.0, 1.0);
         this.setColorText(this.currentColor(), true);
      } else if (this.drag == PhaseColorScreen.Drag.HUE) {
         this.hue = (float)Mth.clamp((mouseY - 20.0) / (double)mainHeight, 0.0, 1.0);
         this.setColorText(this.currentColor(), true);
      }
   }

   public void onClose() {
      int picked = this.currentColor();
      if (this.svTexture != null) {
         Minecraft.getInstance().getTextureManager().release(this.svId);
         this.svTexture.close();
         this.svTexture = null;
      }

      if (this.onPicked != null) {
         this.onPicked.accept(picked);
      }

      Minecraft.getInstance().setScreenAndShow(this.parent);
   }

   public boolean isPauseScreen() {
      return false;
   }

   public void extractBackground(GuiGraphicsExtractor guiGraphics, int mouseX, int mouseY, float partialTick) {
      guiGraphics.fill(0, 0, this.width, this.height, -1072689136);
   }

   private static enum Drag {
      NONE,
      SATURATION_BRIGHTNESS,
      HUE;
   }
}
