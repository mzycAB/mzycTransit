package com.mzycab.mzyctransit.block;

import com.mojang.serialization.MapCodec;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockBehaviour;

/** 细灰色杆，模型与碰撞箱来自 bd_pole_2.bbmodel。 */
public class BdPole2Block extends DirectionalModelBlock {
	public static final MapCodec<BdPole2Block> CODEC = simpleCodec(BdPole2Block::new);

	public BdPole2Block(BlockBehaviour.Properties properties) {
		super(properties, ModelShapes.BD_POLE_2);
	}

	@Override
	protected MapCodec<? extends HorizontalDirectionalBlock> codec() {
		return CODEC;
	}
}
