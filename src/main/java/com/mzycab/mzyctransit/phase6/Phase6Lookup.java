package com.mzycab.mzyctransit.phase6;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;

/**
 * 相位 6 灯的数据入口：服务端与客户端各注册一个来源（服务端读存档里的按钮分组，
 * 客户端读同步下来的分组），按 {@code level.isClientSide()} 分别取用。
 *
 * <p>方块每帧都会问一次，所以这里不做任何分配，只把来源查出来的快照原样返回；
 * 没有来源（例如还没初始化）就当“没接按钮”处理。</p>
 */
public final class Phase6Lookup {
	/** 位置 → 分组快照；查不到返回 {@code null}。 */
	public interface Source {
		Phase6View at(Level level, BlockPos pos);
	}

	private static volatile Source clientSource;
	private static volatile Source serverSource;

	private Phase6Lookup() {
	}

	public static void setClientSource(Source source) {
		clientSource = source;
	}

	public static void setServerSource(Source source) {
		serverSource = source;
	}

	/** 这个位置所在按钮分组的快照；没接按钮返回 {@link Phase6View#IDLE}。 */
	public static Phase6View view(Level level, BlockPos pos) {
		Source source = level.isClientSide() ? clientSource : serverSource;
		if (source == null || pos == null) {
			return Phase6View.IDLE;
		}
		Phase6View view = source.at(level, pos);
		return view == null ? Phase6View.IDLE : view;
	}
}
