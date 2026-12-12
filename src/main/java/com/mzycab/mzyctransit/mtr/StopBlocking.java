package com.mzycab.mzyctransit.mtr;

/**
 * 停车占用快照：服务端每 tick 刷新一次，MTR 的列车模拟线程（同一个服务端线程）只读。
 *
 * <p>本类刻意不引用任何 MTR 类型，保证未安装 MTR 时也能正常加载；真正读轨道的地方在
 * {@code VehicleStopMixin}。快照每组 7 个 long：A 端 xyz、B 端 xyz、是否启用。</p>
 */
public final class StopBlocking {
	private static final int STRIDE = 7;
	private static final long[] EMPTY = new long[0];

	private static volatile long[] snapshot = EMPTY;

	/**
	 * 单人游戏是否处于暂停（ESC 菜单 / 失焦暂停）。
	 *
	 * <p>暂停时世界时钟不走、红绿灯停在原地，而 MTR 的仿真线程仍按真实时间推进列车——
	 * 这一瞬间任何“红灯”都会变成永久红灯。所以暂停期间把闭塞区间整体视为不启用，
	 * 列车该走就走；恢复后由服务端下一 tick 立刻重建快照。</p>
	 */
	private static volatile boolean paused;

	private StopBlocking() {
	}

	public static void update(long[] data) {
		snapshot = data == null ? EMPTY : data;
	}

	/** 当前快照；暂停期间恒为空表（等于“一盏灯都不拦车”）。 */
	public static long[] snapshot() {
		return paused ? EMPTY : snapshot;
	}

	public static void setPaused(boolean value) {
		paused = value;
	}

	public static int stride() {
		return STRIDE;
	}
}
