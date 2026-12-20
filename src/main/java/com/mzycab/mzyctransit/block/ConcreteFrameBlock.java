package com.mzycab.mzyctransit.block;

import com.mojang.serialization.MapCodec;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockBehaviour;

/**
 * 混凝土片边框：围在混凝土片墙外围的一圈边框方块，由边框生成器自动放置。
 *
 * <p>边框截面 2×2 像素（片厚 1 像素的两倍），沿片墙的外围四边与四角拼成一圈。
 * 片模型后移到方块南沿（z=15..16），边框厚度以片平面为中心取 z=14.5..16.5。
 * 每种位置都只有<b>一个</b>长方体碰撞盒，且 16 种颜色共用 {@link Part} 里同一份数组，
 * {@link DirectionalModelBlock} 按数组实例缓存形状：每个位置 × 4 朝向只光栅化一次，
 * 共 8 个单盒形状，开销可以忽略，不会重复当年的“启动被碰撞箱拖慢”问题。</p>
 */
public class ConcreteFrameBlock extends DirectionalModelBlock {
	public static final MapCodec<ConcreteFrameBlock> CODEC = simpleCodec(ConcreteFrameBlock::new);

	/** 边框在方块里的 8 种位置（north 朝向的模型局部坐标；片平面 z=15..16，边框厚 2px 取 z=14.5..16.5）。 */
	public enum Part implements StringRepresentable {
		/** 方块下沿的横条（y 0..2）：给下方片墙做上边框。 */
		SIDE_BOTTOM("bottom", new double[][] {{0, 0, 14.5, 16, 2, 16.5}}),
		/** 方块上沿的横条（y 14..16）：给上方片墙做下边框。 */
		SIDE_TOP("top", new double[][] {{0, 14, 14.5, 16, 16, 16.5}}),
		/** 方块 -X 沿的竖条（x 0..2）：片墙在本格逆时针切向一侧时的侧边框。 */
		SIDE_NORTH("north", new double[][] {{0, 0, 14.5, 2, 16, 16.5}}),
		/** 方块 +X 沿的竖条（x 14..16）：片墙在本格顺时针切向一侧时的侧边框。 */
		SIDE_SOUTH("south", new double[][] {{14, 0, 14.5, 16, 16, 16.5}}),
		/** 下 -X 角 2×2 小方块。 */
		CORNER_BOTTOM_NORTH("corner_bottom_north", new double[][] {{0, 0, 14.5, 2, 2, 16.5}}),
		/** 下 +X 角 2×2 小方块。 */
		CORNER_BOTTOM_SOUTH("corner_bottom_south", new double[][] {{14, 0, 14.5, 16, 2, 16.5}}),
		/** 上 -X 角 2×2 小方块。 */
		CORNER_TOP_NORTH("corner_top_north", new double[][] {{0, 14, 14.5, 2, 16, 16.5}}),
		/** 上 +X 角 2×2 小方块。 */
		CORNER_TOP_SOUTH("corner_top_south", new double[][] {{14, 14, 14.5, 16, 16, 16.5}}),
		/** 内凹转角：下沿 + -X 沿两条横竖条（片墙凹角用）。 */
		INNER_BOTTOM_NORTH("inner_bottom_north", new double[][] {
			{0, 0, 14.5, 16, 2, 16.5},
			{0, 2, 14.5, 2, 16, 16.5}
		}),
		/** 内凹转角：下沿 + +X 沿。 */
		INNER_BOTTOM_SOUTH("inner_bottom_south", new double[][] {
			{0, 0, 14.5, 16, 2, 16.5},
			{14, 2, 14.5, 16, 16, 16.5}
		}),
		/** 内凹转角：上沿 + -X 沿。 */
		INNER_TOP_NORTH("inner_top_north", new double[][] {
			{0, 14, 14.5, 16, 16, 16.5},
			{0, 0, 14.5, 2, 14, 16.5}
		}),
		/** 内凹转角：上沿 + +X 沿。 */
		INNER_TOP_SOUTH("inner_top_south", new double[][] {
			{0, 14, 14.5, 16, 16, 16.5},
			{14, 0, 14.5, 16, 14, 16.5}
		});

		private final String id;
		private final double[][] boxes;

		Part(String id, double[][] boxes) {
			this.id = id;
			this.boxes = boxes;
		}

		public String id() {
			return this.id;
		}

		public double[][] boxes() {
			return this.boxes;
		}

		@Override
		public String getSerializedName() {
			return this.id;
		}
	}

	private final Part part;

	/** 仅给 codec 用。 */
	public ConcreteFrameBlock(BlockBehaviour.Properties properties) {
		this(properties, Part.SIDE_BOTTOM);
	}

	public ConcreteFrameBlock(BlockBehaviour.Properties properties, Part part) {
		super(properties, part.boxes());
		this.part = part;
	}

	public Part part() {
		return this.part;
	}

	@Override
	protected MapCodec<? extends HorizontalDirectionalBlock> codec() {
		return CODEC;
	}
}