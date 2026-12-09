package com.mzycab.mzyctransit.block;

import com.mojang.serialization.MapCodec;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockBehaviour;

/** 粗灰色圆杆（底座下沉），模型与碰撞箱来自 bd_pole_21.bbmodel。 */
public class BdPole21Block extends DirectionalModelBlock {

	public BdPole21Block(BlockBehaviour.Properties properties) {
		super(properties, ModelShapes.BD_POLE_21);
	}
}
