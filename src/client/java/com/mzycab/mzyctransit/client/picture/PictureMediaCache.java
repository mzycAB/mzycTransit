package com.mzycab.mzyctransit.client.picture;

import com.mojang.blaze3d.platform.NativeImage;
import com.mzycab.mzyctransit.picture.PictureLibrary;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;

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
 * 已贴到墙上的媒体帧缓存：图片 / GIF / 视频各自解码成一组动态贴图，
 * 视频按帧延迟循环切换贴图（每帧一张贴图，避免每帧上传整张像素）。
 */
final class PictureMediaCache {
	static final class MediaFrames {
		final ResourceLocation[] textures;
		final int[] cumulativeMs;
		final int totalMs;
		final DynamicTexture[] textureObjects;

		MediaFrames(ResourceLocation[] textures, int[] delaysMs, DynamicTexture[] textureObjects) {
			this.textures = textures;
			this.textureObjects = textureObjects;
			int[] cumulative = new int[delaysMs.length];
			int total = 0;
			for (int i = 0; i < delaysMs.length; i++) {
				total += Math.max(10, delaysMs[i]);
				cumulative[i] = total;
			}
			this.cumulativeMs = cumulative;
			this.totalMs = total;
		}

		int frameIndex(long nowMs) {
			if (this.textures.length <= 1 || this.totalMs <= 0 || this.cumulativeMs.length == 0) {
				return 0;
			}
			int time = (int) (nowMs % this.totalMs);
			int low = 0;
			int high = Math.min(this.cumulativeMs.length, this.textures.length) - 1;
			while (low < high) {
				int mid = (low + high) >>> 1;
				if (this.cumulativeMs[mid] > time) {
					high = mid;
				} else {
					low = mid + 1;
				}
			}
			return low;
		}
	}

	private static final Map<String, MediaFrames> READY = new HashMap<>();
	/** 正在后台解码的媒体 id → 载入令牌（取消 / 换墙时令牌失效，任务完成后丢弃结果）。 */
	private static final Map<String, Long> LOADING = new HashMap<>();
	private static final Set<String> FAILED = new HashSet<>();
	private static final AtomicLong NEXT_LOAD_TOKEN = new AtomicLong();

	private static final ExecutorService EXECUTOR = Executors.newSingleThreadExecutor(runnable -> {
		Thread thread = new Thread(runnable, "mzycTransit-picture-media");
		thread.setDaemon(true);
		return thread;
	});

	private PictureMediaCache() {
	}

	static MediaFrames get(String mediaId) {
		MediaFrames frames = READY.get(mediaId);
		if (frames != null) {
			return frames;
		}
		if (LOADING.containsKey(mediaId) || FAILED.contains(mediaId)) {
			return null;
		}
		PictureLibrary.Entry entry = PictureClientData.findEntry(mediaId);
		if (entry == null) {
			FAILED.add(mediaId);
			return null;
		}
		// 导入条目第一次用到时向服务端请求字节：还没到就直接返回 null（不标 LOADING / FAILED，下帧自动重试）
		byte[] bytes = PictureRemoteMedia.getOrRequest(entry);
		if (bytes == null) {
			return null;
		}
		long token = NEXT_LOAD_TOKEN.incrementAndGet();
		LOADING.put(mediaId, token);
		EXECUTOR.submit(() -> {
			try {
				List<PictureDecode.Frame> decoded = entry.video()
						? PictureDecode.decode(bytes, true, PictureDecode.MAX_VIDEO_DIM,
								PictureDecode.MAX_VIDEO_FRAMES, false)
						: PictureDecode.decode(bytes, false, PictureDecode.MAX_IMAGE_DIM,
								PictureDecode.MAX_GIF_FRAMES, false);
				List<NativeImage> images = new ArrayList<>();
				int[] delays = new int[decoded.size()];
				for (int i = 0; i < decoded.size(); i++) {
					PictureDecode.Frame frame = decoded.get(i);
					images.add(PictureDecode.toNativeImage(frame.image()));
					delays[i] = frame.delayMs();
				}
				Minecraft.getInstance().execute(() -> finishLoad(mediaId, token, images, delays));
			} catch (Throwable t) {
				Minecraft.getInstance().execute(() -> failLoad(mediaId, token));
			}
		});
		return null;
	}

	private static void failLoad(String mediaId, long token) {
		if (!Long.valueOf(token).equals(LOADING.get(mediaId))) {
			return;
		}
		LOADING.remove(mediaId);
		FAILED.add(mediaId);
	}

	private static void finishLoad(String mediaId, long token, List<NativeImage> images, int[] delaysMs) {
		if (!Long.valueOf(token).equals(LOADING.get(mediaId))) {
			for (NativeImage image : images) {
				image.close();
			}
			return;
		}
		LOADING.remove(mediaId);
		String key = PictureMediaUtil.safeKey(mediaId);
		List<ResourceLocation> locations = new ArrayList<>();
		List<DynamicTexture> textures = new ArrayList<>();
		try {
			for (int i = 0; i < images.size(); i++) {
				ResourceLocation location = new ResourceLocation("mzyctransit",
						"picture_media/" + key + "_" + i);
				DynamicTexture texture = new DynamicTexture(images.get(i));
				texture.setFilter(false, false);
				Minecraft.getInstance().getTextureManager().register(location, texture);
				locations.add(location);
				textures.add(texture);
			}
			READY.put(mediaId, new MediaFrames(locations.toArray(new ResourceLocation[0]), delaysMs,
					textures.toArray(new DynamicTexture[0])));
		} catch (Throwable t) {
			for (ResourceLocation location : locations) {
				Minecraft.getInstance().getTextureManager().release(location);
			}
			for (DynamicTexture texture : textures) {
				texture.close();
			}
			for (NativeImage image : images) {
				image.close();
			}
			FAILED.add(mediaId);
		}
	}

	static void retainMedia(Set<String> usedIds) {
		Set<String> remove = new HashSet<>();
		for (String id : READY.keySet()) {
			if (!usedIds.contains(id)) {
				remove.add(id);
			}
		}
		for (String id : remove) {
			MediaFrames frames = READY.remove(id);
			if (frames != null) {
				release(frames);
			}
		}
		FAILED.removeIf(id -> !usedIds.contains(id));
		// 不再使用的媒体的在途解码直接作废（令牌移除后，后台任务结束时自动丢弃并释放像素）
		LOADING.keySet().removeIf(id -> !usedIds.contains(id));
	}

	private static void release(MediaFrames frames) {
		for (int i = 0; i < frames.textures.length; i++) {
			Minecraft.getInstance().getTextureManager().release(frames.textures[i]);
		}
		for (DynamicTexture texture : frames.textureObjects) {
			texture.close();
		}
	}

	static void clearAll() {
		for (MediaFrames frames : READY.values()) {
			release(frames);
		}
		READY.clear();
		LOADING.clear();
		FAILED.clear();
	}
}