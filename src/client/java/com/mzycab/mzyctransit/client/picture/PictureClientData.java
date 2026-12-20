package com.mzycab.mzyctransit.client.picture;

import com.mzycab.mzyctransit.picture.PictureLibrary;
import com.mzycab.mzyctransit.picture.PictureNetworking;
import com.mzycab.mzyctransit.picture.PictureRecord;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** 客户端手里的图片 / 视频图库快照、粘贴表（服务端广播的只读副本）与当前选中的媒体 id。 */
public final class PictureClientData {
	private static List<PictureLibrary.Entry> libraryEntries = PictureLibrary.entries();
	private static Map<String, PictureLibrary.Entry> entryIndex = indexEntries(libraryEntries);
	private static List<PictureLibrary.Entry> availableEntriesCache;
	private static List<PictureRecord> records = List.of();
	private static Set<String> deletedMedia = Set.of();
	private static String selectedMediaId;

	private static Map<String, PictureLibrary.Entry> indexEntries(List<PictureLibrary.Entry> entries) {
		Map<String, PictureLibrary.Entry> index = new HashMap<>();
		for (PictureLibrary.Entry entry : entries) {
			index.put(entry.id(), entry);
		}
		return Collections.unmodifiableMap(index);
	}

	private PictureClientData() {
	}

