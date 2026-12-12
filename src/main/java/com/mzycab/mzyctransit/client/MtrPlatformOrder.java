package com.mzycab.mzyctransit.client;

import com.mzycab.mzyctransit.traffic.CustomPhaseJunction;
import mtr.client.ClientData;
import mtr.data.Platform;
import mtr.data.Route;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 路口 / 避让区间列表的“按 MTR 站台顺序”排序器（MTR 3.2.2 版）。
 *
 * <p><b>这一类是唯一碰 MTR 类型的排序入口</b>：调用方（{@code CustomPhaseDashboardScreen}）
 * 先判断 MTR 是否加载、再用 {@code try/catch (Throwable)} 包住调用，所以没装 MTR 时这个类
 * 根本不会被加载，模组照样启动；装了 MTR 但 API 变了的时候也只会“不排序”，不会影响界面。</p>
 *
 * <p><b>MTR 3.2.2 与 4.x 的区别：</b>3.2.2 的客户端数据直接放在
 * {@link ClientData} 的静态集合里（{@code PLATFORMS / ROUTES / STATIONS}），站台是
 * {@code SavedRailBase}，中心格用 {@link Platform#getMidPos()}；线路里只存了站台 id
 * （{@code Route#platformIds} 的 {@code RoutePlatform.platformId}），没有 4.x 那层
 * {@code RoutePlatformData}，也拿不到“站台所属站名”，所以排序键少了站名那一项。</p>
 *
 * <p>排序键：线路（线路名 + id 排出的稳定序号）→ 线路内第几站 → 站台号 → 与站台的距离 → 名字。</p>
 *
 * <p>对外只暴露 {@link Comparator} 与一个指纹，不把任何 MTR 类型泄给通用代码——这是本模组
 * “不依赖 MTR 启动 + 可与 MTR 共存”的前提。</p>
 */
final class MtrPlatformOrder {
	/** 站台中点离矩形不超过这么多格，就算这个矩形的“锚点站台”（路口常常画在站台旁边一点）。 */
	private static final double MATCH_MARGIN = 16.0D;

	private MtrPlatformOrder() {
	}

	/**
	 * 取路口比较器；没有 MTR 的客户端数据（没连服务器、还在同步、或者服务端没装 MTR）时返回
	 * {@code null}，调用方按原始顺序显示即可。
	 */
	static Comparator<CustomPhaseJunction> comparator() {
		final List<Platform> platforms = platforms();
		if (platforms.isEmpty()) {
			return null;
		}
		final Map<Long, long[]> routeRanks = routeRanks();
		final Map<Integer, SortKey> cache = new HashMap<>();
		return (left, right) -> {
			if (left.id() == right.id()) {
				return 0;
			}
			final int result = sortKey(cache, platforms, routeRanks, Rect.of(left))
					.compareTo(sortKey(cache, platforms, routeRanks, Rect.of(right)));
			return result != 0 ? result : Integer.compare(left.id(), right.id());
		};
	}

	/**
	 * 避让区间的显示顺序 —— 与路口列表同一套键，各建各的缓存，id 不会互相干扰。
	 */
	static Comparator<CustomPhaseJunction.AvoidZone> zoneComparator() {
		final List<Platform> platforms = platforms();
		if (platforms.isEmpty()) {
			return null;
		}
		final Map<Long, long[]> routeRanks = routeRanks();
		final Map<Integer, SortKey> cache = new HashMap<>();
		return (left, right) -> {
			if (left.id() == right.id()) {
				return 0;
			}
			final int result = sortKey(cache, platforms, routeRanks, Rect.of(left))
					.compareTo(sortKey(cache, platforms, routeRanks, Rect.of(right)));
			return result != 0 ? result : Integer.compare(left.id(), right.id());
		};
	}

	/**
	 * 站台表的“指纹”：站台数、线路数、每条线路的站数与线路名。
	 *
	 * <p>客户端的 MTR 数据是异步同步过来的，界面打开时可能还没到；拿这个指纹一比就知道
	 * 要不要重排列表。只读几个 size，每帧调一次也很便宜。</p>
	 */
	static long signature() {
		try {
			final List<Platform> platforms = platforms();
			if (platforms.isEmpty()) {
				return 0L;
			}
			long hash = 1469598103934665603L;
			hash = (hash ^ platforms.size()) * 1099511628211L;
			for (Platform platform : platforms) {
				hash = (hash ^ platform.id) * 1099511628211L;
			}
			final List<Route> routes = new ArrayList<>(ClientData.ROUTES);
			hash = (hash ^ routes.size()) * 1099511628211L;
			for (Route route : routes) {
				hash = (hash ^ (route.platformIds == null ? 0 : route.platformIds.size()))
						* 1099511628211L;
				hash = (hash ^ (route.name == null ? 0 : route.name.hashCode())) * 1099511628211L;
			}
			return hash;
		} catch (Throwable ignored) {
			return 0L;
		}
	}

	/** 客户端能看到的站台快照（拿不到就是空表）。 */
	private static List<Platform> platforms() {
		try {
			final List<Platform> platforms = new ArrayList<>(ClientData.PLATFORMS);
			// 固定顺序：Set 的迭代顺序不稳定，排序结果才有确定性
			platforms.sort(Comparator.comparingLong(platform -> platform.id));
			return platforms;
		} catch (Throwable ignored) {
			return new ArrayList<>();
		}
	}

	/** 站台 id → {线路序号, 线路内下标}；同一站台被多条线路经过时认第一条（按线路名排）。 */
	private static Map<Long, long[]> routeRanks() {
		final Map<Long, long[]> ranks = new HashMap<>();
		final List<Route> routes = new ArrayList<>(ClientData.ROUTES);
		routes.sort(Comparator.comparing((Route route) -> route.name == null ? "" : route.name)
				.thenComparingLong(route -> route.id));
		for (int routeIndex = 0; routeIndex < routes.size(); routeIndex++) {
			final Route route = routes.get(routeIndex);
			if (route.platformIds == null) {
				continue;
			}
			for (int index = 0; index < route.platformIds.size(); index++) {
				final Route.RoutePlatform entry = route.platformIds.get(index);
				if (entry == null) {
					continue;
				}
				final long[] existing = ranks.get(entry.platformId);
				if (existing == null || routeIndex < existing[0]) {
					ranks.put(entry.platformId, new long[] { routeIndex, index });
				}
			}
		}
		return ranks;
	}

	private static SortKey sortKey(Map<Integer, SortKey> cache, List<Platform> platforms,
			Map<Long, long[]> routeRanks, Rect rect) {
		final SortKey cached = cache.get(rect.id());
		if (cached != null) {
			return cached;
		}
		final Platform anchor = anchorOf(platforms, rect);
		final SortKey key;
		if (anchor == null) {
			// 没有站台可挂：排到所有有站台的之后，内部按名字自然序
			key = new SortKey(Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MAX_VALUE, Double.MAX_VALUE,
					rect.name());
		} else {
			final long[] rank = routeRanks.get(anchor.id);
			key = new SortKey(rank == null ? Integer.MAX_VALUE - 1 : (int) rank[0],
					rank == null ? Integer.MAX_VALUE - 1 : (int) rank[1],
					platformNumber(anchor.name), distanceTo(anchor, rect), rect.name());
		}
		cache.put(rect.id(), key);
		return key;
	}

	/** 找一个矩形该挂在哪座站台下：矩形内命中优先，其次是矩形外扩范围内最近的。 */
	private static Platform anchorOf(List<Platform> platforms, Rect rect) {
		Platform inside = null;
		Platform nearby = null;
		double bestInside = Double.MAX_VALUE;
		double bestNearby = Double.MAX_VALUE;
		for (Platform platform : platforms) {
			final net.minecraft.core.BlockPos mid = midPos(platform);
			if (mid == null) {
				continue;
			}
			final double distance = distanceTo(platform, rect);
			if (distance == Double.MAX_VALUE) {
				continue;
			}
			if (rect.contains(mid.getX(), mid.getZ())) {
				if (distance < bestInside) {
					inside = platform;
					bestInside = distance;
				}
			} else if (distance <= MATCH_MARGIN && distance < bestNearby) {
				nearby = platform;
				bestNearby = distance;
			}
		}
		return inside != null ? inside : nearby;
	}

	private static net.minecraft.core.BlockPos midPos(Platform platform) {
		try {
			return platform.getMidPos();
		} catch (Throwable ignored) {
			return null;
		}
	}

	/** 站台中点到矩形的距离（点在矩形内为 0，取不到坐标则返回 {@link Double#MAX_VALUE}）。 */
	private static double distanceTo(Platform platform, Rect rect) {
		final net.minecraft.core.BlockPos mid = midPos(platform);
		if (mid == null) {
			return Double.MAX_VALUE;
		}
		final double dx = Math.max(0.0D, Math.max(rect.minX() - mid.getX(), mid.getX() - rect.maxX() - 1.0D));
		final double dz = Math.max(0.0D, Math.max(rect.minZ() - mid.getZ(), mid.getZ() - rect.maxZ() - 1.0D));
		return Math.sqrt(dx * dx + dz * dz);
	}

	/** 站台号（MTR 的站台名就是 "1"、"2" 这种编号）；解析不出来的排到有编号的后面。 */
	private static int platformNumber(String name) {
		if (name == null) {
			return Integer.MAX_VALUE;
		}
		try {
			return Integer.parseInt(name.trim());
		} catch (NumberFormatException ignored) {
			return Integer.MAX_VALUE;
		}
	}

	/**
	 * 名字的自然序比较：把连续数字当成一个数来比，于是“路口2”排在“路口10”前面，
	 * 而不是字典序那种“路口10”在前。
	 */
	private static int naturalCompare(String left, String right) {
		final String a = left == null ? "" : left;
		final String b = right == null ? "" : right;
		int i = 0;
		int j = 0;
		while (i < a.length() && j < b.length()) {
			final char ca = a.charAt(i);
			final char cb = b.charAt(j);
			if (Character.isDigit(ca) && Character.isDigit(cb)) {
				int endA = i;
				while (endA < a.length() && Character.isDigit(a.charAt(endA))) {
					endA++;
				}
				int endB = j;
				while (endB < b.length() && Character.isDigit(b.charAt(endB))) {
					endB++;
				}
				final String numA = trimLeadingZeros(a.substring(i, endA));
				final String numB = trimLeadingZeros(b.substring(j, endB));
				if (numA.length() != numB.length()) {
					return Integer.compare(numA.length(), numB.length());
				}
				final int digits = numA.compareTo(numB);
				if (digits != 0) {
					return digits;
				}
				i = endA;
				j = endB;
			} else {
				if (ca != cb) {
					return Character.compare(ca, cb);
				}
				i++;
				j++;
			}
		}
		return Integer.compare(a.length() - i, b.length() - j);
	}

	private static String trimLeadingZeros(String digits) {
		int start = 0;
		while (start < digits.length() - 1 && digits.charAt(start) == '0') {
			start++;
		}
		return digits.substring(start);
	}

	/** 排序用的矩形：路口与避让区间共用（只读坐标与名字）。 */
	private record Rect(int id, String name, int minX, int minZ, int maxX, int maxZ) {

		static Rect of(CustomPhaseJunction junction) {
			return new Rect(junction.id(), junction.name(), junction.minX(), junction.minZ(), junction.maxX(),
					junction.maxZ());
		}

		static Rect of(CustomPhaseJunction.AvoidZone zone) {
			return new Rect(zone.id(), zone.name(), zone.minX(), zone.minZ(), zone.maxX(), zone.maxZ());
		}

		boolean contains(int x, int z) {
			return x >= this.minX && x <= this.maxX && z >= this.minZ && z <= this.maxZ;
		}
	}

	/** 一个矩形的排序键，逐项比较：线路 → 线路内第几站 → 站台号 → 与站台的距离 → 名字。 */
	private record SortKey(int routeOrder, int indexInRoute, int platformNumber, double distance, String name)
			implements Comparable<SortKey> {

		@Override
		public int compareTo(SortKey other) {
			int result = Integer.compare(this.routeOrder, other.routeOrder);
			if (result != 0) {
				return result;
			}
			result = Integer.compare(this.indexInRoute, other.indexInRoute);
			if (result != 0) {
				return result;
			}
			result = Integer.compare(this.platformNumber, other.platformNumber);
			if (result != 0) {
				return result;
			}
			result = Double.compare(this.distance, other.distance);
			if (result != 0) {
				return result;
			}
			return naturalCompare(this.name, other.name);
		}
	}
}
