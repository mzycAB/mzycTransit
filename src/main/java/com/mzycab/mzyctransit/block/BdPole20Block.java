package com.mzycab.mzyctransit.block;

import com.mojang.serialization.MapCodec;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockBehaviour;

/** 粗灰色圆杆（带底座），模型与碰撞箱来自 bd_pole_20.bbmodel。 */
public class BdPole20Block extends DirectionalModelBlock {
	public static final MapCodec<BdPole20Block> CODEC = simpleCodec(BdPole20Block::new);

	public BdPole20Block(BlockBehaviour.Properties properties) {
		super(properties, ModelShapes.BD_POLE_20);
	}

	@Override
	protected MapCodec<? extends HorizontalDirectionalBlock> codec() {
		return CODEC;
	}
}
