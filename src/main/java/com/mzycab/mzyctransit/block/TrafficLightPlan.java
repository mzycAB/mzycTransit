package com.mzycab.mzyctransit.block;

import java.util.Arrays;
import java.util.List;

/**
 * 路口相位预设表。
 *
 * <p>一个预设就是一串首尾相接的相位段（每段 = 一个方向的直行或左转）。各道灯的相位由
 * “它在本预设里跟随哪几段”算出来：直行灯跟随本向直行段，左转灯跟随本向左转段，右转灯
 * 跟随预设指定的绿灯段（相位 4 里南北/东西右转同时跟随两个左转段），调头暂时与左转同步。</p>
 *
 * <p>绿灯之后接 3 秒黄灯，右转灯同样有这 3 秒黄灯（跟随的绿灯段结束时由绿转黄再转红），
 * 不会从绿直接跳到红。红灯时长 = 本段绿灯结束后
 * 到下一次绿灯之前的全部时间（把其余相位的绿+黄都算进去），倒计时只在最后 15 秒显示
 * 15→01；绿灯倒计时在最后 10 秒显示 10→01。</p>
 *
 * <p>预设里没有本向左转相位时（相位 1 两侧、相位 2 东西、相位 3 南北），该向左转与调头灯
 * 改跟随本向直行段，即与同向直行灯同步亮绿（绿 26 秒 → 黄 3 秒 → 红）。</p>
 *
 * <p>预设周期分别是 58 / 72 / 72 / 86 秒；相位 5 特殊：全部灯黄灯 1 秒亮、1 秒暗循环，
 * 接进 MTR 闭塞区间时按绿灯放行。相位表在类加载时按 tick 展开成数组，
 * 之后每帧查询只做一次数组下标，没有逐帧算术。</p>
 */
public final class TrafficLightPlan {
	/** 灯的功能。id 用于拼注册名。 */
	public enum Function {
		STRAIGHT("straight"), LEFT("left"), RIGHT("right"), UTURN("uturn");

		private final String id;

		Function(String id) {
			this.id = id;
		}

		public String id() {
			return this.id;
		}
	}

	/** 车道方向。id 用于拼注册名。 */
	public enum Axis {
		NS("ns"), EW("ew");

		private final String id;

		Axis(String id) {
			this.id = id;
		}

		public String id() {
			return this.id;
		}
	}

	/**
	 * 直行灯的灯面样式：圆圈灯镜 / 直行箭头 / 电车竖条（有轨电车专用信号）。
	 *
	 * <p>电车样式按 CJ/T 539—2019《有轨电车信号系统通用技术条件》8.2.5：允许通行为白色竖线，
	 * 禁止通行为蓝色横线，通行向禁止过渡时显示黄色圆灯。竖条与横条不显示倒计时。</p>
	 */
	public enum StraightStyle {
		CIRCLE("circle"), ARROW("arrow"), TRAM("tram");

		private final String id;

		StraightStyle(String id) {
			this.id = id;
		}

		public String id() {
			return this.id;
		}

		public static StraightStyle byId(String id) {
			for (StraightStyle style : values()) {
				if (style.id.equals(id)) {
					return style;
				}
			}
			return CIRCLE;
		}

		/** 由网络包里的序号还原，越界一律按圆圈版处理。 */
		public static StraightStyle byOrdinal(int ordinal) {
			StraightStyle[] values = values();
			return ordinal >= 0 && ordinal < values.length ? values[ordinal] : CIRCLE;
		}
	}

	public static final int PRESET_COUNT = 5;

	/**
	 * 相位 5：不管方向与功能，一律黄灯 1 秒亮、1 秒暗循环。
	 *
	 * <p>它给还没接进自定义相位板的路口用：灯只黄闪，提醒司机“此处信号未配置”；
	 * 一旦这盏灯被 MTR 的彩色信号连接器绑进闭塞区间，服务端直接按绿灯放行
	 * （见 {@code StopBindingServer#lightPhase}）。</p>
	 */
	public static final int FLASHING_PRESET = 5;
	/** 黄闪一个周期 40 tick，前 20 tick 亮、后 20 tick 灭；人行灯的黄色 88 也吃这套节奏。 */
	public static final int FLASH_ON_TICKS = 20;
	public static final int FLASH_PERIOD_TICKS = 40;

	/** 相位段时长（tick，20 tick = 1 秒）：直行绿 26 秒、左转绿 11 秒，黄灯一律 3 秒。 */
	private static final int YELLOW_TICKS = 60;
	private static final int STRAIGHT_GREEN_TICKS = 520;
	private static final int LEFT_GREEN_TICKS = 220;

	/** 倒计时每个数字 1 秒；绿灯最多 10 个数、红灯最多 15 个数。 */
	private static final int STEP_TICKS = 20;
	private static final int GREEN_DIGITS = 10;
	private static final int RED_DIGITS = 15;

	private static final byte GREEN = 0;
	private static final byte YELLOW = 1;
	private static final byte RED = 2;
	private static final byte DARK = 3;

	private record Step(Axis axis, boolean left, int greenTicks) {
	}

