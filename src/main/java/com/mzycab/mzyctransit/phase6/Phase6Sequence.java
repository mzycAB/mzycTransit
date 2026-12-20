package com.mzycab.mzyctransit.phase6;

import com.mzycab.mzyctransit.block.Display;

/**
 * 相位 6（按钮触发相位）的时间表与灯面换算。
 *
 * <p>一次按钮触发的时间线（20 tick = 1 秒）：</p>
 * <ol>
 *   <li>车道灯绿灯 10 秒，读秒 10→01，最后 3 秒灯镜灭-亮闪；</li>
 *   <li>黄灯 3 秒；</li>
 *   <li>红灯 = 人行绿灯 + 1 秒缓冲，读秒 15→01（多出来的前段只亮红灯、不读数）；</li>
 *   <li>红灯一开始人行灯转绿，亮人行绿灯时长后转红；末 15 秒黄色读秒 15→01，
 *       人形从读秒出现起按 1 秒周期灭-亮闪（数字不跟着闪）；红灯还剩最后 1 秒时人行已红。</li>
 * </ol>
 *
 * <p>没有触发、或一次序列走完，车道灯回到常绿、人行灯回到常红。</p>
 *
 * <p>全是纯函数（只吃参数，不读状态），服务端判相位、客户端画灯面用的是同一套算法，
 * 因此不会出现两边对不上的情况。</p>
 */
public final class Phase6Sequence {
	/** 车道灯绿灯时长（10 秒）。 */
	public static final int GREEN_TICKS = 200;
	/** 黄灯时长（3 秒）。 */
	public static final int YELLOW_TICKS = 60;
	/** 红灯比人行绿灯多出来的缓冲（1 秒）。 */
	public static final int BUFFER_TICKS = 20;
	/** 人行绿灯默认时长（20 秒）。 */
	public static final int DEFAULT_PED_GREEN_TICKS = 400;
	/** 时长界面可调的人行绿灯下限（3 秒）：再短就来不及看清绿灯闪完。没有上限。 */
	public static final int MIN_PED_GREEN_TICKS = 60;

	private Phase6Sequence() {
	}

	/** 红灯总时长 = 人行绿灯 + 1 秒缓冲。 */
	public static int redTicks(int pedGreenTicks) {
		return clampPedGreen(pedGreenTicks) + BUFFER_TICKS;
	}

	/** 把任意配置夹到允许范围（只保底，不设上限）。 */
	public static int clampPedGreen(int ticks) {
		return Math.max(MIN_PED_GREEN_TICKS, ticks);
	}

	/** 一次完整序列的长度。 */
	public static int cycleTicks(int pedGreenTicks) {
		return GREEN_TICKS + YELLOW_TICKS + redTicks(pedGreenTicks);
	}

	private static long elapsed(long triggerTime, long gameTime) {
		return gameTime - triggerTime;
	}

	/**
	 * 这一组是否处于“待触发”状态：没触发过、或上一次序列已经走完（车道灯常绿、无读秒）。
	 * 只有这时按按钮才算数。
	 */
	public static boolean isIdle(int pedGreenTicks, long triggerTime, long gameTime) {
		if (triggerTime < 0L) {
			return true;
		}
		long t = elapsed(triggerTime, gameTime);
		return t < 0L || t >= cycleTicks(pedGreenTicks);
	}

	private static boolean idle(int pedGreenTicks, long triggerTime, long gameTime) {
		return isIdle(pedGreenTicks, triggerTime, gameTime);
	}

	private static int digitOf(long remainingTicks) {
		return (int) ((remainingTicks + 19L) / 20L);
	}

	/** 车道灯当前灯面。 */
	public static Display vehicleDisplay(int pedGreenTicks, long triggerTime, long gameTime) {
		if (idle(pedGreenTicks, triggerTime, gameTime)) {
			return Display.GREEN;
		}
		long t = elapsed(triggerTime, gameTime);
		if (t < GREEN_TICKS) {
			int digit = digitOf(GREEN_TICKS - t);
			return digit <= 10 ? Display.greenWith(digit) : Display.GREEN;
		}
		if (t < GREEN_TICKS + YELLOW_TICKS) {
			return Display.YELLOW;
		}
		int digit = digitOf(cycleTicks(pedGreenTicks) - t);
		// 红灯读秒全模组只到 15：多出来的时间就亮一盏红灯，不显示 16 以上的数字
		return digit <= 15 ? Display.redWith(digit) : Display.RED;
	}

	/** 车道灯绿灯剩余 tick（不闪时为 -1），供绿灯末段闪烁使用。 */
	public static int vehicleGreenRemaining(int pedGreenTicks, long triggerTime, long gameTime) {
		if (idle(pedGreenTicks, triggerTime, gameTime)) {
			return -1;
		}
		long t = elapsed(triggerTime, gameTime);
		return t < GREEN_TICKS ? (int) (GREEN_TICKS - t) : -1;
	}

	/** 人行灯当前灯面（绿 / 红；绿灯期间才有读秒）。 */
	public static Display pedestrianDisplay(int pedGreenTicks, long triggerTime, long gameTime) {
		return pedestrianGreenRemaining(pedGreenTicks, triggerTime, gameTime) > 0 ? Display.GREEN : Display.RED;
	}

	/** 人行绿灯剩余 tick；0 表示当前是红灯。 */
	public static int pedestrianGreenRemaining(int pedGreenTicks, long triggerTime, long gameTime) {
		if (idle(pedGreenTicks, triggerTime, gameTime)) {
			return 0;
		}
		long t = elapsed(triggerTime, gameTime);
		long redStart = GREEN_TICKS + YELLOW_TICKS;
		long pedEnd = redStart + clampPedGreen(pedGreenTicks);
		if (t < redStart || t >= pedEnd) {
			return 0;
		}
		return (int) (pedEnd - t);
	}
}
