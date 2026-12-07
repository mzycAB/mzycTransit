package com.mzycab.mzyctransit.client;

import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.Minecraft;
import com.mojang.blaze3d.vertex.PoseStack;
import static com.mzycab.mzyctransit.client.GuiCompat.*;
import static com.mzycab.mzyctransit.client.ButtonCompat.builder;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.network.chat.TextComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;

import java.awt.Color;
import java.util.Locale;
import java.util.function.IntConsumer;

/**
 * 取色界面：左边是饱和度/亮度方块，右边一条竖的色相条，再右边是 16 进制与 RGB 输入框。
 *
 * <p>界面尺寸与控件位置按 MTR 仪表板那一版取色器一比一摆：方块 (20, 20) 起、宽
 * {@code width - 160}、高 {@code height - 40}；色相条在方块右侧 20 像素宽；输入框在
 * {@code 80 + 宽} 那一列。关闭界面时把当前颜色交回去。</p>
 */
public class PhaseColorScreen extends Screen {
	private static final int RIGHT_WIDTH = 60;
	private static final int SATURATION_BRIGHTNESS_X = 20;
	private static final int SATURATION_BRIGHTNESS_Y = 20;

	private enum Drag {
		NONE, SATURATION_BRIGHTNESS, HUE
	}

	private final Screen parent;
	private final IntConsumer onPicked;
	private final int oldColor;
	private float hue;
	private float saturation;
	private float brightness;
	private Drag drag = Drag.NONE;

	private EditBox hexField;
	private EditBox redField;
	private EditBox greenField;
	private EditBox blueField;
	private Button resetButton;
	private boolean updatingText;

	private DynamicTexture svTexture;
	private NativeImage svImage;
	private ResourceLocation svId;
	private float svHue = Float.NaN;
	private int svWidth = -1;
	private int svHeight = -1;

	public PhaseColorScreen(Screen parent, int color, IntConsumer onPicked) {
		super(new TextComponent("颜色"));
		this.parent = parent;
		this.onPicked = onPicked;
		this.oldColor = color & 0xFFFFFF;
		this.setHsb(this.oldColor);
	}

	private int mainWidth() {
		return Math.max(8, this.width - 100 - RIGHT_WIDTH);
	}

	private int mainHeight() {
		return Math.max(8, this.height - 40);
	}

	@Override
	protected void init() {
		final int startX = 80 + this.mainWidth();
		final int mainHeight = this.mainHeight();

		this.hexField = this.addRenderableWidget(new EditBox(this.font, startX + 2, 36, 56, 20, TextComponent.EMPTY));
		this.hexField.setMaxLength(6);
		this.hexField.setFilter(text -> text.matches("[0-9A-Fa-f]*"));
		this.hexField.setResponder(this::onHexTyped);

		this.redField = this.addRenderableWidget(new EditBox(this.font, startX + 2, 80, 56, 20, TextComponent.EMPTY));
		this.redField.setMaxLength(3);
		this.redField.setFilter(text -> text.matches("\\d*"));
		this.redField.setResponder(text -> this.onChannelTyped(text, 16));

		this.greenField = this.addRenderableWidget(new EditBox(this.font, startX + 2, 104, 56, 20, TextComponent.EMPTY));
		this.greenField.setMaxLength(3);
		this.greenField.setFilter(text -> text.matches("\\d*"));
		this.greenField.setResponder(text -> this.onChannelTyped(text, 8));

		this.blueField = this.addRenderableWidget(new EditBox(this.font, startX + 2, 128, 56, 20, TextComponent.EMPTY));
		this.blueField.setMaxLength(3);
		this.blueField.setFilter(text -> text.matches("\\d*"));
		this.blueField.setResponder(text -> this.onChannelTyped(text, 0));

		this.resetButton = this.addRenderableWidget(builder(new TextComponent("重置"), button -> {
			this.setHsb(this.oldColor);
			button.active = false;
		}).bounds(startX, mainHeight, RIGHT_WIDTH, 20).build());

		this.setColorText(this.currentColor(), false);
	}

