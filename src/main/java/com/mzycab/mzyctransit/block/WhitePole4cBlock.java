package com.mzycab.mzyctransit.block;

import com.mojang.serialization.MapCodec;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockBehaviour;

/** 白色横杆，模型与碰撞箱来自 white_pole_4c.bbmodel。 */
public class WhitePole4cBlock extends DirectionalModelBlock {
	public static final MapCodec<WhitePole4cBlock> CODEC = simpleCodec(WhitePole4cBlock::new);

	public WhitePole4cBlock(BlockBehaviour.Properties properties) {
		super(properties, ModelShapes.WHITE_POLE_4C);
	}

	@Override
	protected MapCodec<? extends HorizontalDirectionalBlock> codec() {
		return CODEC;
	}
}
