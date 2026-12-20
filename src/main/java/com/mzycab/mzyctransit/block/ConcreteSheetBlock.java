package com.mzycab.mzyctransit.block;

import com.mojang.serialization.MapCodec;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockBehaviour;

/**
 * 混凝土片：1 像素厚的竖向薄片，模型由 片.json 旋转 90° 再后移 15px 而来（z=15..16、x/y 0..16），
 * 彩色正面仍朝模型北面（-Z），放置时朝向玩家，空出的 15px 在玩家那一侧。
 * 16 种颜色只是贴图不同，碰撞箱与四向朝向沿用 {@link DirectionalModelBlock}。
 *
 * <p>16 个颜色实例共用同一份 {@link #SHAPE} 数组，{@link DirectionalModelBlock} 的
 * 形状缓存按数组实例命中，所以碰撞箱只在第一次用到时构建一次，16 个方块不会重复计算。</p>
 */
public class ConcreteSheetBlock extends DirectionalModelBlock {
	public static final MapCodec<ConcreteSheetBlock> CODEC = simpleCodec(ConcreteSheetBlock::new);

	/** 后移后片.json 的包围盒（north 朝向）：贴在方块南沿的整面竖片，z 从 15 到 16。 */
	private static final double[][] SHAPE = {
		{0, 0, 15, 16, 16, 16}
	};

	/** 这一片对应的原版混凝土颜色名（white / orange / ...），边框生成器据此配同色边框。 */
	private final String color;

	/** 仅给 codec 用；实际注册的 16 个颜色实例走带颜色的构造。 */
	public ConcreteSheetBlock(BlockBehaviour.Properties properties) {
		this(properties, "white");
	}

	public ConcreteSheetBlock(BlockBehaviour.Properties properties, String color) {
		super(properties, SHAPE);
		this.color = color;
	}

	public String color() {
		return this.color;
	}

	@Override
	protected MapCodec<? extends HorizontalDirectionalBlock> codec() {
		return CODEC;
	}
}