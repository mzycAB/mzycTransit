import com.mzycab.mzyctransit.block.TrafficLightPlan;

/** 列出会被注册的动态灯 id，用来跟资源目录里实际存在的方块状态文件名对账。 */
public class CountCheck {
	public static void main(String[] args) {
		int count = 0;
		for (int preset = 1; preset <= TrafficLightPlan.PRESET_COUNT; preset++) {
			for (TrafficLightPlan.Axis axis : TrafficLightPlan.Axis.values()) {
				for (TrafficLightPlan.Function function : TrafficLightPlan.Function.values()) {
					if (TrafficLightPlan.hasPhase(preset, axis, function)) {
						System.out.println("traffic_light_" + function.id() + "_p" + preset + "_" + axis.id());
						count++;
					}
				}
			}
		}
		System.out.println("total " + count);
	}
}
