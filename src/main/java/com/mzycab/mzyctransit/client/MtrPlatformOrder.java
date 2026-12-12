package com.mzycab.mzyctransit.client;

import com.mzycab.mzyctransit.traffic.CustomPhaseJunction;
import org.mtr.core.data.Data;
import org.mtr.core.data.Platform;
import org.mtr.core.data.Position;
import org.mtr.core.data.Route;
import org.mtr.core.data.RoutePlatformData;
import org.mtr.mod.client.MinecraftClientData;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 路口列表的“按 MTR 站台顺序”排序器。
 *
 * <p><b>这一类是唯一碰 MTR 类型的排序入口</b>：调用方（{@code CustomPhaseDashboardScreen}）
 * 先判断 MTR 是否加载、再用 {@code try/catch (Throwable)} 包住调用，所以没装 MTR 时这个类
 * 根本不会被加载，模组照样启动；装了 MTR 但 API 变了的时候也只会“不排序”，不会影响界面。</p>
 *
 * <p>排序键照 MTR 自己认的顺序来：先看站台属于哪条线路（线路名 + id 排出的稳定序号），
 * 再看站台在这条线路里的第几站（{@link Route#getRoutePlatforms()} 的下标），然后依次是
 * 站名、站台号、与站台的距离。线路缓存还没写回来时（客户端只拿到了站台号），就退化成
 * “站名 → 站台号 → 距离”，依然是一条看得懂的站台顺序。</p>
 *
 * <p>路口与站台的对应关系：站台中点落在路口矩形里算直接命中；否则矩形外扩
 * {@link #MATCH_MARGIN} 格内最近的站台。实在挂不上站台的路口排到有站台的之后，
 * 内部按路口名自然序（和 MTR 仪表板“按名字排”的观感一致），不再按创建顺序。</p>
 *
 * <p>对外只暴露 {@link Comparator}，不把任何 MTR 类型泄给通用代码——这是本模组
 * “不依赖 MTR 启动 + 可与 MTR 共存”的前提。</p>
 */
final class MtrPlatformOrder {
	/** 站台中点离路口矩形不超过这么多格，就算这个路口的“锚点站台”（路口常常画在站台旁边一点）。 */
	private static final double MATCH_MARGIN = 16.0D;

	private MtrPlatformOrder() {
	}

	/**
	 * 取比较器；没有 MTR 的客户端数据（没连服务器、还在同步、或者服务端没装 MTR）时返回 {@code null}，
	 * 调用方按原始顺序显示即可。
	 */
	static Comparator<CustomPhaseJunction> comparator() {
		final Data data = clientData();
		if (data == null || data.platforms == null || data.platforms.isEmpty()) {
			return null;
		}
		final Map<Long, long[]> routeRanks = routeRanks(data);
		final List<Platform> platforms = new ArrayList<>(data.platforms);
		// 每条只算一次键：列表排序会反复比较同一对元素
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
	 * 避让区间（也是一个矩形，只是不挂在路口上）的显示顺序 —— 与路口列表**同一套键**：
	 * 先看框挂在哪座站台下（框内有站台中点优先，其次外扩范围内最近），再按线路 → 站序 → 站名 →
	 * 站台号 → 距离 → 名字自然序。没有站台可挂的排到最后。
	 *
	 * <p>与路口排序器完全独立：各建各的缓存，所以路口 id 与区间 id 不会互相干扰。</p>
	 */
	static Comparator<CustomPhaseJunction.AvoidZone> zoneComparator() {
		final Data data = clientData();
		if (data == null || data.platforms == null || data.platforms.isEmpty()) {
			return null;
		}
		final Map<Long, long[]> routeRanks = routeRanks(data);
		final List<Platform> platforms = new ArrayList<>(data.platforms);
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
	 * 站台表的“指纹”：站台数、线路数、每条线路的站数。
	 *
	 * <p>客户端的 MTR 数据是异步同步过来的，界面打开时可能还没到；拿这个指纹一比就知道
	 * 要不要重排列表。只读几个 size，每帧调一次也很便宜。</p>
	 */
	static long signature() {
		final Data data = clientData();
		if (data == null) {
			return 0L;
		}
		long hash = 1469598103934665603L;
		hash = (hash ^ data.platforms.size()) * 1099511628211L;
		hash = (hash ^ data.routes.size()) * 1099511628211L;
		for (Platform platform : data.platforms) {
			hash = (hash ^ platform.getId()) * 1099511628211L;
		}
		for (Route route : data.routes) {
			final var routePlatforms = route.getRoutePlatforms();
			hash = (hash ^ (routePlatforms == null ? 0 : routePlatforms.size())) * 1099511628211L;
			hash = (hash ^ (route.getName() == null ? 0 : route.getName().hashCode())) * 1099511628211L;
		}
		return hash;
	}

	/**
	 * 客户端的两份 MTR 数据里挑一份能用的（路口排序与地图上的车站叠层共用这一个入口）。
	 *
	 * <p>{@link MinecraftClientData#getInstance()} 是常驻的那份：进服时服务端就推了一份，
	 * 之后每 0.5 秒的附近数据请求、以及任何数据更新包都往它里面写，所以玩家正常游玩时它一定有站台。
	 * {@link MinecraftClientData#getDashboardInstance()} 只有 MTR 发“更新包”时才会被写，
	 * 玩家没编辑过 MTR 数据时它是空的——之前排序不生效、地图上车站画不出来，都是读错了这一份。</p>
	 */
	static Data clientData() {
		final Data main = MinecraftClientData.getInstance();
		if (hasPlatforms(main)) {
			return main;
		}
		final Data dashboard = MinecraftClientData.getDashboardInstance();
		return hasPlatforms(dashboard) ? dashboard : main != null ? main : dashboard;
	}

	private static boolean hasPlatforms(Data data) {
		return data != null && data.platforms != null && !data.platforms.isEmpty();
	}

	/** 站台 id → {线路序号, 线路内下标}；同一站台被多条线路经过时认第一条（按线路名排）。 */
	private static Map<Long, long[]> routeRanks(Data data) {
		final List<Route> routes = new ArrayList<>(data.routes);
		routes.sort(Comparator.comparing((Route route) -> route.getName() == null ? "" : route.getName())
				.thenComparingLong(Route::getId));
		final Map<Long, long[]> ranks = new HashMap<>();
		for (int routeIndex = 0; routeIndex < routes.size(); routeIndex++) {
			final var routePlatforms = routes.get(routeIndex).getRoutePlatforms();
			if (routePlatforms == null) {
				continue;
			}
			for (int index = 0; index < routePlatforms.size(); index++) {
				final RoutePlatformData entry = routePlatforms.get(index);
				final Platform platform = entry == null ? null : entry.getPlatform();
				if (platform == null) {
					// 线路里只存了 id、缓存还没写回来的那种，跳过即可
					continue;
				}
				ranks.putIfAbsent(platform.getId(), new long[] { routeIndex, index });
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
			// 没有站台可挂：排到所有有站台的前面之后，内部按名字自然序
			key = new SortKey(Integer.MAX_VALUE, Integer.MAX_VALUE, "", Integer.MAX_VALUE, Double.MAX_VALUE,
					rect.name());
		} else {
			final long[] rank = routeRanks.get(anchor.getId());
			key = new SortKey(rank == null ? Integer.MAX_VALUE - 1 : (int) rank[0],
					rank == null ? Integer.MAX_VALUE - 1 : (int) rank[1],
					stationNameOf(anchor), platformNumber(anchor.getName()), distanceTo(anchor, rect),
					rect.name());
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
			final Position mid = platform.getMidPosition();
			if (mid == null) {
				continue;
			}
			final int x = (int) mid.getX();
			final int z = (int) mid.getZ();
			final double distance = distanceTo(platform, rect);
			if (distance == Double.MAX_VALUE) {
				continue;
			}
			if (rect.contains(x, z)) {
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

	/** 站台中点到矩形的距离（点在矩形内为 0，取不到坐标则返回 {@link Double#MAX_VALUE}）。 */
	private static double distanceTo(Platform platform, Rect rect) {
		final Position mid = platform.getMidPosition();
		if (mid == null) {
			return Double.MAX_VALUE;
		}
		final double dx = Math.max(0.0D, Math.max(rect.minX() - mid.getX(), mid.getX() - rect.maxX() - 1.0D));
		final double dz = Math.max(0.0D, Math.max(rect.minZ() - mid.getZ(), mid.getZ() - rect.maxZ() - 1.0D));
		return Math.sqrt(dx * dx + dz * dz);
	}

	/** 站台所属站名；拿不到就给空串（和“没有站点归属”的站台一起排）。 */
	private static String stationNameOf(Platform platform) {
		try {
			final String name = platform.getStationName();
			return name == null ? "" : name;
		} catch (Throwable ignored) {
			return "";
		}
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
	 * 而不是字典序那种“路口10”在前。MTR 仪表板按名字排列表，这里保持同样的观感。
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

	/**
	 * 排序用的矩形：路口与避让区间共用（只读坐标与名字）。
	 *
	 * <p>路口用 {@code contains(x,z)}（MTR 的矩形含两端）与区间完全一致，所以同一个排序键算法
	 * 两边都能直接用。</p>
	 */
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

	/**
	 * 一个路口的排序键，逐项比较：线路 → 线路内第几站 → 站名 → 站台号 → 与站台的距离 → 路口名。
	 */
	private record SortKey(int routeOrder, int indexInRoute, String stationName, int platformNumber, double distance,
			String name) implements Comparable<SortKey> {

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
			result = naturalCompare(this.stationName, other.stationName);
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
