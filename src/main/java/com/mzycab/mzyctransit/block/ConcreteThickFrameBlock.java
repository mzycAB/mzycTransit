package com.mzycab.mzyctransit.block;

import com.mojang.serialization.MapCodec;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockBehaviour;

/**
 * 混凝土片粗边框：和 {@link ConcreteFrameBlock} 同一套 8 种位置，但截面是 8×8 像素
 * （薄边框的 4 倍），厚度以片平面 z=15..16 为中心取 z=11.5..19.5。
 *
 * <p>与细边框一样，每种位置只有<b>一个</b>长方体碰撞盒，16 种颜色共用 {@link Part} 里
 * 同一份数组，{@link DirectionalModelBlock} 按数组实例缓存形状，每个位置 × 4 朝向只算一次，
 * 不会拖慢启动。</p>
 */
public class ConcreteThickFrameBlock extends DirectionalModelBlock {
	public static final MapCodec<ConcreteThickFrameBlock> CODEC = simpleCodec(ConcreteThickFrameBlock::new);

	/** 8 种位置；顺序必须与 {@link ConcreteFrameBlock.Part} 一致（生成器按 ordinal 取表）。 */
	public enum Part implements StringRepresentable {
		/** 方块下沿的粗横条（y 0..8）：给下方片墙做上边框。 */
		SIDE_BOTTOM("bottom", new double[][] {{0, 0, 11.5, 16, 8, 19.5}}),
		/** 方块上沿的粗横条（y 8..16）：给上方片墙做下边框。 */
		SIDE_TOP("top", new double[][] {{0, 8, 11.5, 16, 16, 19.5}}),
		/** 方块 -X 沿的粗竖条（x 0..8）：片墙在本格逆时针切向一侧时的侧边框。 */
		SIDE_NORTH("north", new double[][] {{0, 0, 11.5, 8, 16, 19.5}}),
		/** 方块 +X 沿的粗竖条（x 8..16）：片墙在本格顺时针切向一侧时的侧边框。 */
		SIDE_SOUTH("south", new double[][] {{8, 0, 11.5, 16, 16, 19.5}}),
		/** 下 -X 角 8×8 粗角块。 */
		CORNER_BOTTOM_NORTH("corner_bottom_north", new double[][] {{0, 0, 11.5, 8, 8, 19.5}}),
		/** 下 +X 角 8×8 粗角块。 */
		CORNER_BOTTOM_SOUTH("corner_bottom_south", new double[][] {{8, 0, 11.5, 16, 8, 19.5}}),
		/** 上 -X 角 8×8 粗角块。 */
		CORNER_TOP_NORTH("corner_top_north", new double[][] {{0, 8, 11.5, 8, 16, 19.5}}),
		/** 上 +X 角 8×8 粗角块。 */
		CORNER_TOP_SOUTH("corner_top_south", new double[][] {{8, 8, 11.5, 16, 16, 19.5}}),
		/** 内凹转角：下沿 + -X 沿两条 8px 粗条（片墙凹角用）。 */
		INNER_BOTTOM_NORTH("inner_bottom_north", new double[][] {
			{0, 0, 11.5, 16, 8, 19.5},
			{0, 8, 11.5, 8, 16, 19.5}
		}),
		/** 内凹转角：下沿 + +X 沿。 */
		INNER_BOTTOM_SOUTH("inner_bottom_south", new double[][] {
			{0, 0, 11.5, 16, 8, 19.5},
			{8, 8, 11.5, 16, 16, 19.5}
		}),
		/** 内凹转角：上沿 + -X 沿。 */
		INNER_TOP_NORTH("inner_top_north", new double[][] {
			{0, 8, 11.5, 16, 16, 19.5},
			{0, 0, 11.5, 8, 8, 19.5}
		}),
		/** 内凹转角：上沿 + +X 沿。 */
		INNER_TOP_SOUTH("inner_top_south", new double[][] {
			{0, 8, 11.5, 16, 16, 19.5},
			{8, 0, 11.5, 16, 8, 19.5}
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
	public ConcreteThickFrameBlock(BlockBehaviour.Properties properties) {
		this(properties, Part.SIDE_BOTTOM);
	}

	public ConcreteThickFrameBlock(BlockBehaviour.Properties properties, Part part) {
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