package com.mzycab.mzyctransit.block;

import com.mojang.serialization.MapCodec;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockBehaviour;

/** 细灰色弯杆，模型与碰撞箱来自 bd_pole_3.bbmodel。 */
public class BdPole3Block extends DirectionalModelBlock {
	public static final MapCodec<BdPole3Block> CODEC = simpleCodec(BdPole3Block::new);

	public BdPole3Block(BlockBehaviour.Properties properties) {
		super(properties, ModelShapes.BD_POLE_3);
	}

	@Override
	protected MapCodec<? extends HorizontalDirectionalBlock> codec() {
		return CODEC;
	}
}
