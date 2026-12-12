package com.mzycab.mzyctransit.block;

import net.minecraft.util.StringRepresentable;

/**
 * 人行红绿灯显示层（只给 {@link TrafficLightR2DisplayBlock} 用，不进方块状态）：
 * 红灯人形、绿灯人形、熄灭，以及绿灯最后 15 秒的黄色读秒 15→01。
 *
 * <p>灯格人形和读秒数字是两层：灯闪的时候只熄人形那一层，数字层照常显示。</p>
 */
public enum PedestrianDisplay implements StringRepresentable {
	RED("red"),
	GREEN("green"),
	OFF("off"),
	/**
	 * 读秒 + 人形一起画的一层：人形居中在下格、黄色数字居中在上格（红灯此时是灭的，
	 * 上格正好空着）。两者在同一个模型里，位置不会各自跑偏。
	 */
	C15("c15"), C14("c14"), C13("c13"), C12("c12"), C11("c11"),
	C10("c10"), C09("c09"), C08("c08"), C07("c07"), C06("c06"),
	C05("c05"), C04("c04"), C03("c03"), C02("c02"), C01("c01"),
	/** 只有黄色数字的一层：绿灯闪烁的“灭”半段用它，人形熄掉而数字照常显示。 */
	D15("d15"), D14("d14"), D13("d13"), D12("d12"), D11("d11"),
	D10("d10"), D09("d09"), D08("d08"), D07("d07"), D06("d06"),
	D05("d05"), D04("d04"), D03("d03"), D02("d02"), D01("d01"),
	/**
	 * 黄色“88”：只有数字的一层，两个数位都摆成 8。
	 *
	 * <p>给“闪”用的：相位 5（还没接进路口）的人行灯，以及路口相位里被设成
	 * {@code LIGHT_FLASH} 的人行灯，都按黄闪节奏只亮这一层——没有人形，只有随闪
	 * 亮灭的黄色 88。</p>
	 */
	S88("s88");

	private static final PedestrianDisplay[] COUNTS = {
			null, C01, C02, C03, C04, C05, C06, C07, C08, C09,
			C10, C11, C12, C13, C14, C15 };

	private static final PedestrianDisplay[] DIGITS = {
			null, D01, D02, D03, D04, D05, D06, D07, D08, D09,
			D10, D11, D12, D13, D14, D15 };

	private final String name;

	PedestrianDisplay(String name) {
		this.name = name;
	}

	/** 1..15 → “人形 + 数字”层；越界按 1 / 15 夹住。 */
	public static PedestrianDisplay countOf(int digit) {
		return COUNTS[Math.min(Math.max(digit, 1), 15)];
	}

	/** 1..15 → “只有数字”层；越界按 1 / 15 夹住。 */
	public static PedestrianDisplay digitOf(int digit) {
		return DIGITS[Math.min(Math.max(digit, 1), 15)];
	}

	@Override
	public String getSerializedName() {
		return this.name;
	}
}
