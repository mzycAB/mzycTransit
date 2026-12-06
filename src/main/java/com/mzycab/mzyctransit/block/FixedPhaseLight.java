package com.mzycab.mzyctransit.block;

/**
 * 常亮红绿灯的标记：灯面永远固定一种颜色（红 / 黄 / 绿），不跟世界时钟循环、不读秒、不闪。
 *
 * <p>渲染与拦车判断都靠它区分“按相位表推算的动态灯”和“恒定的常亮灯”：</p>
 * <ul>
 *   <li>渲染层不再去相位表里查“绿灯还剩多少 tick”，所以不会误触发绿灯末段闪烁；</li>
 *   <li>MTR 闭塞区间按 {@link TrafficLightC3Block#phaseOf(long)} 读到的就是这个固定颜色。</li>
 * </ul>
 */
public interface FixedPhaseLight {
	/** 这盏灯固定显示的颜色（{@link Display#GREEN} / {@link Display#YELLOW} / {@link Display#RED}）。 */
	Display fixedDisplay();
}
