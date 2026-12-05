package com.mzycab.mzyctransit.mixin;

import com.mzycab.mzyctransit.MzycTransit;
import com.mzycab.mzyctransit.mtr.StopBlocking;
import org.mtr.core.data.PathData;
import org.mtr.core.data.Position;
import org.mtr.core.data.VehicleExtraData;
import org.mtr.core.tool.Vector;
import org.mtr.libraries.it.unimi.dsi.fastutil.objects.ObjectArrayList;
import org.mtr.libraries.it.unimi.dsi.fastutil.objects.ObjectImmutableList;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 把“停车绑定”接进 MTR 自己的制动逻辑，而不是另写一套。
 *
 * <p>MTR 在 {@code Vehicle.railBlockedDistance(...)} 里向前扫轨道，遇到“前方被占用”就返回
 * 距离该占用点的长度（负数表示前方畅通），随后 {@code simulateMoving} 拿它和站台停车点取小值，
 * 用原来的加速/制动曲线收敛过去。这里在它算完之后补一刀：若列车前方会经过某个绑定段
 * 的 A 端（A→B 方向），就把返回值换成“到 A 端的距离”。灯变绿时快照里该条不再启用，
 * 什么都不改，列车自然起步。</p>
 *
 * <p><b>匹配完全按几何做，不依赖路径分段：</b>MTR 的轨道是“两根节点之间一整根”，节点可以相距
 * 几百格；路口可能落在长轨道的正中间，此时不存在任何一段路径的起点正好是 A 端，按“段起点
 * 匹配 A”永远打不中。所以对每一段路径取行车方向的起终点（{@link PathData#getPosition(double)}
 * 内部已按 {@code reversePositions} 反算，{@code getPosition(0)} 是行车起点），把 A 端投影到
 * 段上求穿越点；再要求这一段“正在朝 B 端走”（到 B 的距离在缩短）且投影后确实会驶近 B，
 * 反方向与横穿的轨道都过不来。</p>
 *
 * <p>只认穿越点还在前方的列车：已经越过 A 端的（包括已经在停车段里）不拦。</p>
 *
 * <p>注意：{@code railProgress} 声明在父类 {@code VehicleSchema} 上，Mixin 的 {@code @Shadow}
 * 字段不认父类成员（会直接报 InvalidMixinException 让整个 mixin 失效），所以这里不影子化它，
 * 需要的进度一律用目标方法自己的入参。</p>
 *
 * <p>全部包在异常兜底里：MTR 换版本、方法签名变了、轨道数据缺失，都只是这段功能失效，
 * 不会抛到列车模拟里去。</p>
 */
@Mixin(targets = "org.mtr.core.data.Vehicle")
public class VehicleStopMixin {
	/** 最多向前看这么远（格），避免超长路径上的无谓扫描。 */
	private static final double MAX_LOOKAHEAD = 600.0D;
	/** 端点匹配容差（格）：玩家点出的节点与路径采样点会差 1～2 格。 */
	private static final double MATCH_RADIUS = 3.0D;
	/** 确认“真的会开到 B 端”时沿路径最多向前查多远（格）。 */
	private static final double B_VERIFY_LIMIT = 2400.0D;

	/** 首次真正拦下车时打一行日志，便于确认注入是否生效。 */
	private static final AtomicBoolean LOGGED = new AtomicBoolean();
	/** 诊断日志节流（贴近级别）。 */
	private static long lastLog;
	/** 诊断日志节流（抽样级别）。 */
	private static long lastSampleLog;
	/** 停稳判定诊断节流。 */
	private static long lastStopCheckLog;

	@Shadow
	@Final
	public VehicleExtraData vehicleExtraData;

	@Inject(method = "railBlockedDistance(IDDLorg/mtr/libraries/it/unimi/dsi/fastutil/objects/ObjectArrayList;ZZ)D",
			at = @At("RETURN"), cancellable = true, require = 0)
	private void mzyctransit$stopAtEntry(int index, double progress, double extra, ObjectArrayList<?> blocked,
			boolean flag1, boolean flag2, CallbackInfoReturnable<Double> cir) {
		try {
			long[] snapshot = StopBlocking.snapshot();
			if (snapshot.length == 0) {
				return;
			}
			int stride = StopBlocking.stride();
			boolean anyActive = false;
			for (int i = 0; i + stride <= snapshot.length; i += stride) {
				if (snapshot[i + 6] != 0L) {
					anyActive = true;
					break;
				}
			}
			if (!anyActive) {
				return;
			}
			ObjectImmutableList<PathData> path = this.vehicleExtraData.immutablePath;
			if (path == null || path.isEmpty()) {
				return;
			}
			if (extra <= 0.0D) {
				// 速度为 0 的两次判定（站台发车、中途重启）不能粗暴放行也不能粗暴拦下：
				// 只有“本车正停在 A 端”才继续按住，其余一律交还 MTR 自己处理。
				if (index >= 0 && index < path.size()) {
					PathData current = path.get(index);
					double within = clamp(progress - current.getStartDistance(), 0.0D, current.getRailLength());
					Vector here = current.getPosition(within);
					int binding = nearActiveEntry(snapshot, stride, here);
					if (binding >= 0 && verifyReachesB(path, index,
							within / Math.max(current.getRailLength(), 1.0D), snapshot, stride, binding, progress)) {
						cir.setReturnValue(0.0D);
						debug("停车绑定：列车停在 A 端前，保持不动");
					} else {
						// 诊断停稳判定：MTR 原判定 ≥0 说明 8 格窗口内有别车占位或红灯信号（vanilla 行为），
						// -1 说明我们放行、若车仍不动则是时刻表/停站逻辑。用来分辨“车停在车站不动”的成因。
						logStoppedCheck(here, progress, snapshot, stride, cir.getReturnValueD());
					}
				}
				return;
			}
			double ours = distanceToBoundEntry(path, index, progress, snapshot, stride);
			if (ours >= 0.0D) {
				double vanilla = cir.getReturnValueD();
				if (vanilla < 0.0D || vanilla > ours) {
					cir.setReturnValue(ours);
					if (LOGGED.compareAndSet(false, true)) {
						MzycTransit.LOGGER.info("停车绑定已接管 MTR 列车制动，距离 A 端 {} 格",
								String.format("%.1f", ours));
					}
				}
				return;
			}
			// 有启用中的绑定但这列车没拦：贴近绑定端点时深挖，否则远距离抽样
			diagnose(path, index, progress, snapshot, stride);
		} catch (Throwable ignored) {
			// MTR 内部结构变化：本功能静默失效，不影响列车运行。
		}
	}

	/** 节流诊断日志（只进日志，不进聊天栏）。 */
	private static void debug(String message) {
		long now = System.currentTimeMillis();
		if (now - lastLog < 5000L) {
			return;
		}
		lastLog = now;
		MzycTransit.LOGGER.info(message);
	}

	/** 停稳判定诊断（5 秒节流）：本车位置、距最近启用端点、MTR 原判定值。 */
	private static void logStoppedCheck(Vector here, double progress, long[] snapshot, int stride,
			double vanilla) {
		long now = System.currentTimeMillis();
		if (now - lastStopCheckLog < 5000L) {
			return;
		}
		lastStopCheckLog = now;
		double nearest = Double.MAX_VALUE;
		for (int i = 0; i + stride <= snapshot.length; i += stride) {
			if (snapshot[i + 6] == 0L) {
				continue;
			}
			nearest = Math.min(nearest,
					Math.min(distanceSqr(here, snapshot[i], snapshot[i + 1], snapshot[i + 2]),
							distanceSqr(here, snapshot[i + 3], snapshot[i + 4], snapshot[i + 5])));
		}
		String distance = nearest == Double.MAX_VALUE ? "无" : String.format("%.1f", Math.sqrt(nearest));
		MzycTransit.LOGGER.info("停车绑定停稳判定：本车[{}, {}, {}] 进度{} 距最近启用端点{}格 MTR原判定{}（<0=畅通）",
				Math.round(here.x()), Math.round(here.y()), Math.round(here.z()),
				String.format("%.0f", progress), distance, String.format("%.1f", vanilla));
	}

	/**
	 * 从当前路径下标出发，找前方第一个“会以 A→B 方向穿越 A 端”的位置还有多远。
	 *
	 * <p>{@link PathData#getStartDistance()} 是沿整条路径累计的距离，与 {@code railProgress}
	 * 同一坐标系（MTR 自己在 {@code simulateStopped} 里也是拿它与 {@code railProgress} 直接比相等），
	 * 所以距离直接相减即可。穿越点用“A 在这段行车线上的投影”求出，所以 A 落在长轨道中间
	 * 也能命中。</p>
	 */
	private double distanceToBoundEntry(ObjectImmutableList<PathData> path, int index, double progress,
			long[] snapshot, int stride) {
		for (int k = Math.max(0, index); k < path.size(); k++) {
			PathData pathData = path.get(k);
			double start = pathData.getStartDistance();
			if (start - progress > MAX_LOOKAHEAD) {
				break;
			}
			double length = pathData.getRailLength();
			// 廉价预筛（三角不等式，界按弧长算，弯轨同样成立）：任何启用绑定的 A 端都不可能
			// 贴近这段时整段跳过，省掉两次昂贵的 getPosition 弧线插值。绝大多数远端段都能滤掉。
			if (!endpointNearAnyA(pathData, snapshot, stride, length)) {
				continue;
			}
			Vector from = pathData.getPosition(0.0D);
			Vector to = pathData.getPosition(length);
			for (int i = 0; i + stride <= snapshot.length; i += stride) {
				if (snapshot[i + 6] == 0L) {
					continue;
				}
				long ax = snapshot[i];
				long ay = snapshot[i + 1];
				long az = snapshot[i + 2];
				long bx = snapshot[i + 3];
				long by = snapshot[i + 4];
				long bz = snapshot[i + 5];
				// 这一段必须正在朝 B 端走，反方向与横穿的轨道直接出局
				if (distanceSqr(to, bx, by, bz) >= distanceSqr(from, bx, by, bz)) {
					continue;
				}
				// A 在这段行车线上的投影
				double[] projection = project(from, to, ax, ay, az);
				if (projection == null || projection[1] > MATCH_RADIUS * MATCH_RADIUS) {
					continue;
				}
				// 投影处必须正在离开 A（否则是“到达 A”的另一个方向）
				if (distanceSqr(to, ax, ay, az) <= distanceSqr(from, ax, ay, az)) {
					continue;
				}
				double crossDistance = start + projection[0] * length;
				if (crossDistance <= progress + 0.1D) {
					// 已经越过入口：列车已在停车段内，不拦
					continue;
				}
				// 确认沿这条路继续走真的会经过 B 端（排除恰好路过 A 的横穿轨道）
				if (!verifyReachesB(path, k, projection[0], snapshot, stride, i, progress)) {
					continue;
				}
				return crossDistance - progress;
			}
		}
		return -1.0D;
	}

	/**
	 * 廉价预筛：判断这段轨道有没有可能贴近某条启用绑定的 A 端。
	 *
	 * <p>用端点距离做保守下界：段上任意点到 A 的距离 &ge; max(两端点距 A) - 弧长（三角不等式，
	 * 界取弧长所以弯轨也成立）。下界超过匹配半径即可整段排除，不必调 {@code getPosition}。</p>
	 */
	private static boolean endpointNearAnyA(PathData pathData, long[] snapshot, int stride, double length) {
		Position p1 = pathData.getOrderedPosition1();
		Position p2 = pathData.getOrderedPosition2();
		for (int i = 0; i + stride <= snapshot.length; i += stride) {
			if (snapshot[i + 6] == 0L) {
				continue;
			}
			double far1 = endpointDistance(p1, snapshot, i);
			double far2 = endpointDistance(p2, snapshot, i);
			if (Math.max(far1, far2) - length <= MATCH_RADIUS) {
				return true;
			}
		}
		return false;
	}

	private static double endpointDistance(Position position, long[] snapshot, int i) {
		double dx = position.getX() - snapshot[i];
		double dy = position.getY() - snapshot[i + 1];
		double dz = position.getZ() - snapshot[i + 2];
		return Math.sqrt(dx * dx + dy * dy + dz * dz);
	}

	/** 当前位置贴着某条启用绑定的 A 端时返回该绑定在快照里的下标，否则返回 -1。 */
	private static int nearActiveEntry(long[] snapshot, int stride, Vector here) {
		for (int i = 0; i + stride <= snapshot.length; i += stride) {
			if (snapshot[i + 6] == 0L) {
				continue;
			}
			if (distanceSqr(here, snapshot[i], snapshot[i + 1], snapshot[i + 2])
					<= MATCH_RADIUS * MATCH_RADIUS) {
				return i;
			}
		}
		return -1;
	}

	/**
	 * 沿路径从 {@code (k, t)} 处继续向前，确认真的会经过指定绑定（{@code bindingBase}）的 B 端。
	 *
	 * <p>作用是排除“恰好路过 A 但并不走这段停车轨”的列车（例如与停车轨共用节点的横穿方向）：
	 * 只有继续开下去会贴近 B 端的，才算真的在走 A→B。</p>
	 */
	private boolean verifyReachesB(ObjectImmutableList<PathData> path, int k, double t, long[] snapshot,
			int stride, int bindingBase, double progress) {
		long bx = snapshot[bindingBase + 3];
		long by = snapshot[bindingBase + 4];
		long bz = snapshot[bindingBase + 5];
		double limit = progress + B_VERIFY_LIMIT;
		for (int j = k; j < path.size(); j++) {
			PathData pathData = path.get(j);
			double start = pathData.getStartDistance();
			if (start > limit) {
				break;
			}
			double length = pathData.getRailLength();
			// 同 distanceToBoundEntry 的预筛：B 端不可能贴近这段就跳过，省两次弧线插值
			if (!endpointNearB(pathData, bx, by, bz, length)) {
				continue;
			}
			Vector from = pathData.getPosition(0.0D);
			Vector to = pathData.getPosition(length);
			double low = j == k ? t : 0.0D;
			double[] projection = project(from, to, bx, by, bz);
			if (projection != null && projection[0] >= low && projection[1] <= MATCH_RADIUS * MATCH_RADIUS) {
				return true;
			}
		}
		return false;
	}

	/** 廉价预筛：判断这段轨道有没有可能贴近给定的 B 端（三角不等式，界按弧长）。 */
	private static boolean endpointNearB(PathData pathData, double bx, double by, double bz, double length) {
		double d1 = distanceTo(pathData.getOrderedPosition1(), bx, by, bz);
		double d2 = distanceTo(pathData.getOrderedPosition2(), bx, by, bz);
		return Math.max(d1, d2) - length <= MATCH_RADIUS;
	}

	private static double distanceTo(Position position, double x, double y, double z) {
		double dx = position.getX() - x;
		double dy = position.getY() - y;
		double dz = position.getZ() - z;
		return Math.sqrt(dx * dx + dy * dy + dz * dz);
	}

	/** 把点 {@code (x,y,z)} 投影到 from→to 线段上，返回 [t, 距离²]；线段退化时返回 null。 */
	private static double[] project(Vector from, Vector to, double x, double y, double z) {
		double dx = to.x() - from.x();
		double dy = to.y() - from.y();
		double dz = to.z() - from.z();
		double lengthSqr = dx * dx + dy * dy + dz * dz;
		if (lengthSqr < 1.0E-9D) {
			return null;
		}
		double t = ((x - from.x()) * dx + (y - from.y()) * dy + (z - from.z()) * dz) / lengthSqr;
		t = clamp(t, 0.0D, 1.0D);
		double cx = from.x() + dx * t;
		double cy = from.y() + dy * t;
		double cz = from.z() + dz * t;
		double distance = (cx - x) * (cx - x) + (cy - y) * (cy - y) + (cz - z) * (cz - z);
		return new double[] { t, distance };
	}

	private static double distanceSqr(Vector vector, double x, double y, double z) {
		double dx = vector.x() - x;
		double dy = vector.y() - y;
		double dz = vector.z() - z;
		return dx * dx + dy * dy + dz * dz;
	}

	private static double clamp(double value, double min, double max) {
		return value < min ? min : Math.min(value, max);
	}

	/**
	 * 两级诊断（只进日志，不进聊天栏）：
	 * <ul>
	 * <li>贴近级别——列车当前位置距任一启用绑定的 A/B 端 ≤128 格时，深挖：打印本车位置、
	 * 所在段起终点，以及前方所有“投影距 A/B ≤12 格”的段和每一步判定的通过情况；</li>
	 * <li>抽样级别——不贴近时每 15 秒抽一辆车，打印位置与所在段起终点。</li>
	 * </ul>
	 * 贴近级别若在红灯期间一条都没打出来，就说明红灯期间确实没有列车经过绑定段附近；
	 * 打出来了则能直接看出是坐标偏、方向反还是链条验证没过。
	 */
	private void diagnose(ObjectImmutableList<PathData> path, int index, double progress, long[] snapshot,
			int stride) {
		long now = System.currentTimeMillis();
		if (now - lastLog < 5000L) {
			return;
		}
		// 本车世界坐标：取所在段的行车位置
		int safeIndex = Math.max(0, Math.min(index, path.size() - 1));
		PathData current = path.get(safeIndex);
		double within = clamp(progress - current.getStartDistance(), 0.0D, current.getRailLength());
		Vector here = current.getPosition(within);
		Vector curFrom = current.getPosition(0.0D);
		Vector curTo = current.getPosition(current.getRailLength());
		// 找最近的启用绑定端点
		double nearest = Double.MAX_VALUE;
		for (int i = 0; i + stride <= snapshot.length; i += stride) {
			if (snapshot[i + 6] == 0L) {
				continue;
			}
			nearest = Math.min(nearest,
					Math.min(distanceSqr(here, snapshot[i], snapshot[i + 1], snapshot[i + 2]),
							distanceSqr(here, snapshot[i + 3], snapshot[i + 4], snapshot[i + 5])));
		}
		if (nearest == Double.MAX_VALUE) {
			return;
		}
		boolean near = nearest <= 128.0D * 128.0D;
		if (near) {
			lastLog = now;
			StringBuilder detail = new StringBuilder();
			// 前方所有贴近 A 或 B 的段，逐项说明每步判定
			for (int k = Math.max(0, index); k < path.size(); k++) {
				PathData pathData = path.get(k);
				double start = pathData.getStartDistance();
				if (start - progress > MAX_LOOKAHEAD) {
					break;
				}
				double length = pathData.getRailLength();
				Vector from = pathData.getPosition(0.0D);
				Vector to = pathData.getPosition(length);
				for (int i = 0; i + stride <= snapshot.length; i += stride) {
					if (snapshot[i + 6] == 0L) {
						continue;
					}
					long ax = snapshot[i];
					long ay = snapshot[i + 1];
					long az = snapshot[i + 2];
					long bx = snapshot[i + 3];
					long by = snapshot[i + 4];
					long bz = snapshot[i + 5];
					double[] toA = project(from, to, ax, ay, az);
					double[] toB = project(from, to, bx, by, bz);
					boolean aHit = toA != null && toA[1] <= 12.0D * 12.0D;
					boolean bHit = toB != null && toB[1] <= 12.0D * 12.0D;
					if (!aHit && !bHit) {
						continue;
					}
					boolean towardB = distanceSqr(to, bx, by, bz) < distanceSqr(from, bx, by, bz);
					boolean leavingA = toA == null || distanceSqr(to, ax, ay, az) > distanceSqr(from, ax, ay, az);
					double crossDistance = toA == null ? -1.0D : start + toA[0] * length;
					boolean ahead = crossDistance > progress + 0.1D;
					detail.append(String.format(
							"段[%d] 起点[%.0f,%.0f,%.0f@%.0f] 终点[%.0f,%.0f,%.0f] 朝B=%s 离A=%s 穿越点在前方=%s 穿越距离=%.0f；",
							k, from.x(), from.y(), from.z(), start, to.x(), to.y(), to.z(), towardB, leavingA,
							ahead, crossDistance));
				}
			}
			MzycTransit.LOGGER.info("停车绑定贴近诊断：本车[{}, {}, {}] 进度{} 所在段起点[{}, {}, {}] 终点[{}, {}, {}] {}",
					Math.round(here.x()), Math.round(here.y()), Math.round(here.z()),
					String.format("%.0f", progress), Math.round(curFrom.x()), Math.round(curFrom.y()),
					Math.round(curFrom.z()), Math.round(curTo.x()), Math.round(curTo.y()), Math.round(curTo.z()),
					detail.length() == 0 ? "前方600格内没有贴近A/B的段" : detail);
		} else if (now - lastSampleLog > 15000L) {
			lastSampleLog = now;
			MzycTransit.LOGGER.info("停车绑定抽样：本车[{}, {}, {}] 进度{} 所在段起点[{}, {}, {}] 终点[{}, {}, {}]",
					Math.round(here.x()), Math.round(here.y()), Math.round(here.z()),
					String.format("%.0f", progress), Math.round(curFrom.x()), Math.round(curFrom.y()),
					Math.round(curFrom.z()), Math.round(curTo.x()), Math.round(curTo.y()), Math.round(curTo.z()));
		}
	}
}
