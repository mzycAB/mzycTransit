package com.mzycab.mzyctransit.client.picture;

import com.mojang.blaze3d.platform.NativeImage;
import com.mzycab.mzyctransit.picture.PictureLibrary;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;

import java.awt.image.BufferedImage;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicLong;

/** 选图界面用的缩略图缓存：后台解码第一帧，主线程注册成动态贴图。 */
final class PictureThumbnailCache {
	private static final Map<String, ResourceLocation> READY = new HashMap<>();
	private static final Map<String, DynamicTexture> TEXTURES = new HashMap<>();
	/** 正在后台解码的条目 id → 载入令牌（条目被删 / 重载时旧任务结果自动丢弃）。 */
	private static final Map<String, Long> LOADING = new HashMap<>();
	private static final Set<String> FAILED = new HashSet<>();
	private static final AtomicLong NEXT_LOAD_TOKEN = new AtomicLong();

	private static final ExecutorService EXECUTOR = Executors.newFixedThreadPool(2, runnable -> {
		Thread thread = new Thread(runnable, "mzycTransit-picture-thumbnails");
		thread.setDaemon(true);
		return thread;
	});

	private PictureThumbnailCache() {
	}

	static ResourceLocation get(PictureLibrary.Entry entry) {
		ResourceLocation ready = READY.get(entry.id());
		if (ready != null) {
			return ready;
		}
		if (LOADING.containsKey(entry.id()) || FAILED.contains(entry.id())) {
			return null;
		}
		byte[] bytes = PictureRemoteMedia.getOrRequest(entry);
		if (bytes == null) {
			// 导入条目字节还没下载好：不标 LOADING / FAILED，等字节到了下一帧自动重试
			return null;
		}
		long token = NEXT_LOAD_TOKEN.incrementAndGet();
		LOADING.put(entry.id(), token);
		EXECUTOR.submit(() -> {
			try {
				List<PictureDecode.Frame> frames = PictureDecode.decode(bytes, entry.video(),
						PictureDecode.THUMBNAIL_DIM, 1, true);
				BufferedImage image = frames.get(0).image();
				NativeImage nativeImage = PictureDecode.toNativeImage(image);
				Minecraft.getInstance().execute(() -> finishLoad(entry.id(), token, nativeImage));
			} catch (Throwable t) {
				Minecraft.getInstance().execute(() -> failLoad(entry.id(), token));
			}
		});
		return null;
	}

	private static void failLoad(String id, long token) {
		if (!Long.valueOf(token).equals(LOADING.get(id))) {
			return;
		}
		LOADING.remove(id);
		FAILED.add(id);
	}

	private static void finishLoad(String id, long token, NativeImage nativeImage) {
		if (!Long.valueOf(token).equals(LOADING.get(id))) {
			nativeImage.close();
			return;
		}
		LOADING.remove(id);
		try {
			ResourceLocation location = new ResourceLocation("mzyctransit",
					"picture_thumb/" + PictureMediaUtil.safeKey(id));
			DynamicTexture texture = new DynamicTexture(nativeImage);
			texture.setFilter(false, false);
			Minecraft.getInstance().getTextureManager().register(location, texture);
			READY.put(id, location);
			TEXTURES.put(id, texture);
		} catch (Throwable t) {
			FAILED.add(id);
			nativeImage.close();
		}
	}

	static void retainOnly(Set<String> validIds) {
		Set<String> remove = new HashSet<>();
		for (String id : READY.keySet()) {
			if (!validIds.contains(id)) {
				remove.add(id);
			}
		}
		for (String id : remove) {
			ResourceLocation location = READY.remove(id);
			DynamicTexture texture = TEXTURES.remove(id);
			if (location != null) {
				Minecraft.getInstance().getTextureManager().release(location);
			}
			if (texture != null) {
				texture.close();
			}
		}
		FAILED.removeIf(id -> !validIds.contains(id));
		LOADING.keySet().removeIf(id -> !validIds.contains(id));
	}

	static void clearAll() {
		for (ResourceLocation location : READY.values()) {
			Minecraft.getInstance().getTextureManager().release(location);
		}
		for (DynamicTexture texture : TEXTURES.values()) {
			texture.close();
		}
		READY.clear();
		TEXTURES.clear();
		LOADING.clear();
		FAILED.clear();
	}
}