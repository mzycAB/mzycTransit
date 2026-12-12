package com.mzycab.mzyctransit.mixin;

import com.mzycab.mzyctransit.mtr.StopBlocking;
import mtr.data.Train;
import mtr.path.PathData;
import net.minecraft.core.BlockPos;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import java.util.List;

/**
 * 让 MTR 3.2.2（{@code mtr.data.Train}）的列车在“红绿灯锁闭的区间”前停车。
 *
 * <p>1.20.1 上 MTR 有两条线：3.2.2 的列车类叫 {@code mtr.data.Train}，4.x 改成了
 * {@code org.mtr.core.data.Vehicle}。{@link VehicleStopMixinMtr4} 只对 4.x 有效，
 * 装 MTR3 时那个 mixin 找不到目标整段失效，所以这里补一份 MTR3 的，注入点与 1.18.2 版一致。
 * 两者互不影响：装哪个版本，只有对应的那个 mixin 能匹配上目标类。</p>
 *
 * <p><b>为什么改在 {@code isRailBlocked}：</b>MTR 3.2.2 的列车物理全在
 * {@code Train#simulateTrain} 里，停车判断只走一个方法 {@code isRailBlocked(int index)}
 * ——列车把“前方这一段轨道”的索引交给它，返回 true 就按刹车曲线停在它前面。所以这里用
 * {@code @Redirect} 在这个调用点把结果“或”上本模组的锁闭状态，既不重写 MTR 的物理，
 * 也不碰它的信号系统。</p>
 *
 * <p><b>判断方式：</b>3.2.2 的 {@link PathData#startingPos} 就是这一小段轨道的起点方块坐标，
 * 而 MTR 的节点本身就落在方块坐标上。快照里每组是 A 端 xyz / B 端 xyz / 是否启用，
 * 只要这一段的起点就是某个“亮红灯的绑定”的 A 端，就当作前方被锁闭。列车停在 A 端时
 * MTR 查的是“下一段”，同样是 A 端起点，所以红灯期间它不会自己开走；绿灯（未启用）时
 * 直接放行。</p>
 *
 * <p><b>没装 MTR 或装的是 MTR4 时：</b>mixin 配置是 {@code "required": false}，
 * 目标类不存在就只报一行 warning，不影响任何功能。</p>
 */
@Mixin(value = Train.class, remap = false)
public abstract class VehicleStopMixinMtr3 {
	@Shadow
	@Final
	public List<PathData> path;

	@Shadow
	protected abstract boolean isRailBlocked(int index);

	@Redirect(method = "simulateTrain",
			at = @At(value = "INVOKE", target = "Lmtr/data/Train;isRailBlocked(I)Z"),
			remap = false)
	private boolean mzycTransit$blockedByLight(Train train, int index) {
		// 避让区间：先把列车在这一刻的位置/速度报给服务端（客户端不上报，避免两边都在算）
		try {
			com.mzycab.mzyctransit.mtr.AvoidObserverMtr3.observe(train, index, this.path);
		} catch (Throwable ignored) {
		}
		boolean original;
		try {
			original = this.isRailBlocked(index);
		} catch (Throwable ignored) {
			original = false;
		}
		if (original) {
			return true;
		}
		return isBlockedByLight(this.path, index);
	}

	/** 前方这一段的起点是否是某个亮灯绑定的 A 端（2 格容差，节点就是方块坐标）。 */
	private static boolean isBlockedByLight(List<PathData> path, int index) {
		final long[] snapshot = StopBlocking.snapshot();
		if (snapshot.length == 0 || index < 0 || index >= path.size()) {
			return false;
		}
		final BlockPos start = path.get(index).startingPos;
		if (start == null) {
			return false;
		}
		final int stride = StopBlocking.stride();
		for (int base = 0; base + stride <= snapshot.length; base += stride) {
			if (snapshot[base + 6] == 0L) {
				continue;
			}
			final double dx = start.getX() - snapshot[base];
			final double dy = start.getY() - snapshot[base + 1];
			final double dz = start.getZ() - snapshot[base + 2];
			if (dx * dx + dy * dy + dz * dz <= 4.0D) {
				return true;
			}
		}
		return false;
	}
}
