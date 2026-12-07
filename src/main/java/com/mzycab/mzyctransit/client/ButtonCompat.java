package com.mzycab.mzyctransit.client;

import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;

/**
 * 按钮构造兼容层。
 *
 * <p>1.19.3 起 {@code Button} 才有链式 {@code builder(...).bounds(...).build()}；1.18.2 只有
 * {@code new Button(x, y, w, h, message, onPress)}。界面代码统一改成 {@code builder(...)}
 * 静态导入，链式写法原样保留，落到 1.18.2 时由这里拼成构造器调用。</p>
 */
public final class ButtonCompat {
	private ButtonCompat() {
	}

	public static Builder builder(Component message, Button.OnPress onPress) {
		return new Builder(message, onPress);
	}

	public static final class Builder {
		private final Component message;
		private final Button.OnPress onPress;
		private int x;
		private int y;
		private int width = 150;
		private int height = 20;

		private Builder(Component message, Button.OnPress onPress) {
			this.message = message;
			this.onPress = onPress;
		}

		public Builder bounds(int x, int y, int width, int height) {
			this.x = x;
			this.y = y;
			this.width = width;
			this.height = height;
			return this;
		}

		public Button build() {
			return new Button(this.x, this.y, this.width, this.height, this.message, this.onPress);
		}
	}
}