	private static final int AXIS_COUNT = Axis.values().length;
	private static final int FUNCTION_COUNT = Function.values().length;

	/**
	 * 相位 1..4 的相位段序列（相位 5 黄闪另算）。
	 *
	 * <p>相位 1：南北直行 → 东西直行；相位 2：南北直行 → 南北左转 → 东西直行；
	 * 相位 3：南北直行 → 东西直行 → 东西左转；
	 * 相位 4：南北直行 → 南北左转 → 东西直行 → 东西左转。</p>
	 */
	private static final List<List<Step>> PRESETS = List.of(
			List.of(step(Axis.NS, false), step(Axis.EW, false)),
			List.of(step(Axis.NS, false), step(Axis.NS, true), step(Axis.EW, false)),
			List.of(step(Axis.NS, false), step(Axis.EW, false), step(Axis.EW, true)),
			List.of(step(Axis.NS, false), step(Axis.NS, true), step(Axis.EW, false), step(Axis.EW, true)));

	private static Step step(Axis axis, boolean left) {
		return new Step(axis, left, left ? LEFT_GREEN_TICKS : STRAIGHT_GREEN_TICKS);
	}

	/** SOURCES[预设][方向][功能] = 该灯跟随的相位段下标；空数组表示本预设没有这道灯的相位，常红。 */
	private static final int[][][][] SOURCES = buildSources();

	/** 每道灯展开后的相位表：周期长度 + 每 tick 的灯色 + 距本灯色结束还有多少 tick。 */
	private static final class Plan {
		private final int period;
		private final byte[] color;
		private final int[] remaining;

		private Plan(int period, byte[] color, int[] remaining) {
			this.period = period;
			this.color = color;
			this.remaining = remaining;
		}
	}

	private static final Plan[] PLANS = buildPlans();

	private TrafficLightPlan() {
	}

	private static int index(int preset, Axis axis, Function function) {
		return (preset - 1) * AXIS_COUNT * FUNCTION_COUNT + axis.ordinal() * FUNCTION_COUNT + function.ordinal();
	}

	/**
	 * 某预设里是否给这道灯安排了绿灯相位。
	 *
	 * <p>目前每道灯都至少能落到一个相位段（没有本向左转相位时退化为跟随本向直行段），
	 * 所以四个预设都是满套。保留这个判断是为了让相位表改动后能自动多退少补。</p>
	 */
	public static boolean hasPhase(int preset, Axis axis, Function function) {
		return SOURCES[preset - 1][axis.ordinal()][function.ordinal()].length > 0;
	}

	/**
	 * 查询某道灯在给定世界时刻的显示形态。
	 *
	 * @param preset   相位预设序号（1..4）
	 * @param axis     车道方向
	 * @param function 功能
	 * @param gameTime 世界总刻
	 */
	public static Display displayOf(int preset, Axis axis, Function function, long gameTime) {
		if (preset == FLASHING_PRESET) {
			return Math.floorMod(gameTime, (long) FLASH_PERIOD_TICKS) < FLASH_ON_TICKS
					? Display.YELLOW
					: Display.FLASH_DARK;
		}
		Plan plan = PLANS[index(preset, axis, function)];
		int t = (int) Math.floorMod(gameTime, (long) plan.period);
		byte color = plan.color[t];
		int digit = (plan.remaining[t] + STEP_TICKS - 1) / STEP_TICKS;
		if (color == GREEN) {
			return digit <= GREEN_DIGITS ? Display.greenWith(digit) : Display.GREEN;
		}
		if (color == YELLOW) {
			return Display.YELLOW;
		}
		return digit <= RED_DIGITS ? Display.redWith(digit) : Display.RED;
	}

	/**
	 * 某道灯当前绿灯段还剩多少 tick；不是绿灯（黄/红/黄闪）返回 {@code -1}。
	 *
	 * <p>只给客户端画「绿灯末段闪烁」用，不参与拦车判断。</p>
	 */
	public static int greenRemaining(int preset, Axis axis, Function function, long gameTime) {
		if (preset == FLASHING_PRESET) {
			return -1;
		}
		Plan plan = PLANS[index(preset, axis, function)];
		int t = (int) Math.floorMod(gameTime, (long) plan.period);
		return plan.color[t] == GREEN ? plan.remaining[t] : -1;
	}

