package com.mzycab.mzyctransit.client.picture;

import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;

import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicLong;

/**
 * 导入文件浏览器「缩略图」视图用的本地缩略图缓存：后台读取本地图片 / 视频并解码第一帧，
 * 主线程注册成动态贴图；关闭文件浏览器时统一释放。
 */
final class PictureFileThumbnailCache {
	private static final int MAX_CACHED = 128;
	private static final long MAX_FILE_BYTES = 32L * 1024L * 1024L;

	private static final Map<String, ResourceLocation> READY = new HashMap<>();
	private static final Map<String, DynamicTexture> TEXTURES = new HashMap<>();
	private static final Map<String, Long> LOADING = new HashMap<>();
	private static final Set<String> FAILED = new HashSet<>();
	private static final AtomicLong NEXT_LOAD_TOKEN = new AtomicLong();
	private static final AtomicLong NEXT_TEXTURE_ID = new AtomicLong();
	private static final AtomicLong EPOCH = new AtomicLong();

	private static final ExecutorService EXECUTOR = Executors.newFixedThreadPool(2, runnable -> {
		Thread thread = new Thread(runnable, "mzycTransit-file-thumbnails");
		thread.setDaemon(true);
		return thread;
	});

	private PictureFileThumbnailCache() {
	}

	private static String keyOf(File file) {
		return file.getAbsolutePath() + '|' + file.lastModified() + '|' + file.length();
	}

	static ResourceLocation get(File file, boolean video) {
		if (file == null || !file.isFile()) {
			return null;
		}
		String key = keyOf(file);
		ResourceLocation ready = READY.get(key);
		if (ready != null) {
			return ready;
		}
		if (LOADING.containsKey(key) || FAILED.contains(key)) {
			return null;
		}
		if (READY.size() >= MAX_CACHED) {
			return null;
		}
		long length = file.length();
		if (length <= 0L || length > MAX_FILE_BYTES) {
			FAILED.add(key);
			return null;
		}
		long epoch = EPOCH.get();
		long token = NEXT_LOAD_TOKEN.incrementAndGet();
		LOADING.put(key, token);
		EXECUTOR.submit(() -> {
			NativeImage nativeImage = null;
			try {
				byte[] bytes = Files.readAllBytes(file.toPath());
				List<PictureDecode.Frame> frames = PictureDecode.decode(bytes, video,
						PictureDecode.THUMBNAIL_DIM, 1, true);
				BufferedImage image = frames.get(0).image();
				nativeImage = PictureDecode.toNativeImage(image);
				NativeImage result = nativeImage;
				Minecraft.getInstance().execute(() -> finishLoad(key, token, epoch, result));
			} catch (Throwable t) {
				if (nativeImage != null) {
					nativeImage.close();
				}
				Minecraft.getInstance().execute(() -> failLoad(key, token, epoch));
			}
		});
		return null;
	}

	private static void failLoad(String key, long token, long epoch) {
		if (epoch != EPOCH.get() || !Long.valueOf(token).equals(LOADING.get(key))) {
			return;
		}
		LOADING.remove(key);
		FAILED.add(key);
	}

	private static void finishLoad(String key, long token, long epoch, NativeImage nativeImage) {
		if (epoch != EPOCH.get() || !Long.valueOf(token).equals(LOADING.get(key))) {
			nativeImage.close();
			return;
		}
		LOADING.remove(key);
		try {
			ResourceLocation location = new ResourceLocation("mzyctransit",
					"picture_file_thumb/" + NEXT_TEXTURE_ID.incrementAndGet());
			DynamicTexture texture = new DynamicTexture(nativeImage);
			texture.setFilter(false, false);
			Minecraft.getInstance().getTextureManager().register(location, texture);
			READY.put(key, location);
			TEXTURES.put(key, texture);
		} catch (Throwable t) {
			FAILED.add(key);
			nativeImage.close();
		}
	}

	static void clearAll() {
		EPOCH.incrementAndGet();
		for (ResourceLocation location : new ArrayList<>(READY.values())) {
			Minecraft.getInstance().getTextureManager().release(location);
		}
		for (DynamicTexture texture : new ArrayList<>(TEXTURES.values())) {
			texture.close();
		}
		READY.clear();
		TEXTURES.clear();
		LOADING.clear();
		FAILED.clear();
	}
}