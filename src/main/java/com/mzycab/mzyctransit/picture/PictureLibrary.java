package com.mzycab.mzyctransit.picture;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mzycab.mzyctransit.MzycTransit;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * 随模组一起打包的图片 / 视频库（内置部分）。
 *
 * <p>文件放在 {@code assets/mzyctransit/pictures/} 下，构建时由 Gradle 任务自动扫描并生成
 * {@code index.json} 清单。客户端与服务端读的是同一份模组资源；存档里通过图库界面导入的
 * 媒体由服务端存到存档 {@code MT_Pictures/}，客户端通过 {@code PictureNetworking} 同步元数据并按需下载。</p>
 *
 * <p>{@link Entry} 同时表示内置条目和导入条目：{@code builtIn=true} 时 {@code file} 是 jar 内文件名，
 * {@code builtIn=false} 时 {@code file} 是存档 {@code MT_Pictures/} 下的文件名。{@code addedAt} 用于时间排序，
 * 内置条目为 0，导入条目为导入时的毫秒时间戳；{@code order} 为同时间条的稳定顺序。</p>
 */
public final class PictureLibrary {
	public record Entry(String id, String file, String name, boolean video,
			boolean builtIn, long addedAt, int order) {
	}

	private static List<Entry> entries;

	private PictureLibrary() {
	}

	/** 内置图库条目（按 index.json 顺序）。 */
	public static synchronized List<Entry> entries() {
		if (entries == null) {
			entries = load();
		}
		return entries;
	}

	public static Entry builtInById(String id) {
		if (id == null) {
			return null;
		}
		for (Entry entry : entries()) {
			if (entry.id().equals(id)) {
				return entry;
			}
		}
		return null;
	}

	private static List<Entry> load() {
		List<Entry> list = new ArrayList<>();
		try (InputStream in = PictureLibrary.class.getResourceAsStream("/assets/mzyctransit/pictures/index.json")) {
			if (in == null) {
				MzycTransit.LOGGER.warn("picture library index.json missing");
				return Collections.emptyList();
			}
			String json = new String(in.readAllBytes(), StandardCharsets.UTF_8);
			JsonObject root = JsonParser.parseString(json).getAsJsonObject();
			JsonArray array = root.has("pictures") ? root.getAsJsonArray("pictures") : null;
			if (array != null) {
				for (JsonElement element : array) {
					if (!element.isJsonObject()) {
						continue;
					}
					JsonObject object = element.getAsJsonObject();
					String id = string(object, "id");
					String file = string(object, "file");
					String name = string(object, "name");
					String type = string(object, "type");
					if (id.isEmpty() || file.isEmpty()) {
						continue;
					}
					if (name.isEmpty()) {
						name = id;
					}
					list.add(new Entry(id, file, name, "video".equalsIgnoreCase(type), true, 0L, list.size()));
				}
			}
		} catch (Exception e) {
			MzycTransit.LOGGER.warn("failed to load picture library index", e);
		}
		return list;
	}

	private static String string(JsonObject object, String key) {
		return object.has(key) && !object.get(key).isJsonNull() ? object.get(key).getAsString() : "";
	}

	/** 打开内置条目的原始字节流；找不到或不是内置条目返回 null。 */
	public static InputStream open(Entry entry) {
		if (entry == null || !entry.builtIn()) {
			return null;
		}
		return PictureLibrary.class.getResourceAsStream("/assets/mzyctransit/pictures/" + entry.file());
	}

	/** 整份读进内置条目内存；失败返回 null。 */
	public static byte[] read(Entry entry) {
		if (entry == null || !entry.builtIn()) {
			return null;
		}
		try (InputStream in = open(entry)) {
			if (in == null) {
				return null;
			}
			ByteArrayOutputStream out = new ByteArrayOutputStream();
			byte[] buffer = new byte[8192];
			int read;
			while ((read = in.read(buffer)) >= 0) {
				out.write(buffer, 0, read);
			}
			return out.toByteArray();
		} catch (Exception e) {
			return null;
		}
	}
}