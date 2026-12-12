package com.mzycab.mzyctransit.mtr;

import com.mzycab.mzyctransit.mixin.VehicleAccess;
import org.mtr.core.data.PathData;
import org.mtr.core.data.Vehicle;
import org.mtr.core.tool.Vector;
import org.mtr.libraries.it.unimi.dsi.fastutil.objects.ObjectImmutableList;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 列车侧的避让观察器：只读 MTR 的路径，不碰世界、不改 MTR 的状态。
 *
 * <p>由 {@code VehicleStopMixin} 在 {@code railBlockedDistance} 入口调用（那里能拿到当前路径段与
 * {@code railProgress}）。做法：把节点 (x,z) 投影到车行折线上，得到它在整条路径上的绝对距离；
 * 车头距离落进 [入口−1.5, 出口) 才算“在区间里”，越过出口才算“驶出”。</p>
 *
 * <p><b>入口与出口一起记：</b>出口那几段路在列车驶出之后就不在<i>当前段附近</i>了，重新投影会失败，
 * 所以第一次认出这条链时就把入口、出口的绝对距离一起存下来（{@link #EXITS}）。</p>
 *
 * <p><b>只有真正越过入口才算“在区间里”：</b>缓存里有出口距离，只说明“这列车打算走这一段”，
 * 不代表它已经进来了。停在入口前面等着（红灯、站停）时必须是“还没进区间”，
 * 否则线会提前变蓝、画面也提前切成避让时序。判定用 {@code progress >= 入口距离}（不留余量），
 * 所以车头停在节点前多少都算“没进”；缓存只在“车头确实在入口之后、出口之前”时才算数。</p>
 */
public final class AvoidObserver {
	/** 车头当前位置与节点水平距离超过这个值就不做投影（省掉绝大多数远车的开销）。 */
	private static final double NEAR_RADIUS = 512.0D;
	/** 顶点到底线的允许误差（格）：MTR 的轨道中心线有半格级偏差。 */
	private static final double MATCH_RADIUS = 2.5D;
	/** 车头还没到节点 1 时，投影入口允许往下回看的余量（格）。**只用于“找入口”，不参与“是否已进入”的判定**。 */
	private static final double ENTRY_LOOKBACK = 1.5D;
	/** 车头越过节点 2 超过这么多格才算驶出（避免抖动）。 */
	private static final double EXIT_SLACK = 0.6D;
	/** 缓存里的入口比车头还靠前这么远：这列车显然不在走这一段（掉头 / 改道 / 回库），把缓存丢掉。 */
	private static final double BACKTRACK_MARGIN = 200.0D;

	/** 每辆车每条链算出来的入口 / 出口距离（绝对 railProgress），驶出或改道后移除。 */
	private static final Map<Long, Map<Integer, Span>> EXITS = new ConcurrentHashMap<>();

	/** 一条链在这条路径上的入口 / 出口距离；出口还没投影出来时为 {@link Double#NaN}。 */
	private static final class Span {
		final double entry;
		double exit;

		Span(double entry, double exit) {
			this.entry = entry;
			this.exit = exit;
		}

		boolean exitKnown() {
			return !Double.isNaN(this.exit);
		}
	}

	private AvoidObserver() {
	}

	/** 只清理内存，不动业务状态（换存档时调用）。 */
	public static void clear() {
		EXITS.clear();
	}

	public static void observe(Vehicle vehicle, int index, double progress) {
		if (vehicle == null) {
			return;
		}
		if (((VehicleAccess) vehicle).mzyctransit$isClientside()) {
			return;
		}
		java.util.List<AvoidServer.Chain> chains = AvoidServer.chains();
		if (chains.isEmpty()) {
			return;
		}
		Vector head = vehicle.getHeadPositionAndTiltAngle().position();
		ObjectImmutableList<PathData> path = vehicle.vehicleExtraData.immutablePath;
		if (head == null || path == null || path.isEmpty()) {
			return;
		}
		long vehicleId = vehicle.getId();
		if (EXITS.size() > 256) {
			// 车被删掉时不会有人来通知，偶尔清一次，避免长期运行越攒越多
			EXITS.clear();
		}
		Map<Integer, Span> spans = EXITS.computeIfAbsent(vehicleId, key -> new ConcurrentHashMap<>());
		long nowTime = ((VehicleAccess) vehicle).mzyctransit$timeAlong(progress);
		for (AvoidServer.Chain chain : chains) {
			final boolean near = near(head, chain.entry()) || near(head, chain.exit());
			Span span = spans.get(chain.id());
			if (span == null) {
				if (!near) {
					continue;
				}
				span = resolve(path, index, progress, chain);
				if (span == null) {
					continue;
				}
				spans.put(chain.id(), span);
			} else if (!near && !span.exitKnown()) {
				// 入口 / 出口都算不出来，车头又已经跑远：别再把它留在“区间里”，直接判驶出
				spans.remove(chain.id());
				AvoidServer.observe(chain.id(), vehicleId, 2, -1L, -1L);
				continue;
			}

			// 已越过出口：驶出
			if (span.exitKnown() && progress >= span.exit + EXIT_SLACK) {
				spans.remove(chain.id());
				AvoidServer.observe(chain.id(), vehicleId, 2, -1L, -1L);
				continue;
			}

			// ★ 必须真的越过入口才算“在区间里”：progress 至少要到入口距离。
			//   以前这里留了 1.5 格余量，于是车停在节点前 1.5 米以内（等红灯 / 站停）也被当成
			//   “已经进来了”——区间里一直有车 ⇒ 红灯一直压着不放、线也一直是蓝的。
			//   车头确实压在节点上（progress == entry）算进入，这是“已经开进区间”的边界。
			if (progress >= span.entry) {
				// 确实在区间里（入口压线也算）。出口还没投影出来时，边走边补一次。
				if (!span.exitKnown()) {
					final double exit = crossing(path, index, progress, chain.exit(), span.entry + 1.0E-3D);
					if (exit > span.entry) {
						span.exit = exit;
						if (progress >= span.exit + EXIT_SLACK) {
							spans.remove(chain.id());
							AvoidServer.observe(chain.id(), vehicleId, 2, -1L, -1L);
							continue;
						}
					}
				}
				final long etaExit = span.exitKnown() && nowTime > 0L
						? Math.max(0L, ((VehicleAccess) vehicle).mzyctransit$timeAlong(span.exit) - nowTime)
						: -1L;
				AvoidServer.observe(chain.id(), vehicleId, 1, -1L, etaExit);
				continue;
			}

			// 还没到入口：这列车根本没进区间，绝不能报 zone 1（否则线提前变蓝、相位板被提前顶掉）
			if (span.entry - progress > BACKTRACK_MARGIN) {
				// 入口反而在很前面：这列车不是朝这个方向走的，缓存作废，下面重新认
				spans.remove(chain.id());
				continue;
			}
			final long etaEntry = nowTime > 0L
					? ((VehicleAccess) vehicle).mzyctransit$timeAlong(span.entry) - nowTime
					: -1L;
			// 太远的车不用报（14 秒窗口之外一律不管）
			final long eta = Math.max(0L, etaEntry);
			if (etaEntry < 0L || eta > AvoidServer.LEAD_MILLIS) {
				continue;
			}
			AvoidServer.observe(chain.id(), vehicleId, 0, eta, -1L);
		}
	}

	/**
	 * 第一次认出这条链：把入口与出口在整条路径上的绝对距离一起投影出来。
	 *
	 * <p>入口按“车头还没到（含压线 1.5 格）”取第一个穿越点；出口取入口之后第一个穿越点，
	 * 所以不会再出现“出口落在入口之前、于是刚进区间就判驶出”的情况。
	 * 车头已经开进区间较深（入口投影不到）时，把入口当成负无穷：只按出口判断驶出。</p>
	 *
	 * @return 认不出来（前面既没有入口也没有出口）时返回 {@code null}
	 */
	private static Span resolve(ObjectImmutableList<PathData> path, int index, double progress,
			AvoidServer.Chain chain) {
		final double entry = crossing(path, index, progress, chain.entry(), progress - ENTRY_LOOKBACK);
		final double exit = crossing(path, index, progress, chain.exit(),
				entry < 0.0D ? progress - EXIT_SLACK : entry + 1.0E-3D);
		if (entry < 0.0D) {
			if (exit < 0.0D) {
				return null;
			}
			// 已经在区间里（入口在车头后面太远，投影不到）：只管什么时候驶出
			return new Span(Double.NEGATIVE_INFINITY, exit);
		}
		if (exit >= 0.0D && exit <= entry) {
			// 出口在入口之前：这条路径不是按 A→B 走的，不算这条链
			return null;
		}
		return new Span(entry, exit < 0.0D ? Double.NaN : exit);
	}

	/** 车头水平距离节点是否还在这条链的关注范围里。 */
	private static boolean near(Vector head, net.minecraft.core.BlockPos pos) {
		double dx = head.x() - (pos.getX() + 0.5D);
		double dz = head.z() - (pos.getZ() + 0.5D);
		return dx * dx + dz * dz <= NEAR_RADIUS * NEAR_RADIUS;
	}

	/**
	 * 把节点投影到“从 index 段开始往后”的折线上，返回<b>路径顺序上第一个</b>穿越点的绝对距离；
	 * 没命中返回 -1。
	 *
	 * <p>取“顺序上第一个”而不是“离得最近的那个”：路口附近多根轨道会挤在同一点上，
	 * 按最近匹配很容易挑到列车早就走过（或还没走到）的邻轨，于是入口 / 出口的距离整体错位。
	 * 只接受离车头不太远的结果（前 900 格、下界之后）。</p>
	 *
	 * @param lowerBound 结果必须不小于这个绝对距离（入口取车头−1.5 格，出口取入口之后）
	 */
	private static double crossing(ObjectImmutableList<PathData> path, int index, double progress,
			net.minecraft.core.BlockPos pos, double lowerBound) {
		final double px = pos.getX() + 0.5D;
		final double pz = pos.getZ() + 0.5D;
		final double floor = Math.max(lowerBound, progress - 3.0D);
		final int from = Math.max(0, index - 3);
		for (int i = from; i < path.size(); i++) {
			PathData pathData = path.get(i);
			double start = pathData.getStartDistance();
			if (start > progress + 900.0D) {
				break;
			}
			double length = Math.max(pathData.getRailLength(), 0.0001D);
			if (start + length < floor) {
				continue;
			}
			Vector a = positionAt(pathData, 0.0D);
			Vector b = positionAt(pathData, length);
			double ax = a.x();
			double az = a.z();
			double bx = b.x();
			double bz = b.z();
			double vx = bx - ax;
			double vz = bz - az;
			double vv = vx * vx + vz * vz;
			double t = vv < 1.0E-6D ? 0.0D : ((px - ax) * vx + (pz - az) * vz) / vv;
			t = Math.max(0.0D, Math.min(1.0D, t));
			double qx = ax + vx * t;
			double qz = az + vz * t;
			double dx = px - qx;
			double dz = pz - qz;
			if (Math.sqrt(dx * dx + dz * dz) > MATCH_RADIUS) {
				continue;
			}
			double absolute = start + length * t;
			if (absolute < floor) {
				continue;
			}
			return absolute;
		}
		return -1.0D;
	}

	/**
	 * 路径上某段距离处的坐标。
	 *
	 * <p>MTR 4.1（1.21 系）起 {@code PathData} 不再直接给点，几何计算搬到了 {@code Rail.railMath}；
	 * 行车方向（{@code reversePositions}）仍由 {@code PathData} 决定，一并带进去。</p>
	 */
	private static Vector positionAt(PathData pathData, double distance) {
		org.mtr.core.data.Rail rail = pathData.getRail();
		if (rail != null && rail.railMath != null) {
			return rail.railMath.getPosition(distance, pathData.reversePositions);
		}
		// 轨道数据缺失时的兜底：按两端点线性插值（与 MTR 自己在无效轨道上的算法一致）
		double t = Math.max(0.0D, Math.min(1.0D,
				distance / Math.max(pathData.getRailLength(), 1.0D)));
		org.mtr.core.data.Position p1 = pathData.getOrderedPosition1();
		org.mtr.core.data.Position p2 = pathData.getOrderedPosition2();
		return new Vector(
				p1.getX() + (p2.getX() - p1.getX()) * t,
				p1.getY() + (p2.getY() - p1.getY()) * t,
				p1.getZ() + (p2.getZ() - p1.getZ()) * t);
	}
}
