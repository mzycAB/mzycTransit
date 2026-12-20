package com.mzycab.mzyctransit.client.picture;

import com.mzycab.mzyctransit.picture.PictureLibrary;
import net.minecraft.client.Minecraft;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;

/**
 * 图库排序方式（名字 / 时间），客户端偏好持久化在 config/mzyctransit_picture_sort.txt。
 * 第一次加模组（文件不存在）默认按名字排序；右上角按钮切换后立即写回文件。
 */
final class PictureSorting {
	enum Mode {
		NAME, TIME
	}

	private static Mode cached;

	private PictureSorting() {
	}

	static Mode mode() {
		if (cached == null) {
			cached = load();
		}
		return cached;
	}

	static void toggle() {
		cached = mode() == Mode.NAME ? Mode.TIME : Mode.NAME;
		save(cached);
		PictureClientData.invalidateAvailableEntries();
	}

	static void sort(List<PictureLibrary.Entry> entries) {
		if (mode() == Mode.NAME) {
			entries.sort((a, b) -> {
				int cmp = String.CASE_INSENSITIVE_ORDER.compare(a.name(), b.name());
				if (cmp != 0) {
					return cmp;
				}
				cmp = a.name().compareTo(b.name());
				return cmp != 0 ? cmp : a.id().compareTo(b.id());
			});
		} else {
			// 时间排序：最新导入的排最前；内置条目 addedAt=0 排在导入条目之后，按清单顺序。
			entries.sort((a, b) -> {
				int cmp = Long.compare(b.addedAt(), a.addedAt());
				if (cmp != 0) {
					return cmp;
				}
				cmp = Integer.compare(a.order(), b.order());
				return cmp != 0 ? cmp : a.id().compareTo(b.id());
			});
		}
	}

	private static Path configPath() {
		return Minecraft.getInstance().gameDirectory.toPath().resolve("config").resolve("mzyctransit_picture_sort.txt");
	}

	private static Mode load() {
		try {
			Path path = configPath();
			if (Files.isRegularFile(path)) {
				String value = Files.readString(path, StandardCharsets.UTF_8).trim().toLowerCase(Locale.ROOT);
				if ("time".equals(value)) {
					return Mode.TIME;
				}
			}
		} catch (Exception ignored) {
		}
		return Mode.NAME;
	}

	private static void save(Mode mode) {
		try {
			Path path = configPath();
			Files.createDirectories(path.getParent());
			Files.writeString(path, mode == Mode.TIME ? "time" : "name", StandardCharsets.UTF_8);
		} catch (Exception ignored) {
		}
	}
}