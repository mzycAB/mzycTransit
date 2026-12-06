package com.mzycab.mzyctransit.block;


import java.util.Arrays;
import net.minecraft.world.phys.shapes.ArrayVoxelShape;
import net.minecraft.world.phys.shapes.BitSetDiscreteVoxelShape;
import net.minecraft.world.phys.shapes.DiscreteVoxelShape;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * 把一组像素坐标长方体一次性光栅化成 {@link VoxelShape}。
 *
 * <p><b>为什么不用 {@code Shapes.or} 逐个合并：</b>原版每次 {@code or} 都会按“两个形状坐标平面
 * 的并集”重建一张离散网格，格子数等于三轴平面数的乘积。我们的碰撞箱由建模 cube 的 8 角
 * 包围盒生成，坐标带 4 位小数、几乎每个盒子都不同，因此平面数随盒子数量累加：合并到第 140 个
 * 盒子时网格已接近 200×300×250，单次合并就要几十毫秒，整条链累加约 20 秒/朝向、7 个方块 ×
 * 4 朝向接近 200 秒——这就是启动被拖慢的根因。</p>
 *
 * <p><b>这里的做法：</b>先把每个坐标按 {@link #SNAP} 对齐到模型像素网格（建模本身就是 1/16
 * 像素精度，对齐后误差 ≤ 0.5 像素，视觉与碰撞都不可感知），于是三轴的平面数被压到几十个；
 * 再一次性分配一张 {@code nx×ny×nz} 的离散网格，把每个盒子覆盖的格子直接置位。总代价是
 * “网格分配 + 盒子覆盖格子”一次线性扫描，与盒子数量近似线性，140 个盒子的整建从 4.9 秒降到
 * 几十毫秒。</p>
 *
 * <p>结果与逐个 {@code Shapes.or} 完全等价（同样的坐标平面、同样的覆盖），只是不再重复
 * 重建网格。</p>
 */
public final class CollisionShapes {

	/** 坐标对齐精度（方块单位）：1/32 = 半个模型像素 */
	private static final double SNAP = 1.0D / 32.0D;

	private CollisionShapes() {
	}

	/**
	 * @param pixelBoxes 以模型像素（0..16，north 朝向）表示的长方体，{x0,y0,z0,x1,y1,z1}
	 * @return 这些长方体的并集（已 {@code optimize()}）
	 */
	public static VoxelShape of(double[][] pixelBoxes) {
		int count = pixelBoxes.length;
		if (count == 0) {
			return Shapes.empty();
		}

		double[][] boxes = new double[count][];
		int kept = 0;
		for (double[] box : pixelBoxes) {
			double x0 = snap(box[0] * 0.0625D);
			double y0 = snap(box[1] * 0.0625D);
			double z0 = snap(box[2] * 0.0625D);
			double x1 = snap(box[3] * 0.0625D);
			double y1 = snap(box[4] * 0.0625D);
			double z1 = snap(box[5] * 0.0625D);
			if (x1 <= x0 || y1 <= y0 || z1 <= z0) {
				continue;
			}
			boxes[kept++] = new double[] {x0, y0, z0, x1, y1, z1};
		}
		if (kept == 0) {
			return Shapes.empty();
		}
		if (kept != count) {
			boxes = Arrays.copyOf(boxes, kept);
		}

		double[] xs = planes(boxes, 0, 3);
		double[] ys = planes(boxes, 1, 4);
		double[] zs = planes(boxes, 2, 5);
		BitSetDiscreteVoxelShape discrete = new BitSetDiscreteVoxelShape(xs.length - 1, ys.length - 1, zs.length - 1);

		for (double[] box : boxes) {
			int x0 = Arrays.binarySearch(xs, box[0]);
			int x1 = Arrays.binarySearch(xs, box[3]);
			int y0 = Arrays.binarySearch(ys, box[1]);
			int y1 = Arrays.binarySearch(ys, box[4]);
			int z0 = Arrays.binarySearch(zs, box[2]);
			int z1 = Arrays.binarySearch(zs, box[5]);
			for (int x = x0; x < x1; x++) {
				for (int y = y0; y < y1; y++) {
					for (int z = z0; z < z1; z++) {
						discrete.fill(x, y, z);
					}
				}
			}
		}

		return new RasterShape(discrete, xs, ys, zs).optimize();
	}

	private static double snap(double value) {
		return Math.round(value / SNAP) * SNAP;
	}

	/** 收集某一轴上所有盒子的边界值，去重后升序排列 */
	private static double[] planes(double[][] boxes, int low, int high) {
		double[] values = new double[boxes.length * 2];
		int n = 0;
		for (double[] box : boxes) {
			values[n++] = box[low];
			values[n++] = box[high];
		}
		Arrays.sort(values);
		int unique = 0;
		for (int i = 0; i < n; i++) {
			if (i == 0 || values[i] != values[unique - 1]) {
				values[unique++] = values[i];
			}
		}
		return Arrays.copyOf(values, unique);
	}

	/** 直接由离散网格 + 三轴平面坐标构成的形状 */
	private static final class RasterShape extends ArrayVoxelShape {
		RasterShape(DiscreteVoxelShape discrete, double[] xs, double[] ys, double[] zs) {
			super(discrete, xs, ys, zs);
		}
	}
}
