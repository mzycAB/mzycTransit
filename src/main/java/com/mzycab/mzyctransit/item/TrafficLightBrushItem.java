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
 * 红绿灯刷子：MTR 刷子的复制品，专管相位 6（按钮触发相位）的人行绿灯时长。
 *
 * <p>右键本模组的手动按钮（{@link ManualButton}，贴墙 / 粗杆 / 细杆三款），或这一组里的
 * 任意一盏相位 6 的灯（{@link Phase6Light}），打开一个小界面改这一组的人行绿灯时长。
 * 时长存在“按钮分组”上：灯侧只报它所在那一组的按钮，所以同一条线连起来的灯一起改，
 * 别的组不动。右键别的方块（包括原版按钮）没有反应，按普通右键处理。</p>
 *
 * <p>刷子点按钮时<b>不会</b>把按钮按下去（{@code Phase6Server} 会吃掉这次交互），
 * 免得看着像“点按钮触发了灯组”。</p>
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
		// 按钮、或相位 6 的灯都认：灯会换算成它所在那一组的按钮
		if (!(state.getBlock() instanceof ManualButton) && !(state.getBlock() instanceof Phase6Light)) {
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
