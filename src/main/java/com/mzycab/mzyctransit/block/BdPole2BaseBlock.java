package com.mzycab.mzyctransit.block;

import com.mojang.serialization.MapCodec;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockBehaviour;

/**
 * 细灰色杆（带底座）：杆身和细灰色杆一样粗（2 格），底座板按“细杆 / 粗杆”的粗度比
 * 0.5 从粗杆底座缩到 3.9 格，模型与碰撞箱来自 bd_pole_2_base.json。
 */
public class BdPole2BaseBlock extends DirectionalModelBlock {
	public static final MapCodec<BdPole2BaseBlock> CODEC = simpleCodec(BdPole2BaseBlock::new);

	public BdPole2BaseBlock(BlockBehaviour.Properties properties) {
		super(properties, ModelShapes.BD_POLE_2_BASE);
	}

	@Override
	protected MapCodec<? extends HorizontalDirectionalBlock> codec() {
		return CODEC;
	}
}
