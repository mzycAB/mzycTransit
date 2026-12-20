package com.mzycab.mzyctransit.picture;

import com.mzycab.mzyctransit.MzycTransit;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.storage.LevelResource;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 存档里的图片 / 视频粘贴表（全服一份，挂在主世界 SavedData 上）。
 *
 * <p>媒体分两类：随模组打包的内置条目（{@code PictureLibrary}）和玩家在图库界面点「+」导入的条目。
 * 导入的媒体文件存放在存档文件夹下的 {@code MT_Pictures/}，元数据记录在这里；
 * {@code deletedMedia} 记录在内置图库中被右键删除的条目（当前存档内隐藏）。</p>
 */
public final class PictureData extends SavedData {
	public static final String DATA_NAME = "mzyc_pictures";
	public static final String IMPORT_DIR_NAME = "MT_Pictures";

	private static final SavedData.Factory<PictureData> FACTORY =
			new SavedData.Factory<>(PictureData::new, PictureData::load, null);

	/** 玩家导入的一个媒体条目。{@code file} 是存档 MT_Pictures/ 下的文件名。 */
	public record ImportedMedia(String id, String file, String name, boolean video, long addedAt) {
		PictureLibrary.Entry toEntry(int order) {
			return new PictureLibrary.Entry(this.id, this.file, this.name, this.video, false, this.addedAt, order);
		}
	}

	private final List<PictureRecord> records = new ArrayList<>();
	private final Set<String> deletedMedia = new LinkedHashSet<>();
	private final Map<String, ImportedMedia> importedMedia = new LinkedHashMap<>();
	private int nextId = 1;
	private int nextImportId = 1;

	public static PictureData get(MinecraftServer server) {
		return server.overworld().getDataStorage().computeIfAbsent(FACTORY, DATA_NAME);
	}

	public static Path importDirectory(MinecraftServer server) {
		return server.getWorldPath(LevelResource.ROOT).resolve(IMPORT_DIR_NAME);
	}

	public static PictureData load(CompoundTag tag) {
		PictureData data = new PictureData();
		ListTag list = tag.getList("records", Tag.TAG_COMPOUND);
		int maxId = 0;
		for (int i = 0; i < list.size(); i++) {
			PictureRecord record = PictureRecord.load(list.getCompound(i));
			data.records.add(record);
			maxId = Math.max(maxId, record.id());
		}
		data.nextId = tag.contains("nextId") ? Math.max(tag.getInt("nextId"), maxId + 1) : maxId + 1;
		ListTag deleted = tag.getList("deletedMedia", Tag.TAG_STRING);
		for (int i = 0; i < deleted.size(); i++) {
			data.deletedMedia.add(deleted.getString(i));
		}
		ListTag imported = tag.getList("importedMedia", Tag.TAG_COMPOUND);
		for (int i = 0; i < imported.size(); i++) {
			CompoundTag item = imported.getCompound(i);
			String id = item.getString("id");
			String file = item.getString("file");
			if (id.isEmpty() || file.isEmpty()) {
				continue;
			}
			data.importedMedia.put(id, new ImportedMedia(id, file, item.getString("name"),
					item.getBoolean("video"), item.getLong("addedAt")));
		}
		data.nextImportId = tag.contains("nextImportId") ? Math.max(1, tag.getInt("nextImportId")) : 1;
		// 兼容老存档 / 防止 id 冲突：确保 nextImportId 大于已有 imported_<n>
		for (String id : data.importedMedia.keySet()) {
			if (id.startsWith("imported_")) {
				try {
					data.nextImportId = Math.max(data.nextImportId,
							Integer.parseInt(id.substring("imported_".length())) + 1);
				} catch (NumberFormatException ignored) {
				}
			}
		}
		return data;
	}

	@Override
	public CompoundTag save(CompoundTag tag) {
		ListTag list = new ListTag();
		for (PictureRecord record : this.records) {
			list.add(record.save());
		}
		tag.put("records", list);
		tag.putInt("nextId", this.nextId);
		ListTag deleted = new ListTag();
		for (String id : this.deletedMedia) {
			deleted.add(StringTag.valueOf(id));
		}
		tag.put("deletedMedia", deleted);
		ListTag imported = new ListTag();
		for (ImportedMedia media : this.importedMedia.values()) {
			CompoundTag item = new CompoundTag();
			item.putString("id", media.id());
			item.putString("file", media.file());
			item.putString("name", media.name());
			item.putBoolean("video", media.video());
			item.putLong("addedAt", media.addedAt());
			imported.add(item);
		}
		tag.put("importedMedia", imported);
		tag.putInt("nextImportId", this.nextImportId);
		return tag;
	}

	public List<PictureRecord> records() {
		return Collections.unmodifiableList(this.records);
	}

	public Set<String> deletedMedia() {
		return Collections.unmodifiableSet(this.deletedMedia);
	}

	public boolean isDeleted(String mediaId) {
		return this.deletedMedia.contains(mediaId);
	}

