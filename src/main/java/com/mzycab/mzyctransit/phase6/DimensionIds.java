package com.mzycab.mzyctransit.phase6;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;

/**
 * 维度 id 字符串的复用。
 *
 * <p>相位 6 的分组表按维度 id 字符串过滤，查询在渲染时是“每盏灯每帧一次”、在服务端是
 * “每盏灯每 tick 一次”，而 {@code ResourceLocation.toString()} 每次都要重新拼一个字符串。
 * 一个世界里维度几乎是固定的，所以只记住上一次那对“维度键 → 字符串”，命中就直接返回。</p>
 *
 * <p>缓存里存的是注册表里的 {@link ResourceLocation}，不是 {@link Level}：世界卸载后不会因为
 * 这份缓存多留住一个世界。整体放在一个不可变对象里用 volatile 发布，客户端渲染线程与服务端
 * 线程同时查也只会多算一次，不会拿到别的维度的字符串。</p>
 */
public final class DimensionIds {
	private record Cached(ResourceLocation key, String id) {
	}

	private static volatile Cached cached;

	private DimensionIds() {
	}

	/** 这个世界的维度 id 字符串；{@code level} 为 null 时返回空串（调用方本就会先判空）。 */
	public static String of(Level level) {
		if (level == null) {
			return "";
		}
		ResourceLocation key = level.dimension().location();
		Cached hit = cached;
		if (hit != null && hit.key().equals(key)) {
			return hit.id();
		}
		String id = key.toString();
		cached = new Cached(key, id);
		return id;
	}
}
