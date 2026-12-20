package com.mzycab.mzyctransit.item;

import com.mzycab.mzyctransit.MzycTransit;
import com.mzycab.mzyctransit.block.ConcreteFrameBlock;
import com.mzycab.mzyctransit.block.ConcreteSheetBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.Set;

/**
 * 混凝土片边框生成器（细边框 2px / 粗边框 8px）：右键任意一块混凝土片，
 * 自动找出与它连通的同一朝向整片片墙，沿着整片整体的实际外轮廓铺一圈边框。
 *
 * <p>轮廓按连通的片墙形状走（不再只看包围矩形）：直边铺对应方向的边条，
 * 外凸转角铺 2×2 / 8×8 角块，内凹转角铺 L 形的内转角块（横竖两条拼起来）。
 * 粗、细边框共用这一套流程，只是取不同的方块表。</p>
 *
 * <p>已有的方块不会被覆盖（目标格不能替换就跳过）。</p>
 */
public class ConcreteFrameGeneratorItem extends Item {
	/** 沿片墙平面切向与上下四个方向扩展，找连通片。 */
	private static final Direction[] SPREAD_DIRECTIONS = {
			Direction.UP, Direction.DOWN, Direction.NORTH, Direction.SOUTH,
			Direction.EAST, Direction.WEST
	};

	private final boolean thick;

	public ConcreteFrameGeneratorItem(Properties properties) {
		this(properties, false);
	}

	/**
	 * @param thick false = 2px 细边框，true = 8px 粗边框
	 */
	public ConcreteFrameGeneratorItem(Properties properties, boolean thick) {
		super(properties);
		this.thick = thick;
	}

	@Override
	public InteractionResult useOn(UseOnContext context) {
		Level level = context.getLevel();
		BlockPos pos = context.getClickedPos();
		BlockState state = level.getBlockState(pos);
		if (!(state.getBlock() instanceof ConcreteSheetBlock sheet)) {
			return InteractionResult.PASS;
		}
		if (!level.isClientSide) {
			placeFrame(level, pos, state, sheet);
		}
		return InteractionResult.sidedSuccess(level.isClientSide());
	}

