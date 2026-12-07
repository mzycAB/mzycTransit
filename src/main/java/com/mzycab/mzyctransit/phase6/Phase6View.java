package com.mzycab.mzyctransit.phase6;

/**
 * 相位 6 灯所在按钮分组的一份快照：人行绿灯时长 + 这次触发的世界时刻（-1 = 还没被按过）。
 *
 * <p>方块只认这个快照，不关心它是服务端读出来的还是客户端同步下来的。</p>
 */
public record Phase6View(int pedGreenTicks, long triggerTime) {
	/** 没接按钮（或数据还没同步到）时的形态：常绿 / 常红。 */
	public static final Phase6View IDLE = new Phase6View(Phase6Sequence.DEFAULT_PED_GREEN_TICKS, -1L);
}
