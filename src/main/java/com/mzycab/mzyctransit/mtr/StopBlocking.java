package com.mzycab.mzyctransit.mtr;

/**
 * 停车占用快照：服务端每 tick 刷新一次，MTR 的列车模拟线程（同一个服务端线程）只读。
 *
 * <p>本类刻意不引用任何 MTR 类型，保证未安装 MTR 时也能正常加载；真正读轨道的地方在
 * {@code VehicleStopMixin}。快照每组 7 个 long：A 端 xyz、B 端 xyz、是否启用。</p>
 */
public final class StopBlocking {
	private static final int STRIDE = 7;

	private static volatile long[] snapshot = new long[0];

	private StopBlocking() {
	}

	public static void update(long[] data) {
		snapshot = data == null ? new long[0] : data;
	}

	public static long[] snapshot() {
		return snapshot;
	}

	public static int stride() {
		return STRIDE;
	}
}
