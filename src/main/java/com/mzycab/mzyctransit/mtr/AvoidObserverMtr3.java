package com.mzycab.mzyctransit.mtr;

import mtr.data.Rail;
import mtr.data.Train;
import mtr.path.PathData;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;

import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 避让区间的<b>MTR 3.x</b> 列车观察器：和 {@link AvoidObserver}（MTR 4.x）做同一件事，
 * 只是 3.2.2 的路径模型不同，需要单独一份。
 *
 * <p>3.2.2 的 {@code Train.railProgress} 就是<b>整条路径上的绝对距离</b>，{@code PathData.rail}
 * 有 {@code getLength() / getPosition(double)}，所以不需要 4.x 那套
 * {@code getStartDistance/getRailLength}：段起点距离自己累加一次、按路径对象缓存即可。</p>
 *
 * <p>判定与 4.x 完全一致：车头真正越过入口（{@code progress >= 入口距离}）才算“在区间里”，
 * 越过出口 + 0.6 格算驶出；进区间前 14 秒内报 {@code 0}（预告），进区间报 {@code 1}，驶出报 {@code 2}。</p>
 *
 * <p>只有装 MTR 3.x 时这个类才会被加载（由 {@code VehicleStopMixinMtr3} 调用），
 * 未装 MTR 或装 4.x 时不会碰到这里的任何类。</p>
 */
public final class AvoidObserverMtr3 {
	private static final double NEAR_RADIUS = 512.0D;
	private static final double MATCH_RADIUS = 2.5D;
	private static final double ENTRY_LOOKBACK = 1.5D;
	private static final double EXIT_SLACK = 0.6D;
	private static final double BACKTRACK_MARGIN = 200.0D;

	/** 路径段起点距离缓存：键是路径表本身（同一列车的 path 不变就复用）。 */
	private static final Map<List<PathData>, double[]> STARTS = new WeakHashMap<>();
	/** 每列车每条链上次投影出的入口 / 出口距离。 */
	private static final Map<String, Map<Integer, double[]>> SPANS = new ConcurrentHashMap<>();

	private AvoidObserverMtr3() {
	}

	public static void observe(Train train, int index, List<PathData> path) {
		if (train == null || path == null || path.isEmpty() || index < 0 || index >= path.size()) {
			return;
		}
		List<AvoidServer.Chain> chains = AvoidServer.chains();
		if (chains.isEmpty()) {
			return;
		}
		final double progress = train.getRailProgress();
		final double speed = Math.abs(train.getSpeed());
		Vec3 head = head(path, index, progress);
		if (head == null) {
			return;
		}
		final String trainKey = train.trainId + "@" + train.id;
		if (SPANS.size() > 256) {
			SPANS.clear();
		}
		Map<Integer, double[]> spans = SPANS.computeIfAbsent(trainKey, key -> new ConcurrentHashMap<>());
		final double[] starts = STARTS.computeIfAbsent(path, AvoidObserverMtr3::prefix);

		for (AvoidServer.Chain chain : chains) {
			final boolean near = near(head, chain.entry()) || near(head, chain.exit());
			double[] span = spans.get(chain.id());
			if (span == null) {
				if (!near) {
					continue;
				}
				span = resolve(path, starts, index, progress, chain);
				if (span == null) {
					continue;
				}
				spans.put(chain.id(), span);
			} else if (!near && Double.isNaN(span[1])) {
				spans.remove(chain.id());
				AvoidServer.observe(chain.id(), train.id, 2, -1L, -1L);
				continue;
			}

			final boolean exitKnown = !Double.isNaN(span[1]);
			if (exitKnown && progress >= span[1] + EXIT_SLACK) {
				spans.remove(chain.id());
				AvoidServer.observe(chain.id(), train.id, 2, -1L, -1L);
				continue;
			}
			if (progress >= span[0]) {
				if (!exitKnown) {
					double exit = crossing(path, starts, index, progress, chain.exit(), span[0] + 1.0E-3D);
					if (exit > span[0]) {
						span[1] = exit;
						if (progress >= exit + EXIT_SLACK) {
							spans.remove(chain.id());
							AvoidServer.observe(chain.id(), train.id, 2, -1L, -1L);
							continue;
						}
					}
				}
				final long etaExit = exitKnown || !Double.isNaN(span[1])
						? millis(span[1] - progress, speed) : -1L;
				AvoidServer.observe(chain.id(), train.id, 1, -1L, etaExit);
				continue;
			}

			if (span[0] - progress > BACKTRACK_MARGIN) {
				spans.remove(chain.id());
				continue;
			}
			final long etaEntry = millis(span[0] - progress, speed);
			if (etaEntry < 0L || etaEntry > AvoidServer.LEAD_MILLIS) {
				continue;
			}
			AvoidServer.observe(chain.id(), train.id, 0, etaEntry, -1L);
		}
	}

