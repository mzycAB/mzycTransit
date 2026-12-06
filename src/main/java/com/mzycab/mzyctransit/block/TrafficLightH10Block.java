package com.mzycab.mzyctransit.block;

import com.mojang.serialization.MapCodec;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockBehaviour;

/**
 * 横向红绿灯-全能：模型与碰撞箱来自 jinzai_traffic_light_h10.bbmodel。
 *
 * <p>交互与竖向红绿灯的全能块一致（石斧右键打开全能界面），配置后替换出来的动态灯见
 * {@link TrafficLightH10PlanBlock}。</p>
 */
public class TrafficLightH10Block extends TrafficLightC3StaticBlock {
	public static final MapCodec<TrafficLightH10Block> CODEC = simpleCodec(TrafficLightH10Block::new);

	public TrafficLightH10Block(BlockBehaviour.Properties properties) {
		super(properties, ModelShapes.TRAFFIC_LIGHT_H10);
	}

	@Override
	protected MapCodec<? extends HorizontalDirectionalBlock> codec() {
		return CODEC;
	}
}
