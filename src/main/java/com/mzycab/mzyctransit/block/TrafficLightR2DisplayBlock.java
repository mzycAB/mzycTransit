package com.mzycab.mzyctransit.block;

import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.EnumProperty;

/**
 * 人行红绿灯的显示层索引方块：不放进创造栏、也不会被放置，只负责让
 * 红灯人形 / 绿灯人形 / 熄灭 / 黄色读秒 这几套薄片模型在资源加载时被烘焙出来，
 * 供方块实体渲染器按朝向取用。
 *
 * <p>与三个灯位的红绿灯一样，这些薄片不进方块模型，所以读秒每秒跳动时
 * 不会让所在区块段重建网格。</p>
 */
public class TrafficLightR2DisplayBlock extends Block {
	public static final EnumProperty<PedestrianDisplay> STATE = EnumProperty.create("state", PedestrianDisplay.class);
	public static final EnumProperty<Direction> FACING = HorizontalDirectionalBlock.FACING;

	public TrafficLightR2DisplayBlock(Properties properties) {
		super(properties);
		this.registerDefaultState(this.stateDefinition.any()
				.setValue(STATE, PedestrianDisplay.OFF)
				.setValue(FACING, Direction.NORTH));
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		builder.add(STATE, FACING);
	}
}
