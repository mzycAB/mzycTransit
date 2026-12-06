package com.mzycab.mzyctransit.item;

import com.mzycab.mzyctransit.MzycTransit;
import com.mzycab.mzyctransit.block.ManualButton;
import com.mzycab.mzyctransit.block.Phase6Light;
import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

/**
 * 红绿灯刷子：MTR 刷子的复制品，专管相位 6（按钮触发相位）。
 *
 * <p>右键任意一盏相位 6 的红绿灯、或那一组的手动按钮（{@link ManualButton}），打开一个小界面，
 * 改这一组灯的人行绿灯时长；因为时长存在“按钮分组”上，连在同一个按钮上的灯会一起改。
 * 右键别的方块（包括原版按钮）没有反应，按普通右键处理。</p>
 */
public class TrafficLightBrushItem extends Item {
	public TrafficLightBrushItem(Properties properties) {
		super(properties);
	}

	@Override
	public InteractionResult useOn(UseOnContext context) {
		Level level = context.getLevel();
		BlockPos pos = context.getClickedPos();
		BlockState state = level.getBlockState(pos);
		// 对着按钮刷也认：按钮自己就是这一组的记录点
		if (!(state.getBlock() instanceof Phase6Light) && !(state.getBlock() instanceof ManualButton)) {
			return InteractionResult.PASS;
		}
		if (level.isClientSide()) {
			if (MzycTransit.PHASE6_SCREEN_OPENER != null) {
				MzycTransit.PHASE6_SCREEN_OPENER.apply(pos);
			}
		}
		return InteractionResult.sidedSuccess(level.isClientSide());
	}
}
