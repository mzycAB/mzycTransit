package com.mzycab.mzyctransit.block;

/**
 * 相位 6（按钮触发相位）的灯：车道灯默认常绿、人行灯默认常红，按下所绑的按钮后走
 * {@link com.mzycab.mzyctransit.phase6.Phase6Sequence} 的时间线。
 *
 * <p>只有带这个标记的灯才能和原版按钮连在一起；相位 1..5 的灯保持原样。</p>
 */
public interface Phase6Light {
	/** 是不是人行灯（人行灯只分红 / 绿两态，且绿灯才有读秒）。 */
	boolean pedestrian();
}