	private void placeFrame(Level level, BlockPos start, BlockState startState, ConcreteSheetBlock sheet) {
		final Direction facing = startState.getValue(HorizontalDirectionalBlock.FACING);
		// 片模型后移到方块南沿，片墙平面沿 local X：facing 朝南北时墙沿 X 排开，朝东西时沿 Z 排开。
		final Direction.Axis tangentAxis = facing.getAxis() == Direction.Axis.Z ? Direction.Axis.X : Direction.Axis.Z;
		final Direction tangentPos = tangentAxis == Direction.Axis.Z ? Direction.SOUTH : Direction.EAST;
		final Direction tangentNeg = tangentPos.getOpposite();

		// 连通片：同一朝向的混凝土片，沿切向与上下扩展（不跨颜色、只认同一面朝向）。
		Set<BlockPos> sheets = new HashSet<>();
		ArrayDeque<BlockPos> queue = new ArrayDeque<>();
		sheets.add(start);
		queue.add(start);
		while (!queue.isEmpty()) {
			BlockPos pos = queue.poll();
			for (Direction direction : SPREAD_DIRECTIONS) {
				// 只沿片墙平面扩展：切向或上下，厚度方向不扩展。
				if (direction.getAxis() != tangentAxis && direction.getAxis() != Direction.Axis.Y) {
					continue;
				}
				BlockPos next = pos.relative(direction);
				if (sheets.contains(next)) {
					continue;
				}
				BlockState nextState = level.getBlockState(next);
				if (nextState.getBlock() instanceof ConcreteSheetBlock
						&& nextState.getValue(HorizontalDirectionalBlock.FACING) == facing) {
					sheets.add(next);
					queue.add(next);
				}
			}
		}

		final int colorIndex = concreteColorIndex(sheet);
		if (colorIndex < 0) {
			return;
		}
		final int planeX = start.getX();
		final int planeZ = start.getZ();

		// 轮廓格：连通片整体 8 邻域里不在片墙内的格子（一圈紧贴片墙形状的环）。
		Set<BlockPos> ring = new HashSet<>();
		for (BlockPos pos : sheets) {
			int t = tangent(tangentAxis, pos);
			int y = pos.getY();
			for (int dt = -1; dt <= 1; dt++) {
				for (int dy = -1; dy <= 1; dy++) {
					if (dt == 0 && dy == 0) {
						continue;
					}
					BlockPos candidate = posAt(tangentAxis, planeX, planeZ, t + dt, y + dy);
					if (!sheets.contains(candidate)) {
						ring.add(candidate);
					}
				}
			}
		}

		// 局部 +X 面在世界里的方向：facing.getClockWise()（与模型旋转一致）。
		final Direction localPlusX = facing.getClockWise();
		final Direction localMinusX = localPlusX.getOpposite();
		for (BlockPos pos : ring) {
			final boolean plusX = sheets.contains(pos.relative(localPlusX));
			final boolean minusX = sheets.contains(pos.relative(localMinusX));
			final boolean up = sheets.contains(pos.relative(Direction.UP));
			final boolean down = sheets.contains(pos.relative(Direction.DOWN));
			final int touching = (plusX ? 1 : 0) + (minusX ? 1 : 0) + (up ? 1 : 0) + (down ? 1 : 0);

			ConcreteFrameBlock.Part part = null;
			if (touching == 1) {
				// 直边：根据片墙在本格的哪一侧，铺对应边的边条。
				part = plusX ? ConcreteFrameBlock.Part.SIDE_SOUTH
						: minusX ? ConcreteFrameBlock.Part.SIDE_NORTH
						: up ? ConcreteFrameBlock.Part.SIDE_TOP
						: ConcreteFrameBlock.Part.SIDE_BOTTOM;
			} else if (touching == 2) {
				// 内凹转角：相邻两条边都贴着片墙，铺 L 形内转角。
				if (plusX && up) {
					part = ConcreteFrameBlock.Part.INNER_TOP_SOUTH;
				} else if (plusX && down) {
					part = ConcreteFrameBlock.Part.INNER_BOTTOM_SOUTH;
				} else if (minusX && up) {
					part = ConcreteFrameBlock.Part.INNER_TOP_NORTH;
				} else if (minusX && down) {
					part = ConcreteFrameBlock.Part.INNER_BOTTOM_NORTH;
				}
			} else if (touching == 0) {
				// 外凸转角：只在斜对角贴着片墙，铺 2×2 / 8×8 角块。
				if (sheets.contains(pos.relative(localPlusX).relative(Direction.UP))) {
					part = ConcreteFrameBlock.Part.CORNER_TOP_SOUTH;
				} else if (sheets.contains(pos.relative(localPlusX).relative(Direction.DOWN))) {
					part = ConcreteFrameBlock.Part.CORNER_BOTTOM_SOUTH;
				} else if (sheets.contains(pos.relative(localMinusX).relative(Direction.UP))) {
					part = ConcreteFrameBlock.Part.CORNER_TOP_NORTH;
				} else if (sheets.contains(pos.relative(localMinusX).relative(Direction.DOWN))) {
					part = ConcreteFrameBlock.Part.CORNER_BOTTOM_NORTH;
				}
			}
			if (part != null) {
				place(level, pos, facing, colorIndex, part);
			}
		}
	}

	private void place(Level level, BlockPos pos, Direction facing, int colorIndex,
			ConcreteFrameBlock.Part part) {
		if (!level.getBlockState(pos).canBeReplaced()) {
			return;
		}
		// 粗、细两种边框的 Part 顺序一致，直接用同一个 ordinal 取各自的方块表。
		Block block = (this.thick ? MzycTransit.CONCRETE_THICK_FRAMES : MzycTransit.CONCRETE_FRAMES)
				[colorIndex][part.ordinal()];
		level.setBlock(pos, block.defaultBlockState()
				.setValue(HorizontalDirectionalBlock.FACING, facing), Block.UPDATE_ALL);
	}

	private static int tangent(Direction.Axis axis, BlockPos pos) {
		return axis == Direction.Axis.Z ? pos.getZ() : pos.getX();
	}

	private static BlockPos posAt(Direction.Axis axis, int planeX, int planeZ, int t, int y) {
		return axis == Direction.Axis.Z ? new BlockPos(planeX, y, t) : new BlockPos(t, y, planeZ);
	}

	private static int concreteColorIndex(ConcreteSheetBlock sheet) {
		for (int i = 0; i < MzycTransit.CONCRETE_SHEETS.length; i++) {
			if (MzycTransit.CONCRETE_SHEETS[i] == sheet) {
				return i;
			}
		}
		return -1;
	}
}