	private static int[][][][] buildSources() {
		int[][][][] table = new int[PRESET_COUNT][AXIS_COUNT][FUNCTION_COUNT][];
		for (int p = 0; p < PRESET_COUNT; p++) {
			for (int a = 0; a < AXIS_COUNT; a++) {
				for (int f = 0; f < FUNCTION_COUNT; f++) {
					table[p][a][f] = new int[0];
				}
			}
		}

		// 直行灯一律跟随本向直行段；左转/调头优先跟随本向左转段，预设里没有本向左转相位时
		// 改跟随本向直行段（此时绿灯 26 秒、黄 3 秒，与同向直行灯同步亮绿）。
		straightAndTurn(table, 0, 0, 1, -1, -1);
		straightAndTurn(table, 1, 0, 2, 1, -1);
		straightAndTurn(table, 2, 0, 1, -1, 2);
		straightAndTurn(table, 3, 0, 2, 1, 3);

		// 右转：相位 1 两侧都跟直行；相位 2 南北跟左转、东西跟直行；
		// 相位 3 南北跟直行、东西跟左转；相位 4 两侧都同时跟两个左转相位。
		follow(table, 0, Axis.NS, Function.RIGHT, 0);
		follow(table, 0, Axis.EW, Function.RIGHT, 1);
		follow(table, 1, Axis.NS, Function.RIGHT, 1);
		follow(table, 1, Axis.EW, Function.RIGHT, 2);
		follow(table, 2, Axis.NS, Function.RIGHT, 0);
		follow(table, 2, Axis.EW, Function.RIGHT, 2);
		follow(table, 3, Axis.NS, Function.RIGHT, 1, 3);
		follow(table, 3, Axis.EW, Function.RIGHT, 1, 3);

		// 相位 5（黄闪）：八道灯都算“有相位”，挂到占位段 0 上；
		// displayOf 对它直接走黄闪分支，不读这张表。
		for (Axis axis : Axis.values()) {
			for (Function function : Function.values()) {
				follow(table, FLASHING_PRESET - 1, axis, function, 0);
			}
		}
		return table;
	}

	/**
	 * 给一个预设的两个方向布置 直行 / 左转 / 调头：
	 * 南北直行段、东西直行段、南北左转段、东西左转段的下标（-1 表示本预设没有这段）。
	 */
	private static void straightAndTurn(int[][][][] table, int preset, int nsStraight, int ewStraight,
			int nsLeft, int ewLeft) {
		follow(table, preset, Axis.NS, Function.STRAIGHT, nsStraight);
		follow(table, preset, Axis.EW, Function.STRAIGHT, ewStraight);
		int nsTurn = nsLeft >= 0 ? nsLeft : nsStraight;
		int ewTurn = ewLeft >= 0 ? ewLeft : ewStraight;
		follow(table, preset, Axis.NS, Function.LEFT, nsTurn);
		follow(table, preset, Axis.NS, Function.UTURN, nsTurn);
		follow(table, preset, Axis.EW, Function.LEFT, ewTurn);
		follow(table, preset, Axis.EW, Function.UTURN, ewTurn);
	}

	private static void follow(int[][][][] table, int preset, Axis axis, Function function, int... steps) {
		table[preset][axis.ordinal()][function.ordinal()] = steps;
	}

	private static Plan[] buildPlans() {
		Plan[] plans = new Plan[PRESET_COUNT * AXIS_COUNT * FUNCTION_COUNT];
		for (int preset = 1; preset <= PRESET_COUNT; preset++) {
			for (Axis axis : Axis.values()) {
				for (Function function : Function.values()) {
					plans[index(preset, axis, function)] = buildPlan(preset, axis, function);
				}
			}
		}
		return plans;
	}

	private static Plan buildPlan(int preset, Axis axis, Function function) {
		if (preset == FLASHING_PRESET) {
			byte[] color = new byte[FLASH_PERIOD_TICKS];
			Arrays.fill(color, 0, FLASH_ON_TICKS, YELLOW);
			Arrays.fill(color, FLASH_ON_TICKS, FLASH_PERIOD_TICKS, DARK);
			int[] remaining = new int[FLASH_PERIOD_TICKS];
			Arrays.fill(remaining, FLASH_PERIOD_TICKS + 400);
			return new Plan(FLASH_PERIOD_TICKS, color, remaining);
		}
		List<Step> steps = PRESETS.get(preset - 1);
		int[] starts = new int[steps.size()];
		int cursor = 0;
		for (int i = 0; i < steps.size(); i++) {
			starts[i] = cursor;
			cursor += steps.get(i).greenTicks() + YELLOW_TICKS;
		}
		int period = cursor;

		byte[] color = new byte[period];
		Arrays.fill(color, RED);
		for (int i : SOURCES[preset - 1][axis.ordinal()][function.ordinal()]) {
			int greenStart = starts[i];
			int greenEnd = Math.min(greenStart + steps.get(i).greenTicks(), period);
			Arrays.fill(color, greenStart, greenEnd, GREEN);
			Arrays.fill(color, greenEnd, Math.min(greenEnd + YELLOW_TICKS, period), YELLOW);
		}

		int[] remaining = new int[period];
		int head = -1;
		for (int t = 0; t < period; t++) {
			if (color[t] != color[(t + period - 1) % period]) {
				head = t;
				break;
			}
		}
		if (head < 0) {
			// 整周期同色（没有绿灯段的灯），给一个大于倒计时上限的值，输出就是纯红灯
			Arrays.fill(remaining, period);
		} else {
			int t = head;
			int done = 0;
			while (done < period) {
				int span = 1;
				while (span < period && color[(t + span) % period] == color[t]) {
					span++;
				}
				for (int k = 0; k < span; k++) {
					remaining[(t + k) % period] = span - k;
				}
				t = (t + span) % period;
				done += span;
			}
		}
		return new Plan(period, color, remaining);
	}
}
