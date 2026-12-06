package com.mzycab.mzyctransit.block;

import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BooleanProperty;

/**
 * 本模组的手动红绿灯按钮（相位 6 专用）的标记接口。
 *
 * <p><b>为什么不用原版 {@code ButtonBlock}：</b>原版按钮是 6×2×4 的薄片、按下 20/30 tick 自动回弹，
 * 外形和手感都不适合人行横道；这里换成带圆柱钮的三款模型（贴墙 / 粗杆 / 细杆），按下与回弹
 * 由 {@code PRESSED} 布尔状态驱动，时长取原版石头按钮的 20 tick。</p>
 *
 * <p><b>只有带这个标记的方块能和相位 6 的灯配对</b>：区间创建/删除器、红绿灯刷子点按钮时认的是
 * 这个接口，原版按钮不再参与相位 6 的任何联动。</p>
 */
public interface ManualButton {
	/** 按钮“按下去”的状态：模型在 {@code *_pressed.json} 与默认模型之间切换。 */
	BooleanProperty PRESSED = BooleanProperty.create("pressed");

	/** 这个按钮当前是不是按下状态。 */
	default boolean isPressed(BlockState state) {
		return state.hasProperty(PRESSED) && state.getValue(PRESSED);
	}
}
