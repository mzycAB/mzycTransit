import com.mzycab.mzyctransit.block.Display;
import com.mzycab.mzyctransit.block.TrafficLightPlan;

import java.util.ArrayList;
import java.util.List;

/** 相位表断言：把每道灯的绿灯段长度量出来，逐条对照需求。 */
public class AssertCheck {
	private static boolean green(Display display) {
		String name = display.getSerializedName();
		return name.equals("green") || name.startsWith("green_");
	}

	private static boolean yellow(Display display) {
		return display.getSerializedName().equals("yellow");
	}

	public static void main(String[] args) {
		boolean ok = true;
		int[][] expectedLeftGreen = {
				{520, 520}, // 相位 1：两侧左转都跟直行（26 秒）
				{220, 520}, // 相位 2：南北 11 秒、东西跟直行 26 秒
				{520, 220}, // 相位 3：南北跟直行、东西 11 秒
				{220, 220}}; // 相位 4：两侧都有 11 秒左转相位

		for (int preset = 1; preset <= 4; preset++) {
			int period = TrafficLightPlan.periodOf(preset);
			for (TrafficLightPlan.Axis axis : TrafficLightPlan.Axis.values()) {
				for (TrafficLightPlan.Function function : TrafficLightPlan.Function.values()) {
					List<Integer> greens = new ArrayList<>();
					List<Integer> yellows = new ArrayList<>();
					int run = 0;
					boolean lastGreen = false;
					boolean lastYellow = false;
					for (int t = 0; t < period; t++) {
						Display display = TrafficLightPlan.displayOf(preset, axis, function, t);
						boolean g = green(display);
						boolean y = yellow(display);
						if (g) {
							run++;
						} else if (lastGreen) {
							greens.add(run);
							run = 0;
						}
						if (y && !lastYellow) {
							yellows.add(t);
						}
						lastGreen = g;
						lastYellow = y;
					}
					if (lastGreen) {
						greens.add(run);
					}

					int expectedGreen;
					if (function == TrafficLightPlan.Function.STRAIGHT) {
						expectedGreen = 520;
					} else if (function == TrafficLightPlan.Function.RIGHT) {
						expectedGreen = -1; // 右转单独核
					} else {
						expectedGreen = expectedLeftGreen[preset - 1][axis.ordinal()];
					}

					boolean pass;
					if (function == TrafficLightPlan.Function.RIGHT) {
						pass = !greens.isEmpty();
					} else {
						pass = greens.stream().allMatch(length -> length == expectedGreen)
								&& !greens.isEmpty();
					}
					boolean yellowExpected = function != TrafficLightPlan.Function.RIGHT;
					if (yellowExpected && function != TrafficLightPlan.Function.RIGHT) {
						pass = pass && yellows.size() == greens.size();
					} else {
						pass = pass && yellows.isEmpty();
					}
					ok &= pass;
					System.out.println(String.format("%-4s p%d %-12s %-9s green=%s yellow=%s %s",
							pass ? "OK" : "FAIL", preset, axis.id(), function.id(),
							greens, yellows, pass ? "" : "<== 与预期不符"));
				}
			}
		}
		System.out.println(ok ? "ALL PASS" : "SOME FAILED");
	}
}