	public static void init() {
		ClientPlayNetworking.registerGlobalReceiver(PictureNetworking.SYNC_CHANNEL,
				(client, handler, buf, sender) -> {
					int entryCount = buf.readVarInt();
					List<PictureLibrary.Entry> entries = new ArrayList<>();
					for (int i = 0; i < entryCount; i++) {
						String id = buf.readUtf(256);
						String file = buf.readUtf(256);
						String name = buf.readUtf(512);
						boolean video = buf.readBoolean();
						boolean builtIn = buf.readBoolean();
						long addedAt = buf.readLong();
						int order = buf.readVarInt();
						entries.add(new PictureLibrary.Entry(id, file, name, video, builtIn, addedAt, order));
					}
					int deletedCount = buf.readVarInt();
					Set<String> deleted = new HashSet<>();
					for (int i = 0; i < deletedCount; i++) {
						deleted.add(buf.readUtf(256));
					}
					int recordCount = buf.readVarInt();
					List<PictureRecord> incoming = new ArrayList<>();
					for (int i = 0; i < recordCount; i++) {
						incoming.add(PictureRecord.read(buf));
					}
					client.execute(() -> {
						libraryEntries = List.copyOf(entries);
						entryIndex = indexEntries(libraryEntries);
						availableEntriesCache = null;
						deletedMedia = Set.copyOf(deleted);
						records = List.copyOf(incoming);
						if (selectedMediaId != null && (deleted.contains(selectedMediaId)
								|| findEntry(selectedMediaId) == null)) {
							selectedMediaId = null;
						}
						Set<String> validIds = new HashSet<>();
						for (PictureLibrary.Entry entry : entries) {
							if (!deleted.contains(entry.id())) {
								validIds.add(entry.id());
							}
						}
						PictureRemoteMedia.retainIds(validIds);
						PictureWallRenderer.onRecordsChanged();
					});
				});
		ClientPlayNetworking.registerGlobalReceiver(PictureNetworking.MEDIA_CHUNK_CHANNEL,
				(client, handler, buf, sender) -> {
					String id = buf.readUtf(256);
					int total = buf.readVarInt();
					int offset = buf.readVarInt();
					byte[] data = buf.readByteArray();
					client.execute(() -> PictureRemoteMedia.onChunk(id, total, offset, data));
				});
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
			libraryEntries = PictureLibrary.entries();
			entryIndex = indexEntries(libraryEntries);
			availableEntriesCache = null;
			records = List.of();
			deletedMedia = Set.of();
			selectedMediaId = null;
			PictureRemoteMedia.clearAll();
			PictureWallRenderer.clearAll();
		});
	}

	static List<PictureRecord> records() {
		return records;
	}

	static Set<String> deletedMedia() {
		return deletedMedia;
	}

	/** 当前存档图库里按当前排序方式排好的可用条目（带缓存；同步 / 删除 / 切换排序时失效）。 */
	static List<PictureLibrary.Entry> availableEntries() {
		List<PictureLibrary.Entry> cached = availableEntriesCache;
		if (cached != null) {
			return cached;
		}
		List<PictureLibrary.Entry> result = new ArrayList<>();
		for (PictureLibrary.Entry entry : libraryEntries) {
			if (!deletedMedia.contains(entry.id())) {
				result.add(entry);
			}
		}
		PictureSorting.sort(result);
		availableEntriesCache = List.copyOf(result);
		return availableEntriesCache;
	}

	static void invalidateAvailableEntries() {
		availableEntriesCache = null;
	}

	static PictureLibrary.Entry findEntry(String id) {
		if (id == null) {
			return null;
		}
		return entryIndex.get(id);
	}

	public static PictureLibrary.Entry selectedEntry() {
		if (selectedMediaId == null || deletedMedia.contains(selectedMediaId)) {
			return null;
		}
		return findEntry(selectedMediaId);
	}

	static void select(String id) {
		selectedMediaId = id;
	}

	/** 界面里右键删除媒体：先本地隐藏（即时反馈），同时请求服务端把它从当前存档图库移除并清墙。 */
	static void requestDeleteMedia(String mediaId) {
		if (mediaId != null) {
			requestDeleteMedias(List.of(mediaId));
		}
	}

	/** 批量删除多个媒体（图库框选后一次删除）：逐个发送删除包并一次性更新本地隐藏集合。 */
	static void requestDeleteMedias(Collection<String> mediaIds) {
		if (mediaIds == null || mediaIds.isEmpty()) {
			return;
		}
		Set<String> next = new HashSet<>(deletedMedia);
		boolean changed = false;
		for (String mediaId : mediaIds) {
			if (mediaId == null || !next.add(mediaId)) {
				continue;
			}
			if (mediaId.equals(selectedMediaId)) {
				selectedMediaId = null;
			}
			FriendlyByteBuf buf = PacketByteBufs.create();
			buf.writeUtf(mediaId, 256);
			ClientPlayNetworking.send(PictureNetworking.DELETE_MEDIA_CHANNEL, buf);
			changed = true;
		}
		if (changed) {
			deletedMedia = Set.copyOf(next);
			availableEntriesCache = null;
			PictureWallRenderer.onRecordsChanged();
		}
	}

	static void sendPlace(BlockPos pos) {
		PictureLibrary.Entry entry = selectedEntry();
		if (entry == null) {
			return;
		}
		FriendlyByteBuf buf = PacketByteBufs.create();
		buf.writeBlockPos(pos);
		buf.writeUtf(entry.id(), 256);
		ClientPlayNetworking.send(PictureNetworking.PLACE_CHANNEL, buf);
	}

	static void sendDelete(BlockPos pos) {
		FriendlyByteBuf buf = PacketByteBufs.create();
		buf.writeBlockPos(pos);
		ClientPlayNetworking.send(PictureNetworking.DELETE_CHANNEL, buf);
	}

	/** 右键混凝土片：已选中就直接贴；没选中则打开图库界面。 */
	public static boolean onPasteClicked(BlockPos pos) {
		if (selectedEntry() == null) {
			PictureLibraryScreen.open();
			return false;
		}
		sendPlace(pos);
		return true;
	}

	public static boolean onEraseClicked(BlockPos pos) {
		if (!hasMediaAt(pos)) {
			return false;
		}
		sendDelete(pos);
		return true;
	}

	/** 该位置是否贴着当前客户端已知的（未被删除的）图片 / 视频墙。 */
	static boolean hasMediaAt(BlockPos pos) {
		net.minecraft.client.Minecraft minecraft = net.minecraft.client.Minecraft.getInstance();
		if (minecraft.level == null) {
			return false;
		}
		net.minecraft.resources.ResourceLocation dimension = minecraft.level.dimension().location();
		for (PictureRecord record : records) {
			if (record.dimension().equals(dimension) && !deletedMedia.contains(record.mediaId())
					&& record.contains(pos)) {
				return true;
			}
		}
		return false;
	}
}