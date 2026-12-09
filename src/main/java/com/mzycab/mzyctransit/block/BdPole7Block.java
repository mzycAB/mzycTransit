package com.mzycab.mzyctransit.block;

import com.mojang.serialization.MapCodec;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockBehaviour;

/** 细灰色横臂（带安装支架），模型与碰撞箱来自 bd_pole_7.bbmodel。 */
public class BdPole7Block extends DirectionalModelBlock {

	public BdPole7Block(BlockBehaviour.Properties properties) {
		super(properties, ModelShapes.BD_POLE_7);
	}
}
