package com.mzycab.mzyctransit.block;

import com.mojang.serialization.MapCodec;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockBehaviour;

/**
 * 细灰色杆（半砖底座）：与 {@link BdPole2BaseBlock} 同形，只是底座整体下沉 8 格，
 * 摆在半砖上时底座正好落在半砖那一层，模型与碰撞箱来自 bd_pole_2_slab.json。
 */
public class BdPole2SlabBlock extends DirectionalModelBlock {
	public static final MapCodec<BdPole2SlabBlock> CODEC = simpleCodec(BdPole2SlabBlock::new);

	public BdPole2SlabBlock(BlockBehaviour.Properties properties) {
		super(properties, ModelShapes.BD_POLE_2_SLAB);
	}

	@Override
	protected MapCodec<? extends HorizontalDirectionalBlock> codec() {
		return CODEC;
	}
}
