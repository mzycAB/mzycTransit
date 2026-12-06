package com.mzycab.mzyctransit.block;

import com.mojang.serialization.MapCodec;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockBehaviour;

/** 细灰色横杆，模型与碰撞箱来自 bd_pole_5.bbmodel。 */
public class BdPole5Block extends DirectionalModelBlock {
	public static final MapCodec<BdPole5Block> CODEC = simpleCodec(BdPole5Block::new);

	public BdPole5Block(BlockBehaviour.Properties properties) {
		super(properties, ModelShapes.BD_POLE_5);
	}

	@Override
	protected MapCodec<? extends HorizontalDirectionalBlock> codec() {
		return CODEC;
	}
}
