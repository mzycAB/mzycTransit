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

	Display(String name) {
		this.name = name;
	}

	/** 绿灯 + 倒计时 n（1~10）。 */
	public static Display greenWith(int count) {
		return GREENS[10 - count];
	}

	/** 红灯 + 倒计时 n（1~15）。 */
	public static Display redWith(int count) {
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
