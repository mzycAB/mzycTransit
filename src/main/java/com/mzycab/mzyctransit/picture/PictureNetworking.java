package com.mzycab.mzyctransit.picture;

import com.mzycab.mzyctransit.MzycTransit;
import com.mzycab.mzyctransit.block.ConcreteSheetBlock;
import net.fabricmc.fabric.api.event.player.AttackBlockCallback;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.Vec3;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * 图片 / 视频粘贴的网络层。
 *
 * <ul>
 *   <li>C2S {@link #PLACE_CHANNEL}：在点击的混凝土片墙上贴选定媒体（只传媒体 id）；</li>
 *   <li>C2S {@link #DELETE_CHANNEL}：用删除器点掉包含该方块的媒体墙；</li>
 *   <li>C2S {@link #DELETE_MEDIA_CHANNEL}：在选图界面里右键删除某个媒体条目；</li>
 *   <li>C2S {@link #UPLOAD_START_CHANNEL} / {@link #UPLOAD_CHUNK_CHANNEL} / {@link #UPLOAD_FINISH_CHANNEL}：
 *       图库界面点「+」后分块上传导入的图片 / 视频（服务端存到存档 {@code MT_Pictures/}）；</li>
 *   <li>C2S {@link #REQUEST_MEDIA_CHANNEL} / S2C {@link #MEDIA_CHUNK_CHANNEL}：其他客户端按需下载导入的媒体字节；</li>
 *   <li>S2C {@link #SYNC_CHANNEL}：整份图库（内置 + 导入）+ 已删除媒体表 + 粘贴表，进服与每次改动后广播。</li>
 * </ul>
 */
public final class PictureNetworking {
	public static final ResourceLocation PLACE_CHANNEL = MzycTransit.id("picture_place");
	public static final ResourceLocation DELETE_CHANNEL = MzycTransit.id("picture_delete");
	public static final ResourceLocation DELETE_MEDIA_CHANNEL = MzycTransit.id("picture_delete_media");
	public static final ResourceLocation UPLOAD_START_CHANNEL = MzycTransit.id("picture_upload_start");
	public static final ResourceLocation UPLOAD_CHUNK_CHANNEL = MzycTransit.id("picture_upload_chunk");
	public static final ResourceLocation UPLOAD_FINISH_CHANNEL = MzycTransit.id("picture_upload_finish");
	public static final ResourceLocation UPLOAD_ACCEPT_CHANNEL = MzycTransit.id("picture_upload_accept");
	public static final ResourceLocation REQUEST_MEDIA_CHANNEL = MzycTransit.id("picture_request_media");
	public static final ResourceLocation MEDIA_CHUNK_CHANNEL = MzycTransit.id("picture_media_chunk");
	public static final ResourceLocation SYNC_CHANNEL = MzycTransit.id("picture_sync");

	public static final int MAX_MEDIA_BYTES = 32 * 1024 * 1024;
	public static final int UPLOAD_CHUNK_SIZE = 16000;
	private static final int DOWNLOAD_CHUNK_SIZE = 16000;
	private static final double MAX_DISTANCE = 64.0D;
	private static final Set<String> IMAGE_EXTENSIONS = Set.of("png", "jpg", "jpeg", "bmp", "gif");
	private static final Set<String> VIDEO_EXTENSIONS = Set.of("mp4", "m4v", "mov");

	private static final Map<UUID, UploadSession> UPLOADS = new HashMap<>();

	private static final class UploadSession {
		final UUID owner;
		final String id;
		final String ext;
		final String name;
		final boolean video;
		final int totalSize;
		final Path tempFile;
		FileChannel channel;
		int received;

		UploadSession(UUID owner, String id, String ext, String name, boolean video, int totalSize, Path tempFile) {
			this.owner = owner;
			this.id = id;
			this.ext = ext;
			this.name = name;
			this.video = video;
			this.totalSize = totalSize;
			this.tempFile = tempFile;
		}
	}

	private PictureNetworking() {
	}

	public static boolean isSupportedExtension(String ext) {
		if (ext == null) {
			return false;
		}
		String lower = ext.toLowerCase();
		return IMAGE_EXTENSIONS.contains(lower) || VIDEO_EXTENSIONS.contains(lower);
	}

	public static boolean isVideoExtension(String ext) {
		return ext != null && VIDEO_EXTENSIONS.contains(ext.toLowerCase());
	}

	public static void init() {
		ServerPlayNetworking.registerGlobalReceiver(PLACE_CHANNEL, (server, player, handler, buf, sender) -> {
			BlockPos pos = buf.readBlockPos();
			String mediaId = buf.readUtf(256);
			server.execute(() -> place(player, pos, mediaId));
		});
		ServerPlayNetworking.registerGlobalReceiver(DELETE_CHANNEL, (server, player, handler, buf, sender) -> {
			BlockPos pos = buf.readBlockPos();
			server.execute(() -> deleteAt(player, pos));
		});
		ServerPlayNetworking.registerGlobalReceiver(DELETE_MEDIA_CHANNEL, (server, player, handler, buf, sender) -> {
			String mediaId = buf.readUtf(256);
			server.execute(() -> deleteMedia(player, mediaId));
		});

		ServerPlayNetworking.registerGlobalReceiver(UPLOAD_START_CHANNEL, (server, player, handler, buf, sender) -> {
			String name = buf.readUtf(512);
			String ext = buf.readUtf(16);
			int totalSize = buf.readVarInt();
			server.execute(() -> startUpload(player, name, ext, totalSize));
		});
		ServerPlayNetworking.registerGlobalReceiver(UPLOAD_CHUNK_CHANNEL, (server, player, handler, buf, sender) -> {
			String id = buf.readUtf(128);
			int offset = buf.readVarInt();
			int len = buf.readableBytes();
			if (len <= 0 || len > UPLOAD_CHUNK_SIZE) {
				return;
			}
			byte[] chunk = new byte[len];
			buf.readBytes(chunk);
			server.execute(() -> uploadChunk(player, id, offset, chunk));
		});
		ServerPlayNetworking.registerGlobalReceiver(UPLOAD_FINISH_CHANNEL, (server, player, handler, buf, sender) -> {
			String id = buf.readUtf(128);
			server.execute(() -> finishUpload(player, id));
		});
		ServerPlayNetworking.registerGlobalReceiver(REQUEST_MEDIA_CHANNEL, (server, player, handler, buf, sender) -> {
			String id = buf.readUtf(256);
			server.execute(() -> sendImportedMedia(player, id));
		});

		ServerPlayConnectionEvents.JOIN.register((handler, sender, server) ->
				send(handler.player, PictureData.get(server)));
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
			UUID owner = handler.player.getUUID();
			server.execute(() -> cancelUpload(owner));
		});

		// 拿着删除器左键混凝土片也能删除：主源码集注册，单人 / 联机客户端发删除包，
		// 两侧都返回 SUCCESS 取消挖掘，避免把混凝土片拆掉（联机时服务端同样生效）。
		// 只有该位置还贴着媒体时才拦截；媒体删掉后再左键就是空墙，返回 PASS 让玩家正常挖掉混凝土片，
		// 不需要切物品（客户端 / 服务端都按各自记录判断，保持一致）。
		AttackBlockCallback.EVENT.register((player, level, hand, pos, direction) -> {
			if (!player.getMainHandItem().is(MzycTransit.PICTURE_ERASER)
					|| !(level.getBlockState(pos).getBlock() instanceof ConcreteSheetBlock)) {
				return InteractionResult.PASS;
			}
			if (level.isClientSide) {
				boolean erased = MzycTransit.PICTURE_ERASE_ACTION != null
						&& Boolean.TRUE.equals(MzycTransit.PICTURE_ERASE_ACTION.apply(pos));
				return erased ? InteractionResult.SUCCESS : InteractionResult.PASS;
			}
			if (level instanceof ServerLevel serverLevel) {
				PictureData data = PictureData.get(serverLevel.getServer());
				if (data.hasMediaContaining(serverLevel.dimension().location(), pos)) {
					return InteractionResult.SUCCESS;
				}
			}
			return InteractionResult.PASS;
		});

		// 混凝土片全部被打破时删除该区域的图片 / 视频；只打破一部分不处理（渲染按剩余片裁切）。
		PlayerBlockBreakEvents.AFTER.register((level, player, pos, state, blockEntity) -> {
			if (level.isClientSide || !(state.getBlock() instanceof ConcreteSheetBlock)) {
				return;
			}
			if (!(level instanceof ServerLevel serverLevel)) {
				return;
			}
			PictureData data = PictureData.get(serverLevel.getServer());
			if (data.removeWallIfAllSheetsBroken(serverLevel, pos)) {
				syncAll(serverLevel.getServer(), data);
			}
		});
	}

	private static void place(ServerPlayer player, BlockPos pos, String mediaId) {
		if (!(player.level() instanceof ServerLevel level)) {
			return;
		}
		if (player.distanceToSqr(Vec3.atCenterOf(pos)) > MAX_DISTANCE * MAX_DISTANCE) {
			return;
		}
		if (!(level.getBlockState(pos).getBlock() instanceof ConcreteSheetBlock)) {
			return;
		}
		PictureData data = PictureData.get(level.getServer());
		PictureLibrary.Entry entry = data.findEntry(mediaId);
		if (entry == null || data.isDeleted(mediaId)) {
			return;
		}
		PictureWalls.Wall wall = PictureWalls.compute(level, pos);
		if (wall == null) {
			return;
		}
		data.place(level.dimension().location(), wall, mediaId);
		syncAll(level.getServer(), data);
	}

	private static void deleteAt(ServerPlayer player, BlockPos pos) {
		if (!(player.level() instanceof ServerLevel level)) {
			return;
		}
		if (player.distanceToSqr(Vec3.atCenterOf(pos)) > MAX_DISTANCE * MAX_DISTANCE) {
			return;
		}
		if (!(level.getBlockState(pos).getBlock() instanceof ConcreteSheetBlock)) {
			return;
		}
		PictureData data = PictureData.get(level.getServer());
		if (data.removeContaining(level.dimension().location(), pos)) {
			syncAll(level.getServer(), data);
		}
	}

	private static void deleteMedia(ServerPlayer player, String mediaId) {
		if (mediaId == null || mediaId.isEmpty()) {
			return;
		}
		MinecraftServer server = player.serverLevel().getServer();
		PictureData data = PictureData.get(server);
		if (data.deleteMedia(server, mediaId)) {
			syncAll(server, data);
		}
	}

	// ------------------------------------------------------------------ 上传

	private static void startUpload(ServerPlayer player, String rawName, String rawExt, int totalSize) {
		MinecraftServer server = player.serverLevel().getServer();
		cancelUpload(player.getUUID());
		String ext = rawExt == null ? "" : rawExt.toLowerCase();
		if (!isSupportedExtension(ext) || totalSize <= 0 || totalSize > MAX_MEDIA_BYTES) {
			rejectUpload(player);
			return;
		}
		String name = sanitizeName(rawName);
		boolean video = isVideoExtension(ext);
		PictureData data = PictureData.get(server);
		String id = data.allocateImportedId();
		Path dir = PictureData.importDirectory(server);
		Path temp = dir.resolve(".upload_" + id + ".tmp");
		try {
			Files.createDirectories(dir);
			Files.deleteIfExists(temp);
			FileChannel channel = FileChannel.open(temp, StandardOpenOption.CREATE,
					StandardOpenOption.WRITE, StandardOpenOption.TRUNCATE_EXISTING);
			UPLOADS.put(player.getUUID(),
					new UploadSession(player.getUUID(), id, ext, name, video, totalSize, temp));
			UPLOADS.get(player.getUUID()).channel = channel;
		} catch (Exception e) {
			MzycTransit.LOGGER.warn("failed to start picture upload for {}", player.getGameProfile().getName(), e);
			rejectUpload(player);
			return;
		}
		FriendlyByteBuf buf = PacketByteBufs.create();
		buf.writeUtf(id);
		ServerPlayNetworking.send(player, UPLOAD_ACCEPT_CHANNEL, buf);
	}

	private static void rejectUpload(ServerPlayer player) {
		FriendlyByteBuf buf = PacketByteBufs.create();
		buf.writeUtf("");
		ServerPlayNetworking.send(player, UPLOAD_ACCEPT_CHANNEL, buf);
	}

	private static String sanitizeName(String raw) {
		if (raw == null) {
			return "picture";
		}
		StringBuilder builder = new StringBuilder();
		for (int i = 0; i < raw.length() && builder.length() < 48; i++) {
			char c = raw.charAt(i);
			if (c >= 32 && c != 0x7F) {
				builder.append(c);
			}
		}
		String name = builder.toString().trim();
		return name.isEmpty() ? "picture" : name;
	}

	private static void uploadChunk(ServerPlayer player, String id, int offset, byte[] chunk) {
		UploadSession session = UPLOADS.get(player.getUUID());
		if (session == null || !session.id.equals(id) || session.channel == null) {
			return;
		}
		if (offset != session.received || chunk.length <= 0
				|| session.received + chunk.length > session.totalSize) {
			cancelUpload(player.getUUID());
			return;
		}
		try {
			session.channel.position(offset);
			ByteBuffer buffer = ByteBuffer.wrap(chunk);
			while (buffer.hasRemaining()) {
				session.channel.write(buffer);
			}
			session.received += chunk.length;
		} catch (Exception e) {
			MzycTransit.LOGGER.warn("failed to write picture upload chunk {}", id, e);
			cancelUpload(player.getUUID());
		}
	}

	private static void finishUpload(ServerPlayer player, String id) {
		UploadSession session = UPLOADS.get(player.getUUID());
		if (session == null || !session.id.equals(id)) {
			return;
		}
		UPLOADS.remove(player.getUUID());
		closeQuietly(session.channel);
		if (session.received != session.totalSize) {
			deleteQuietly(session.tempFile);
			return;
		}
		MinecraftServer server = player.serverLevel().getServer();
		Path dir = PictureData.importDirectory(server);
		String fileName = session.id + "." + session.ext;
		Path target = dir.resolve(fileName);
		try {
			Files.createDirectories(dir);
			Files.move(session.tempFile, target, StandardCopyOption.REPLACE_EXISTING);
		} catch (Exception e) {
			MzycTransit.LOGGER.warn("failed to finish picture upload {}", id, e);
			deleteQuietly(session.tempFile);
			return;
		}
		PictureData data = PictureData.get(server);
		data.addImported(new PictureData.ImportedMedia(session.id, fileName, session.name,
				session.video, System.currentTimeMillis()));
		syncAll(server, data);
	}

	private static void cancelUpload(UUID owner) {
		UploadSession session = UPLOADS.remove(owner);
		if (session != null) {
			closeQuietly(session.channel);
			deleteQuietly(session.tempFile);
		}
	}

	private static void closeQuietly(FileChannel channel) {
		if (channel != null) {
			try {
				channel.close();
			} catch (IOException ignored) {
			}
		}
	}

	private static void deleteQuietly(Path path) {
		if (path != null) {
			try {
				Files.deleteIfExists(path);
			} catch (Exception ignored) {
			}
		}
	}

	// ------------------------------------------------------------------ 下载导入媒体

	private static void sendImportedMedia(ServerPlayer player, String mediaId) {
		MinecraftServer server = player.serverLevel().getServer();
		PictureData data = PictureData.get(server);
		PictureData.ImportedMedia media = data.findImported(mediaId);
		if (media == null) {
			return;
		}
		Path file = PictureData.importDirectory(server).resolve(media.file());
		byte[] bytes;
		try {
			if (!Files.isRegularFile(file)) {
				return;
			}
			long size = Files.size(file);
			if (size <= 0 || size > MAX_MEDIA_BYTES) {
				return;
			}
			bytes = Files.readAllBytes(file);
		} catch (Exception e) {
			MzycTransit.LOGGER.warn("failed to read imported picture {}", mediaId, e);
			return;
		}
		int total = bytes.length;
		int offset = 0;
		while (offset < total) {
			int len = Math.min(DOWNLOAD_CHUNK_SIZE, total - offset);
			FriendlyByteBuf buf = PacketByteBufs.create();
			buf.writeUtf(mediaId);
			buf.writeVarInt(total);
			buf.writeVarInt(offset);
			// 与 readByteArray 对应：VarInt 长度 + 原始字节；直接写切片，避免每块额外复制一次
			buf.writeVarInt(len);
			buf.writeBytes(bytes, offset, len);
			ServerPlayNetworking.send(player, MEDIA_CHUNK_CHANNEL, buf);
			offset += len;
		}
	}

	// ------------------------------------------------------------------ 同步

	public static void send(ServerPlayer player, PictureData data) {
		FriendlyByteBuf buf = PacketByteBufs.create();
		List<PictureLibrary.Entry> entries = data.libraryEntries();
		buf.writeVarInt(entries.size());
		for (PictureLibrary.Entry entry : entries) {
			buf.writeUtf(entry.id(), 256);
			buf.writeUtf(entry.file(), 256);
			buf.writeUtf(entry.name(), 512);
			buf.writeBoolean(entry.video());
			buf.writeBoolean(entry.builtIn());
			buf.writeLong(entry.addedAt());
			buf.writeVarInt(entry.order());
		}
		Set<String> deleted = data.deletedMedia();
		buf.writeVarInt(deleted.size());
		for (String id : deleted) {
			buf.writeUtf(id, 256);
		}
		List<PictureRecord> records = data.records();
		buf.writeVarInt(records.size());
		for (PictureRecord record : records) {
			record.write(buf);
		}
		ServerPlayNetworking.send(player, SYNC_CHANNEL, buf);
	}

	private static void syncAll(MinecraftServer server, PictureData data) {
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			send(player, data);
		}
	}
}