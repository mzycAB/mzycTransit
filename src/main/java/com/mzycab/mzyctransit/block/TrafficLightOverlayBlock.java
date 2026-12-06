package com.mzycab.mzyctransit.block;

import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.EnumProperty;

/**
 * 显示部件索引方块：不放进创造栏、也不会被放置，只承担一件事——让
 * 灯镜 / 左转箭头 / 右转箭头 / 数码管 这些薄片模型在资源加载阶段被烘焙出来，
 * 之后由 {@link com.mzycab.mzyctransit.client.TrafficLightDisplayRenderer}
 * 按 (种类, 朝向, 显示状态) 取用同一份已烘焙的几何。
 *
 * <p>这样红绿灯本体的方块模型可以收敛成“只有外壳”的单一模型，客户端每秒算相位时
 * 只画薄片、不再改方块状态，区块网格因此完全不需要重建。</p>
 */
public class TrafficLightOverlayBlock extends Block {
	public static final EnumProperty<OverlayKind> KIND = EnumProperty.create("kind", OverlayKind.class);
	public static final EnumProperty<Display> DISPLAY = TrafficLightC3Block.DISPLAY;
	public static final EnumProperty<Direction> FACING = HorizontalDirectionalBlock.FACING;

	public TrafficLightOverlayBlock(Properties properties) {
		super(properties);
		this.registerDefaultState(this.stateDefinition.any()
				.setValue(KIND, OverlayKind.C3)
				.setValue(DISPLAY, Display.OFF)
				.setValue(FACING, Direction.NORTH));
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		builder.add(KIND, DISPLAY, FACING);
	}
}
