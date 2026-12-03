package com.mzycab.mzyctransit.block;

import com.mojang.serialization.MapCodec;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockBehaviour;

/** 粗灰色横臂（带安装支架），模型与碰撞箱来自 bd_pole_9.bbmodel。 */
public class BdPole9Block extends DirectionalModelBlock {
	public static final MapCodec<BdPole9Block> CODEC = simpleCodec(BdPole9Block::new);

	public BdPole9Block(BlockBehaviour.Properties properties) {
		super(properties, ModelShapes.BD_POLE_9);
	}

	@Override
	protected MapCodec<? extends HorizontalDirectionalBlock> codec() {
		return CODEC;
	}
}
