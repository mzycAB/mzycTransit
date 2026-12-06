import com.mzycab.mzyctransit.block.Display;
import com.mzycab.mzyctransit.block.TrafficLightPlan;

/** 相位表体检：把每个预设里每道灯的整周期显示跳变打出来，人工核对时长与先后顺序。 */
public class PlanCheck {
	public static void main(String[] args) {
		for (int preset = 1; preset <= 4; preset++) {
			int period = TrafficLightPlan.periodOf(preset);
			System.out.println("== 相位" + preset + "  周期 " + period + " tick = " + (period / 20.0) + " 秒");
			for (TrafficLightPlan.Axis axis : TrafficLightPlan.Axis.values()) {
				for (TrafficLightPlan.Function function : TrafficLightPlan.Function.values()) {
					StringBuilder line = new StringBuilder();
					line.append(String.format("%-2s/%-8s ", axis.id(), function.id()));
					String previous = null;
					for (int t = 0; t < period; t++) {
						String name = TrafficLightPlan.displayOf(preset, axis, function, t).getSerializedName();
						if (!name.equals(previous)) {
							line.append(String.format("%6.1fs=%-9s", t / 20.0, name));
							previous = name;
						}
					}
					System.out.println(line);
				}
			}
			System.out.println();
		}
	}
}
