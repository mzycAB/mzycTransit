package com.mzycab.mzyctransit.block;

import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.BlockBehaviour.Properties;
import net.minecraft.world.level.block.state.StateDefinition.Builder;
import net.minecraft.world.level.block.state.properties.EnumProperty;

/**
 * 右转控制牌“文字层”的索引方块：不放进创造栏、也不会被放置，
 * 只让白字薄片模型（{@code models/block/right_turn_control_glow.json}）在资源加载阶段被烘焙出来，
 * 之后由 {@link com.mzycab.mzyctransit.client.RightTurnControlSignRenderer}
 * 按朝向取用同一份几何，用全亮管线画出，字因此是自发光。
 *
 * <p>和红绿灯的灯面是同一条路子：发光的部分不进方块模型，方块模型只留牌体本身。</p>
 */
public class SignGlowBlock extends Block {
	public static final EnumProperty<Direction> FACING = HorizontalDirectionalBlock.FACING;

	public SignGlowBlock(Properties properties) {
		super(properties);
		this.registerDefaultState(this.stateDefinition.any().setValue(FACING, Direction.NORTH));
	}

	@Override
	protected void createBlockStateDefinition(Builder<Block, BlockState> builder) {
		builder.add(FACING);
	}
}