	@Override
	public void render(PoseStack poseStack, int mouseX, int mouseY, float partialTick) {
		super.render(poseStack, mouseX, mouseY, partialTick);
		final int mainWidth = this.mainWidth();
		final int mainHeight = this.mainHeight();
		final int rightCenter = 80 + mainWidth + 30;

		drawCenteredStringSafe(poseStack, this.font,  "颜色", rightCenter, 20, 0xFFFFFFFF);
		drawCenteredStringSafe(poseStack, this.font,  "RGB", rightCenter, 64, 0xFFFFFFFF);

		this.ensureSvTexture(mainWidth, mainHeight);
		blitTexture(poseStack, this.svId, SATURATION_BRIGHTNESS_X, SATURATION_BRIGHTNESS_Y, mainWidth, mainHeight,
				0.0F, 0.0F, mainWidth, mainHeight, mainWidth, mainHeight);

		for (int i = 0; i < mainHeight; i++) {
			final int color = Color.HSBtoRGB((float) i / (float) (mainHeight - 1), 1.0F, 1.0F);
			fillRect(poseStack, 40 + mainWidth, 20 + i, 60 + mainWidth, 20 + i + 1, color);
		}

		final int selected = Color.HSBtoRGB(this.hue, this.saturation, this.brightness);
		fillRect(poseStack, 80 + mainWidth + 1, 157, 80 + mainWidth + RIGHT_WIDTH - 1, mainHeight - 1, selected);

		final int selectedHue = Math.round(this.hue * (float) (mainHeight - 1));
		fillRect(poseStack, 40 + mainWidth, 20 + selectedHue - 1, 60 + mainWidth, 20 + selectedHue + 2, 0xFF000000);
		fillRect(poseStack, 40 + mainWidth, 20 + selectedHue, 60 + mainWidth, 20 + selectedHue + 1, 0xFFFFFFFF);

		final int selectedSaturation = Math.round(this.saturation * (float) (mainWidth - 1));
		final int selectedBrightness = Math.round(this.brightness * (float) (mainHeight - 1));
		final int markerX = 20 + selectedSaturation;
		final int markerY = 20 + mainHeight - selectedBrightness;
		fillRect(poseStack, markerX - 1, markerY - 1, markerX + 2, markerY, 0xFF000000);
		fillRect(poseStack, markerX, markerY - 2, markerX + 1, markerY + 1, 0xFF000000);
		fillRect(poseStack, markerX, markerY - 1, markerX + 1, markerY, 0xFFFFFFFF);
	}

	private int currentColor() {
		return Color.HSBtoRGB(this.hue, this.saturation, this.brightness) & 0xFFFFFF;
	}

	private void setHsb(int color) {
		final float[] hsb = Color.RGBtoHSB(color >> 16 & 0xFF, color >> 8 & 0xFF, color & 0xFF, null);
		this.hue = hsb[0];
		this.saturation = hsb[1];
		this.brightness = hsb[2];
	}

