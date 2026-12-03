package com.mzycab.mzyctransit.block;

import com.mojang.serialization.MapCodec;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockBehaviour;

/** 圆框横型红绿灯，模型与碰撞箱来自 jinzai_traffic_light_h10.bbmodel。 */
public class TrafficLightH10Block extends DirectionalModelBlock {
	public static final MapCodec<TrafficLightH10Block> CODEC = simpleCodec(TrafficLightH10Block::new);

	public TrafficLightH10Block(BlockBehaviour.Properties properties) {
		super(properties, ModelShapes.TRAFFIC_LIGHT_H10);
	}

	@Override
	protected MapCodec<? extends HorizontalDirectionalBlock> codec() {
		return CODEC;
	}
}
