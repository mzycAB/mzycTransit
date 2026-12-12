package com.mzycab.mzyctransit.mtr;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * 隔壁 {@code mzycBetterMTR} 的「半砖轨道节点」适配。
 *
 * <p>半砖节点是放在半砖<b>上方那一格</b>的 {@code BlockNode} 子类：方块数据、MTR 核心里的节点坐标
 * 都不变，只有渲染与取位的高度整体下沉 0.5 格（MBM 自己注入 MTR 的 {@code RailMath#getPositionY}）。
 * 所以本模组的红绿灯区间 / 避让区间要和它对齐，只需要做两件事：</p>
 *
 * <ol>
 *   <li><b>认得出它是节点</b>：本模组原来按注册名 {@code mtr:rail} / {@code mtr:rail_node} 判节点，
 *       半砖节点是 {@code mtrslab:slab_node}（MTR 4）/ {@code mtrslab:slab_node3}（MTR 3），
 *       不加进来就连点都点不上；</li>
 *   <li><b>自己画的线跟着下沉</b>：灯 → 节点的连线、没有 MTR 数据时的两点直线，端点是按
 *       「方块中心 + 固定高度」算的，半砖节点要再减 0.5 格，否则线飘在轨道上方半格。</li>
 * </ol>
 *
 * <p>判定只按注册名，不加载 MBM 的任何类：本模组对 MBM 是「装了就用、没装不影响」，
 * 也不会因为 MBM 不在而抛 {@code NoClassDefFoundError}。旧模组 {@code mtrSlabNode} 用的
 * 是同一个方块 ID，同样能识别。</p>
 *
 * <p>偏移规则与 MBM 完全一致：节点方块下面是「顶面在 y+0.25～y+0.75 之间」的半格高面
 * （半砖、台阶下半等）才下沉 0.5 格；下面是一整块方块或空气就保持原高度，不会出现
 * 线被埋进方块里。</p>
 */
public final class SlabNodeSupport {

	/** MTR 4 的半砖节点方块 ID。 */
	public static final String SLAB_NODE_ID = "mtrslab:slab_node";

	/** MTR 3 的半砖节点方块 ID（MTR 3 的连通态用模型画，只能另开一个 ID）。 */
	public static final String SLAB_NODE3_ID = "mtrslab:slab_node3";

	/** 压在半砖上的节点，高度相对方块坐标下沉的量。 */
	public static final double SLAB_OFFSET = -0.5D;

	private SlabNodeSupport() {
	}

	/** 这个注册名是不是半砖节点（两个大版本都算）。 */
	public static boolean isSlabNodeId(String id) {
		return SLAB_NODE_ID.equals(id) || SLAB_NODE3_ID.equals(id);
	}

	/** 这个方块是不是半砖节点。 */
	public static boolean isSlabNode(Block block) {
		if (block == null) {
			return false;
		}
		try {
			final ResourceLocation id = BuiltInRegistries.BLOCK.getKey(block);
			return id != null && isSlabNodeId(id.toString());
		} catch (Throwable ignored) {
			return false;
		}
	}

	/** 这个方块状态是不是半砖节点。 */
	public static boolean isSlabNode(BlockState state) {
		return state != null && isSlabNode(state.getBlock());
	}

	/**
	 * 某个节点方块对应的竖向偏移：它是半砖节点、且下面真的是半格高的面就返回 -0.5，否则 0。
	 *
	 * @param level   节点所在世界（客户端渲染用；服务端不需要算这个）
	 * @param nodePos 节点方块的坐标
	 */
	public static double offsetAt(Level level, BlockPos nodePos) {
		if (level == null || nodePos == null || !level.isLoaded(nodePos)) {
			return 0.0D;
		}
		if (!isSlabNode(level.getBlockState(nodePos))) {
			return 0.0D;
		}
		final BlockPos belowPos = nodePos.below();
		if (!level.isLoaded(belowPos)) {
			return 0.0D;
		}
		final VoxelShape shape = level.getBlockState(belowPos).getShape(level, belowPos);
		if (shape.isEmpty()) {
			return 0.0D;
		}
		final double top = shape.max(Direction.Axis.Y);
		return top > 0.25D && top < 0.75D ? SLAB_OFFSET : 0.0D;
	}

	/** {@link #offsetAt} 的 float 版本，给画线用。 */
	public static float offsetAtF(Level level, BlockPos nodePos) {
		return (float) offsetAt(level, nodePos);
	}
}
