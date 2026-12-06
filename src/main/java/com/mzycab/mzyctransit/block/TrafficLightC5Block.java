package com.mzycab.mzyctransit.block;

import com.mojang.serialization.MapCodec;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockBehaviour;

/**
 * 黄色红绿灯-全能：模型与碰撞箱来自 jinzai_traffic_light_c5.bbmodel。
 *
 * <p>交互、配置界面与竖向红绿灯的全能块逐条一致（石斧右键打开全能界面），
 * 只是外壳换成黄色灯体；配置后替换出来的动态灯见 {@link TrafficLightC5PlanBlock}。</p>
 */
public class TrafficLightC5Block extends TrafficLightC3StaticBlock {
	public static final MapCodec<TrafficLightC5Block> CODEC = simpleCodec(TrafficLightC5Block::new);

	public TrafficLightC5Block(BlockBehaviour.Properties properties) {
		super(properties, ModelShapes.TRAFFIC_LIGHT_C5);
	}

	@Override
	protected MapCodec<? extends HorizontalDirectionalBlock> codec() {
		return CODEC;
	}
}
