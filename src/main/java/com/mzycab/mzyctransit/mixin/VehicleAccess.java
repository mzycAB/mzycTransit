package com.mzycab.mzyctransit.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

/**
 * 只给避让观察器用的访问器：MTR 的 {@code Vehicle} 把 {@code isClientside} 与
 * {@code getTimeAlongRoute} 都设成 private，{@code @Shadow} 跨不了库，这里用访问器接口顶点。
 *
 * <p>这是编译期就存在的 MTR API 形状，运行时若 MTR 缺失，mixin 配置里 {@code required=false} +
 * {@code require=0}，本模组照旧能启动。</p>
 */
@Mixin(targets = "org.mtr.core.data.Vehicle")
public interface VehicleAccess {
	@Accessor("isClientside")
	boolean mzyctransit$isClientside();

	@Invoker("getTimeAlongRoute")
	long mzyctransit$timeAlong(double railProgress);
}
