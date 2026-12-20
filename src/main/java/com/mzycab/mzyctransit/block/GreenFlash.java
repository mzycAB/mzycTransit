package com.mzycab.mzyctransit.block;

/**
 * 绿灯末段闪烁。
 *
 * <p><b>车灯：</b>绿灯最后 3 秒（倒计时从 04 跳到 03 的那一刻）开始，
 * 按「灭 7.5 tick → 亮 7.5 tick」交替 4 次，共 60 tick，正好接上黄灯。</p>
 *
 * <p><b>人行灯：</b>绿灯最后 15 秒（黄色读秒 15→01 出现的那一刻）就起闪，
 * 按「灭 10 tick → 亮 10 tick」，1 秒一个周期，15 秒正好 15 个周期。</p>
 *
 * <p>两半严格等长：世界渲染用带亚 tick 的 {@link #isDark(double)} / {@link #isPedestrianDark(double)}，
 * 边界落在 tick 中间，所以每次灭、每次亮在画面上完全一样长；界面小灯点没有 partialTick，用整 tick 版近似。</p>
 *
 * <p>只影响画面：{@link Display} 的语义不变，服务端拦车仍把这段算绿灯，
 * 列车不会因为闪烁而制动。</p>
 */
public final class GreenFlash {
	/** 车灯闪烁窗口：绿灯结束前 60 tick（= 3 秒 = 倒计时 03、02、01 这段）。 */
	public static final int WINDOW_TICKS = 60;
	/** 车灯一个「灭 + 亮」周期 15 tick，4 个周期正好 60 tick。 */
	private static final double PERIOD_TICKS = 15.0D;
	/** 车灯周期里属于「灭」的一半。 */
	private static final double DARK_TICKS = 7.5D;

	/** 人行灯闪烁窗口：绿灯最后 15 秒（= 黄色读秒 15→01 这段，与读秒窗口等长）。 */
	public static final int PEDESTRIAN_WINDOW_TICKS = TrafficLightR2PlanBlock.COUNTDOWN_WINDOW_TICKS;
	/** 人行灯一个「灭 + 亮」周期 20 tick（= 1 秒），15 秒正好 15 个周期。 */
	private static final double PEDESTRIAN_PERIOD_TICKS = 20.0D;
	/** 人行灯周期里属于「灭」的一半。 */
	private static final double PEDESTRIAN_DARK_TICKS = 10.0D;

	private GreenFlash() {
	}

	/**
	 * 车灯：这一 tick 是否处于绿灯末段闪烁的「灭」半段。
	 *
	 * @param remaining 绿灯距结束还剩多少 tick（窗口外、非绿灯传负数）
	 */
	public static boolean isDark(int remaining) {
		return isDark((double) remaining);
	}

	/**
	 * 车灯亚 tick 版：调用方传 {@code 剩余 tick - partialTick}，灭/亮各占 7.5 tick，
	 * 边界正好落在两 tick 之间，肉眼看不到长短差。
	 */
	public static boolean isDark(double remaining) {
		if (remaining <= 0.0D || remaining > WINDOW_TICKS) {
			return false;
		}
		return (WINDOW_TICKS - remaining) % PERIOD_TICKS < DARK_TICKS;
	}

	/**
	 * 人行灯：绿灯最后 15 秒（读秒 15→01 期间）里，这一 tick 是否处于「灭」半段。
	 *
	 * @param remaining 人行绿灯距结束还剩多少 tick（窗口外、非绿灯传负数）
	 */
	public static boolean isPedestrianDark(int remaining) {
		return isPedestrianDark((double) remaining);
	}

	/**
	 * 人行灯亚 tick 版：调用方传 {@code 剩余 tick - partialTick}，灭/亮各占 10 tick，
	 * 一个周期正好 1 秒。
	 */
	public static boolean isPedestrianDark(double remaining) {
		if (remaining <= 0.0D || remaining > PEDESTRIAN_WINDOW_TICKS) {
			return false;
		}
		return (PEDESTRIAN_WINDOW_TICKS - remaining) % PEDESTRIAN_PERIOD_TICKS < PEDESTRIAN_DARK_TICKS;
	}
}
