package com.mzycab.mzyctransit.mtr;

import net.minecraft.core.BlockPos;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;

/**
 * 一条“红绿灯阻塞区间”绑定：MTR 用彩色信号连接器在节点 A 与节点 B 之间拉出的那段闭塞区间，
 * 加上分别绑在两端节点上的红绿灯。
 *
 * <p><b>方向：</b>A→B 就是玩家第一次右键的节点 → 第二次右键的节点，列车从 A 端驶入这段轨道；
 * 灯红/黄时列车停在 A 端之前，绿灯放行。反向列车（B→A）不受这条绑定影响。</p>
 *
 * <p><b>多灯：</b>两端各自记一份灯表。只有“两端都绑了同一盏灯”的那盏灯才管这段区间，
 * 也就是两端的交集：</p>
 * <ul>
 *   <li>A、B 都绑灯 a → 灯 a 说了算；</li>
 *   <li>A 绑 a、B 绑 b → 交集为空，两盏灯都不管；</li>
 *   <li>A、B 都绑 a 和 b → 任一盏绿灯即可通行。</li>
 * </ul>
 *
 * @param nodeA     区间起点节点（列车从这一端驶入）
 * @param nodeB     区间终点节点
 * @param dimension 所在维度 id（如 {@code minecraft:overworld}）
 * @param lightsA   绑在 A 端节点上的红绿灯
 * @param lightsB   绑在 B 端节点上的红绿灯
 * @param color     这段闭塞区间的颜色（RGB，取自拉区间时手持的彩色信号连接器；0 表示未知）
 * @param phase     当前灯色汇总（{@link #PHASE_OFF} 等，由服务端每 tick 刷新，不写盘）
 * @param active    当前是否应当拦车（红/黄，由服务端每 tick 刷新，不写盘）
 */
public record StopLink(BlockPos nodeA, BlockPos nodeB, String dimension,
		List<BlockPos> lightsA, List<BlockPos> lightsB, int color, int phase, boolean active) {

	/** 两端都没有可用灯（灯被拆掉、关机，或本来就只有一端绑定）。 */
	public static final int PHASE_OFF = 0;
	/** 任一盏灯绿灯：放行。 */
	public static final int PHASE_GREEN = 1;
	/** 没有绿灯、也没有红灯，只剩黄灯：拦车。 */
	public static final int PHASE_YELLOW = 2;
	/** 没有绿灯、有红灯：拦车。 */
	public static final int PHASE_RED = 3;

	public StopLink {
		lightsA = List.copyOf(lightsA);
		lightsB = List.copyOf(lightsB);
	}

	public StopLink withState(int newPhase, boolean newActive) {
		return new StopLink(nodeA, nodeB, dimension, lightsA, lightsB, color, newPhase, newActive);
	}

	/** 两端都绑了的灯才算数（交集）。 */
	public List<BlockPos> effectiveLights() {
		if (lightsA.isEmpty() || lightsB.isEmpty()) {
			return List.of();
		}
		List<BlockPos> shared = new ArrayList<>(Math.min(lightsA.size(), lightsB.size()));
		for (BlockPos light : lightsA) {
			if (lightsB.contains(light)) {
				shared.add(light);
			}
		}
		return shared;
	}

	/** 新绑一盏灯：两端同时记上（这是四连点的语义）。 */
	public StopLink withLightAdded(BlockPos light, int newColor) {
		return new StopLink(nodeA, nodeB, dimension, plus(lightsA, light), plus(lightsB, light),
				color == 0 ? newColor : color, phase, active);
	}

	/**
	 * 用阻塞区间删除器删掉“某一端节点 ↔ 这盏灯”这一条连线：只动这一端，
	 * 另一端（包括同一盏灯在另一端的连线）原样保留。
	 */
	public StopLink withoutLightAt(BlockPos node, BlockPos light) {
		if (node.equals(nodeA)) {
			return new StopLink(nodeA, nodeB, dimension, minus(lightsA, light), lightsB, color, phase, active);
		}
		if (node.equals(nodeB)) {
			return new StopLink(nodeA, nodeB, dimension, lightsA, minus(lightsB, light), color, phase, active);
		}
		return this;
	}

	/** 两端一盏灯都不剩时，这条绑定就没有意义了（区间退回普通阻塞区间）。 */
	public boolean hasAnyLight() {
		return !lightsA.isEmpty() || !lightsB.isEmpty();
	}

	public boolean usesNode(BlockPos pos) {
		return nodeA.equals(pos) || nodeB.equals(pos);
	}

	public boolean usesLight(BlockPos pos) {
		return lightsA.contains(pos) || lightsB.contains(pos);
	}

	private static List<BlockPos> plus(List<BlockPos> source, BlockPos light) {
		LinkedHashSet<BlockPos> set = new LinkedHashSet<>(source);
		set.add(light);
		return new ArrayList<>(set);
	}

	private static List<BlockPos> minus(List<BlockPos> source, BlockPos light) {
		List<BlockPos> result = new ArrayList<>(source.size());
		for (BlockPos pos : source) {
			if (!pos.equals(light)) {
				result.add(pos);
			}
		}
		return result;
	}
}