	private void setColorText(int color, boolean padZero) {
		this.updatingText = true;
		try {
			String hex = Integer.toHexString(color & 0xFFFFFF).toUpperCase(Locale.ENGLISH);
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
					this.resetButton.active = (color & 0xFFFFFF) != this.oldColor;
				}
			}
		} finally {
			this.updatingText = false;
		}
	}

	private void onHexTyped(String text) {
		if (this.updatingText || text.isEmpty()) {
			return;
		}
		try {
			final int value = Integer.parseInt(text, 16);
			if (value != this.currentColor()) {
				this.setHsb(value);
				this.setColorText(value, true);
			}
		} catch (NumberFormatException ignored) {
		}
	}

	private void onChannelTyped(String text, int shift) {
		if (this.updatingText || text.isEmpty()) {
			return;
		}
		try {
			final int value = Integer.parseInt(text);
			final int current = this.currentColor();
			if ((current >> shift & 0xFF) != value) {
				this.setHsb((current & ~(0xFF << shift)) + (Math.min(255, value) << shift));
				this.setColorText(this.currentColor(), false);
			}
		} catch (NumberFormatException ignored) {
		}
	}

	/** 饱和度/亮度方块用一张贴图画，色相变了才重建（MTR 那版是逐像素 fill，帧率很低）。 */
	private void ensureSvTexture(int mainWidth, int mainHeight) {
		if (this.svTexture != null && this.svWidth == mainWidth && this.svHeight == mainHeight
				&& Math.abs(this.svHue - this.hue) < 0.0005F) {
			return;
		}
		if (this.svTexture != null) {
			Minecraft.getInstance().getTextureManager().release(this.svId);
			this.svTexture.close();
		}
		this.svImage = new NativeImage(mainWidth, mainHeight, false);
		for (int x = 0; x < mainWidth; x++) {
			final float s = (float) x / (float) (mainWidth - 1);
			for (int y = 0; y < mainHeight; y++) {
				final float b = 1.0F - (float) y / (float) (mainHeight - 1);
				final int rgb = Color.HSBtoRGB(this.hue, s, b);
				this.svImage.setPixelRGBA(x, y,
						0xFF000000 | (rgb & 0xFF) << 16 | (rgb >> 8 & 0xFF) << 8 | (rgb >> 16 & 0xFF));
			}
		}
		this.svTexture = new DynamicTexture(this.svImage);
		this.svId = new ResourceLocation("mzyctransit",
				"color_picker/" + mainWidth + "x" + mainHeight);
		Minecraft.getInstance().getTextureManager().register(this.svId, this.svTexture);
		this.svWidth = mainWidth;
		this.svHeight = mainHeight;
		this.svHue = this.hue;
	}

	@Override
	public boolean mouseClicked(double mouseX, double mouseY, int button) {
		final int mainWidth = this.mainWidth();
		final int mainHeight = this.mainHeight();
		this.drag = Drag.NONE;
		if (mouseY >= SATURATION_BRIGHTNESS_Y && mouseY < SATURATION_BRIGHTNESS_Y + mainHeight) {
			if (mouseX >= SATURATION_BRIGHTNESS_X && mouseX < SATURATION_BRIGHTNESS_X + mainWidth) {
				this.drag = Drag.SATURATION_BRIGHTNESS;
			} else if (mouseX >= 40 + mainWidth && mouseX < 60 + mainWidth) {
				this.drag = Drag.HUE;
			}
		}
		if (this.drag != Drag.NONE) {
			this.selectColor(mouseX, mouseY);
			return true;
		}
		return super.mouseClicked(mouseX, mouseY, button);
	}

	@Override
	public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
		if (this.drag != Drag.NONE) {
			this.selectColor(mouseX, mouseY);
			return true;
		}
		return super.mouseDragged(mouseX, mouseY, button, dragX, dragY);
	}

	@Override
	public boolean mouseReleased(double mouseX, double mouseY, int button) {
		this.drag = Drag.NONE;
		return super.mouseReleased(mouseX, mouseY, button);
	}

	private void selectColor(double mouseX, double mouseY) {
		final int mainWidth = this.mainWidth();
		final int mainHeight = this.mainHeight();
		if (this.drag == Drag.SATURATION_BRIGHTNESS) {
			this.saturation = (float) Mth.clamp((mouseX - SATURATION_BRIGHTNESS_X) / (double) mainWidth, 0.0D, 1.0D);
			this.brightness = 1.0F
					- (float) Mth.clamp((mouseY - SATURATION_BRIGHTNESS_Y) / (double) mainHeight, 0.0D, 1.0D);
			this.setColorText(this.currentColor(), true);
		} else if (this.drag == Drag.HUE) {
			this.hue = (float) Mth.clamp((mouseY - SATURATION_BRIGHTNESS_Y) / (double) mainHeight, 0.0D, 1.0D);
			this.setColorText(this.currentColor(), true);
		}
	}

	@Override
	public void onClose() {
		final int picked = this.currentColor();
		if (this.svTexture != null) {
			Minecraft.getInstance().getTextureManager().release(this.svId);
			this.svTexture.close();
			this.svTexture = null;
		}
		if (this.onPicked != null) {
			this.onPicked.accept(picked);
		}
		Minecraft.getInstance().setScreen(this.parent);
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}
}
