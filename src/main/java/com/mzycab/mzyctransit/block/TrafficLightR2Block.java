package com.mzycab.mzyctransit.block;

import com.mojang.serialization.MapCodec;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockBehaviour;

/** 新版无框人行道红绿灯，模型与碰撞箱来自 jinzai_traffic_light_r2.bbmodel。 */
public class TrafficLightR2Block extends DirectionalModelBlock {
	public static final MapCodec<TrafficLightR2Block> CODEC = simpleCodec(TrafficLightR2Block::new);

	public TrafficLightR2Block(BlockBehaviour.Properties properties) {
		super(properties, ModelShapes.TRAFFIC_LIGHT_R2);
	}

	@Override
	protected MapCodec<? extends HorizontalDirectionalBlock> codec() {
		return CODEC;
	}
}
