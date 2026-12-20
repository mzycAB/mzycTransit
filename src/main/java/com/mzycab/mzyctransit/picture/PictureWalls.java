package com.mzycab.mzyctransit.picture;

import com.mzycab.mzyctransit.block.ConcreteSheetBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.Set;

/**
 * 从点击的混凝土片出发，洪泛找出整面连通的、同一朝向的混凝土片墙，返回其包围范围。
 * 与边框生成器使用相同的连通规则（只看方块类型与朝向，不区分颜色）。
 */
public final class PictureWalls {
	public record Wall(Direction facing, int planeX, int planeZ, int tMin, int tMax, int yMin, int yMax) {
	}

	private PictureWalls() {
	}

	public static Wall compute(Level level, BlockPos start) {
		BlockState startState = level.getBlockState(start);
		if (!(startState.getBlock() instanceof ConcreteSheetBlock)) {
			return null;
		}
		Direction facing = startState.getValue(HorizontalDirectionalBlock.FACING);
		Direction.Axis tangentAxis = facing.getAxis() == Direction.Axis.Z ? Direction.Axis.X : Direction.Axis.Z;
		Direction tangentPos = tangentAxis == Direction.Axis.X ? Direction.EAST : Direction.SOUTH;
		Direction[] spread = {tangentPos, tangentPos.getOpposite(), Direction.UP, Direction.DOWN};

		Set<BlockPos> sheets = new HashSet<>();
		ArrayDeque<BlockPos> queue = new ArrayDeque<>();
		sheets.add(start.immutable());
		queue.add(start.immutable());
		while (!queue.isEmpty()) {
			BlockPos pos = queue.poll();
			for (Direction direction : spread) {
				BlockPos next = pos.relative(direction);
				if (sheets.contains(next)) {
					continue;
				}
				BlockState state = level.getBlockState(next);
				if (state.getBlock() instanceof ConcreteSheetBlock
						&& state.getValue(HorizontalDirectionalBlock.FACING) == facing) {
					sheets.add(next);
					queue.add(next);
				}
			}
		}

		int tMin = Integer.MAX_VALUE;
		int tMax = Integer.MIN_VALUE;
		int yMin = Integer.MAX_VALUE;
		int yMax = Integer.MIN_VALUE;
		for (BlockPos pos : sheets) {
			int t = tangentAxis == Direction.Axis.X ? pos.getX() : pos.getZ();
			tMin = Math.min(tMin, t);
			tMax = Math.max(tMax, t);
			yMin = Math.min(yMin, pos.getY());
			yMax = Math.max(yMax, pos.getY());
		}
		return new Wall(facing, start.getX(), start.getZ(), tMin, tMax, yMin, yMax);
	}

	/**
	 * 这面媒体墙的包围范围里是否还剩下任意一块同朝向的混凝土片。
	 * 用于「混凝土片全部被打破时删除该区域的图片 / 视频」：只破了一部分时返回 true，保留记录（渲染自动裁切）。
	 */
	public static boolean hasAnySheet(ServerLevel level, PictureRecord record) {
		Direction.Axis tangentAxis = record.tangentAxis();
		for (int t = record.tMin(); t <= record.tMax(); t++) {
			for (int y = record.yMin(); y <= record.yMax(); y++) {
				BlockPos pos = tangentAxis == Direction.Axis.X
						? new BlockPos(t, y, record.planeZ())
						: new BlockPos(record.planeX(), y, t);
				BlockState state = level.getBlockState(pos);
				if (state.getBlock() instanceof ConcreteSheetBlock
						&& state.getValue(HorizontalDirectionalBlock.FACING) == record.facing()) {
					return true;
				}
			}
		}
		return false;
	}
}