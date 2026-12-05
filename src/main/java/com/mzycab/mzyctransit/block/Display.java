package com.mzycab.mzyctransit.block;

import net.minecraft.util.StringRepresentable;

/**
 * 圆框红绿灯的显示状态：关机、黄灯，以及绿灯/红灯形态下的倒计时数码显示。
 * 石斧开关机只影响关机与否，开机后显示由全局时钟相位决定。
 */
public enum Display implements StringRepresentable {
	OFF("off"),
	GREEN("green"),
	GREEN_10("green_10"), GREEN_09("green_09"), GREEN_08("green_08"), GREEN_07("green_07"),
	GREEN_06("green_06"), GREEN_05("green_05"), GREEN_04("green_04"), GREEN_03("green_03"),
	GREEN_02("green_02"), GREEN_01("green_01"),
	YELLOW("yellow"),
	/** 相位 5 黄闪的熄灭半周期：不画灯镜，但整盏灯仍算“开机”。 */
	FLASH_DARK("flash_dark"),
	RED("red"),
	RED_15("red_15"), RED_14("red_14"), RED_13("red_13"), RED_12("red_12"), RED_11("red_11"),
	RED_10("red_10"), RED_09("red_09"), RED_08("red_08"), RED_07("red_07"), RED_06("red_06"),
	RED_05("red_05"), RED_04("red_04"), RED_03("red_03"), RED_02("red_02"), RED_01("red_01");

	private static final Display[] GREENS = {
			GREEN_10, GREEN_09, GREEN_08, GREEN_07, GREEN_06, GREEN_05, GREEN_04, GREEN_03, GREEN_02, GREEN_01 };
	private static final Display[] REDS = {
			RED_15, RED_14, RED_13, RED_12, RED_11, RED_10, RED_09, RED_08, RED_07, RED_06,
			RED_05, RED_04, RED_03, RED_02, RED_01 };

	private final String name;
	/** 构造期算好的分类，热路径（每帧渲染、每 tick 拦车）不必再比较字符串。 */
	private final boolean greenFamily;
	private final boolean redFamily;

	Display(String name) {
		this.name = name;
		this.greenFamily = name.startsWith("green");
		this.redFamily = name.startsWith("red");
	}

	/** 绿灯（含倒计时）——与旧代码 {@code getSerializedName().startsWith("green")} 等价。 */
	public boolean isGreenFamily() {
		return this.greenFamily;
	}

	/** 红灯（含倒计时）——与旧代码 {@code getSerializedName().startsWith("red")} 等价。 */
	public boolean isRedFamily() {
		return this.redFamily;
	}

	/** 纯黄灯（不含相位 5 的熄灭半周期）。 */
	public boolean isYellow() {
		return this == YELLOW;
	}

	/** 绿灯 + 倒计时 n（1~10）。 */
	public static Display greenWith(int count) {
		return GREENS[10 - count];
	}

	/** 红灯 + 倒计时 n（1~15）。全模组的红灯读秒上限都是 15，超过 15 秒只亮红灯不读数。 */
	public static Display redWith(int count) {
		if (count < 1) {
			count = 1;
		} else if (count > 15) {
			count = 15;
		}
		return REDS[15 - count];
	}

	/** 点亮形态（黄灯/绿灯/红灯，含倒计时）提供 15 级亮度。 */
	public boolean isLit() {
		return this != OFF;
	}

	@Override
	public String getSerializedName() {
		return this.name;
	}
}