	private static long millis(double distance, double speed) {
		if (speed < 0.05D) {
			// 停着的车给不出 ETA：按“很远”处理，既不预告，也不会被当成已进入（进入看 progress）
			return Long.MAX_VALUE;
		}
		return (long) Math.min(Long.MAX_VALUE / 4L, Math.max(0.0D, distance / speed * 1000.0D));
	}

	/** 每段起点在整条路径上的绝对距离。 */
	private static double[] prefix(List<PathData> path) {
		double[] starts = new double[path.size()];
		double sum = 0.0D;
		for (int i = 0; i < path.size(); i++) {
			starts[i] = sum;
			sum += length(path, i);
		}
		return starts;
	}

	private static double length(List<PathData> path, int i) {
		PathData data = path.get(i);
		if (data == null || data.rail == null) {
			return 0.0D;
		}
		try {
			return Math.max(data.rail.getLength(), 0.0D);
		} catch (Throwable ignored) {
			return 0.0D;
		}
	}

	private static Vec3 head(List<PathData> path, int index, double progress) {
		PathData data = path.get(index);
		if (data == null || data.rail == null) {
			return null;
		}
		try {
			// 段内位置：整条路径的绝对距离减去本段起点
			double[] starts = STARTS.computeIfAbsent(path, AvoidObserverMtr3::prefix);
			double local = Math.max(0.0D, Math.min(length(path, index), progress - starts[index]));
			Vec3 pos = data.rail.getPosition(local);
			return pos;
		} catch (Throwable ignored) {
			return null;
		}
	}

	private static boolean near(Vec3 head, BlockPos pos) {
		double dx = head.x - (pos.getX() + 0.5D);
		double dz = head.z - (pos.getZ() + 0.5D);
		return dx * dx + dz * dz <= NEAR_RADIUS * NEAR_RADIUS;
	}

	private static double[] resolve(List<PathData> path, double[] starts, int index, double progress,
			AvoidServer.Chain chain) {
		final double entry = crossing(path, starts, index, progress, chain.entry(), progress - ENTRY_LOOKBACK);
		final double exit = crossing(path, starts, index, progress, chain.exit(),
				entry < 0.0D ? progress - EXIT_SLACK : entry + 1.0E-3D);
		if (entry < 0.0D) {
			if (exit < 0.0D) {
				return null;
			}
			return new double[] { Double.NEGATIVE_INFINITY, exit };
		}
		if (exit >= 0.0D && exit <= entry) {
			return null;
		}
		return new double[] { entry, exit < 0.0D ? Double.NaN : exit };
	}

	private static double crossing(List<PathData> path, double[] starts, int index, double progress, BlockPos pos,
			double lowerBound) {
		final double px = pos.getX() + 0.5D;
		final double pz = pos.getZ() + 0.5D;
		final double floor = Math.max(lowerBound, progress - 3.0D);
		final int from = Math.max(0, index - 3);
		for (int i = from; i < path.size(); i++) {
			final double start = starts[i];
			if (start > progress + 900.0D) {
				break;
			}
			final double len = Math.max(length(path, i), 0.0001D);
			if (start + len < floor) {
				continue;
			}
			Rail rail = path.get(i).rail;
			if (rail == null) {
				continue;
			}
			Vec3 a;
			Vec3 b;
			try {
				a = rail.getPosition(0.0D);
				b = rail.getPosition(len);
			} catch (Throwable ignored) {
				continue;
			}
			if (a == null || b == null) {
				continue;
			}
			final double vx = b.x - a.x;
			final double vz = b.z - a.z;
			final double vv = vx * vx + vz * vz;
			double t = vv < 1.0E-6D ? 0.0D : ((px - a.x) * vx + (pz - a.z) * vz) / vv;
			t = Math.max(0.0D, Math.min(1.0D, t));
			final double qx = a.x + vx * t;
			final double qz = a.z + vz * t;
			final double dx = px - qx;
			final double dz = pz - qz;
			if (Math.sqrt(dx * dx + dz * dz) > MATCH_RADIUS) {
				continue;
			}
			final double absolute = start + len * t;
			if (absolute < floor) {
				continue;
			}
			return absolute;
		}
		return -1.0D;
	}
}