	/** 当前存档的完整图库：内置条目 + 导入条目。 */
	public List<PictureLibrary.Entry> libraryEntries() {
		List<PictureLibrary.Entry> list = new ArrayList<>(PictureLibrary.entries());
		int order = 0;
		for (ImportedMedia media : this.importedMedia.values()) {
			list.add(media.toEntry(order++));
		}
		return list;
	}

	/** 按 id 在当前存档图库里查找条目（内置或导入）；找不到返回 null。 */
	public PictureLibrary.Entry findEntry(String mediaId) {
		if (mediaId == null) {
			return null;
		}
		PictureLibrary.Entry builtIn = PictureLibrary.builtInById(mediaId);
		if (builtIn != null) {
			return builtIn;
		}
		ImportedMedia imported = this.importedMedia.get(mediaId);
		return imported == null ? null : imported.toEntry(0);
	}

	public ImportedMedia findImported(String mediaId) {
		return mediaId == null ? null : this.importedMedia.get(mediaId);
	}

	/** 给一次导入分配唯一 id（{@code imported_<n>}），并持久化计数器。 */
	public String allocateImportedId() {
		String id = "imported_" + this.nextImportId++;
		this.setDirty(true);
		return id;
	}

	public void addImported(ImportedMedia media) {
		this.importedMedia.put(media.id(), media);
		this.setDirty(true);
	}

	/** 在同一面墙上贴新媒体：旧记录直接替换掉（一面墙只显示一张）。 */
	public PictureRecord place(ResourceLocation dimension, PictureWalls.Wall wall, String mediaId) {
		this.records.removeIf(record -> record.sameWall(dimension, wall.facing(),
				wall.planeX(), wall.planeZ(), wall.tMin(), wall.tMax(), wall.yMin(), wall.yMax()));
		PictureRecord record = new PictureRecord(this.nextId++, dimension,
				wall.planeX(), wall.planeZ(), wall.tMin(), wall.tMax(), wall.yMin(), wall.yMax(),
				wall.facing(), mediaId);
		this.records.add(record);
		this.setDirty(true);
		return record;
	}

	/** 删除包含该方块的媒体墙；返回是否有记录被删。 */
	public boolean removeContaining(ResourceLocation dimension, BlockPos pos) {
		boolean removed = this.records.removeIf(record ->
				record.dimension().equals(dimension) && record.contains(pos));
		if (removed) {
			this.setDirty(true);
		}
		return removed;
	}

	/** 该位置当前是否有贴过（未删除的）媒体墙；删除器左键只在有媒体时拦截，空墙让玩家正常挖掉混凝土片。 */
	public boolean hasMediaContaining(ResourceLocation dimension, BlockPos pos) {
		for (PictureRecord record : this.records) {
			if (record.dimension().equals(dimension) && !this.deletedMedia.contains(record.mediaId())
					&& record.contains(pos)) {
				return true;
			}
		}
		return false;
	}

	/**
	 * 混凝土片被打破后检查：某面媒体墙的包围范围里若已没有剩下的同朝向混凝土片（全部被打破），
	 * 就删掉该区域的图片 / 视频记录；只打破一部分时什么都不做（记录保留，渲染按剩余格子裁切）。
	 */
	public boolean removeWallIfAllSheetsBroken(ServerLevel level, BlockPos brokenPos) {
		ResourceLocation dimension = level.dimension().location();
		boolean removed = false;
		Iterator<PictureRecord> iterator = this.records.iterator();
		while (iterator.hasNext()) {
			PictureRecord record = iterator.next();
			if (record.dimension().equals(dimension) && record.contains(brokenPos)
					&& !PictureWalls.hasAnySheet(level, record)) {
				iterator.remove();
				removed = true;
			}
		}
		if (removed) {
			this.setDirty(true);
		}
		return removed;
	}

	/**
	 * 在图库里删除某个媒体：内置条目只加入 {@code deletedMedia} 隐藏（不动模组 jar）；
	 * 导入条目会同时删掉存档里的媒体文件和元数据。两种情况都会清掉所有用到它的墙。
	 */
	public boolean deleteMedia(MinecraftServer server, String mediaId) {
		if (mediaId == null || mediaId.isEmpty()) {
			return false;
		}
		boolean changed = false;
		if (this.records.removeIf(record -> record.mediaId().equals(mediaId))) {
			changed = true;
		}
		if (PictureLibrary.builtInById(mediaId) != null) {
			if (this.deletedMedia.add(mediaId)) {
				changed = true;
			}
		} else {
			ImportedMedia removed = this.importedMedia.remove(mediaId);
			if (removed != null) {
				changed = true;
				try {
					Files.deleteIfExists(importDirectory(server).resolve(removed.file()));
				} catch (Exception e) {
					MzycTransit.LOGGER.warn("failed to delete imported picture file {}", removed.file(), e);
				}
			}
		}
		if (changed) {
			this.setDirty(true);
		}
		return changed;
	}
}