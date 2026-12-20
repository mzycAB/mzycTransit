package com.mzycab.mzyctransit.client.picture;

import com.mzycab.mzyctransit.picture.PictureNetworking;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.minecraft.client.Minecraft;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * 图库界面点「+」后，在游戏内文件浏览器里选中图片 / 视频后的上传流程：
 * 后台读字节 → 发 UPLOAD_START（名字 / 扩展名 / 大小）→ 等 UPLOAD_ACCEPT 拿到 id
 * → 每个客户端 tick 发若干 16KB 分块 → 发 UPLOAD_FINISH；服务端存到存档 MT_Pictures/ 后广播图库。
 *
 * <p>不使用 AWT / Swing 窗口（部分启动器以 headless 模式启动 JVM 会抛 HeadlessException 崩溃），
 * 文件选择放在纯 Minecraft 界面的 {@link PictureFileBrowserScreen}。</p>
 */
public final class PictureUploadClient {
	private static final int CHUNKS_PER_TICK = 8;
	private static final ExecutorService IO_EXECUTOR = Executors.newSingleThreadExecutor(runnable -> {
		Thread thread = new Thread(runnable, "mzycTransit-picture-upload");
		thread.setDaemon(true);
		return thread;
	});

	private static boolean busy;
	private static boolean waitingAccept;
	private static String uploadId;
	private static byte[] data;
	private static int offset;
	/** 多选导入时排队等待逐个上传的文件。 */
	private static final ArrayDeque<File> PENDING = new ArrayDeque<>();

	private PictureUploadClient() {
	}

	public static void init() {
		ClientPlayNetworking.registerGlobalReceiver(PictureNetworking.UPLOAD_ACCEPT_CHANNEL,
				(client, handler, buf, sender) -> {
					String id = buf.readUtf(128);
					client.execute(() -> onAccept(id));
				});
		ClientTickEvents.END_CLIENT_TICK.register(PictureUploadClient::tick);
	}

	static boolean isBusy() {
		return busy;
	}

	/** 文件浏览器选中单个文件后调用：校验扩展名 / 大小，后台读字节并分块上传。 */
	static void uploadFile(File selected) {
		if (selected != null) {
			uploadFiles(List.of(selected));
		}
	}

	/** 文件浏览器框选多个文件后调用：按顺序逐个上传（当前正在传的传完后自动开始下一个）。 */
	static void uploadFiles(List<File> selectedFiles) {
		if (busy || selectedFiles == null || selectedFiles.isEmpty()) {
			return;
		}
		PENDING.clear();
		PENDING.addAll(selectedFiles);
		startNext();
	}

	private static void startNext() {
		if (busy) {
			return;
		}
		while (!PENDING.isEmpty()) {
			File selected = PENDING.pollFirst();
			if (selected == null) {
				continue;
			}
			String fileName = selected.getName();
			int dot = fileName.lastIndexOf('.');
			if (dot <= 0 || dot >= fileName.length() - 1) {
				error("message.mzyctransit.picture.unsupported");
				continue;
			}
			String ext = fileName.substring(dot + 1).toLowerCase(Locale.ROOT);
			String baseName = fileName.substring(0, dot);
			if (!PictureNetworking.isSupportedExtension(ext)) {
				error("message.mzyctransit.picture.unsupported");
				continue;
			}
			if (selected.length() <= 0 || selected.length() > PictureNetworking.MAX_MEDIA_BYTES) {
				error("message.mzyctransit.picture.too_large");
				continue;
			}
			busy = true;
			waitingAccept = false;
			uploadId = null;
			data = null;
			offset = 0;
			Path path = selected.toPath();
			IO_EXECUTOR.submit(() -> {
				try {
					byte[] bytes = Files.readAllBytes(path);
					Minecraft.getInstance().execute(() -> beginUpload(baseName, ext, bytes));
				} catch (Exception e) {
					Minecraft.getInstance().execute(() -> {
						reset();
						error("message.mzyctransit.picture.import_failed");
						startNext();
					});
				}
			});
			return;
		}
	}

	private static void beginUpload(String name, String ext, byte[] bytes) {
		if (Minecraft.getInstance().getConnection() == null) {
			reset();
			PENDING.clear();
			return;
		}
		if (bytes == null || bytes.length == 0 || bytes.length > PictureNetworking.MAX_MEDIA_BYTES) {
			reset();
			error("message.mzyctransit.picture.too_large");
			startNext();
			return;
		}
		if (name.length() > 48) {
			name = name.substring(0, 48);
		}
		data = bytes;
		offset = 0;
		waitingAccept = true;
		uploadId = null;
		FriendlyByteBuf buf = PacketByteBufs.create();
		buf.writeUtf(name, 512);
		buf.writeUtf(ext, 16);
		buf.writeVarInt(bytes.length);
		ClientPlayNetworking.send(PictureNetworking.UPLOAD_START_CHANNEL, buf);
	}

	private static void onAccept(String id) {
		if (!waitingAccept) {
			return;
		}
		waitingAccept = false;
		if (id == null || id.isEmpty()) {
			reset();
			error("message.mzyctransit.picture.import_failed");
			startNext();
			return;
		}
		uploadId = id;
	}

	private static void tick(Minecraft minecraft) {
		if (!busy || waitingAccept || uploadId == null || data == null) {
			return;
		}
		if (ClientPlayNetworking.getSendable() == null) {
			reset();
			PENDING.clear();
			return;
		}
		int sent = 0;
		while (offset < data.length && sent < CHUNKS_PER_TICK) {
			int len = Math.min(PictureNetworking.UPLOAD_CHUNK_SIZE, data.length - offset);
			FriendlyByteBuf buf = PacketByteBufs.create();
			buf.writeUtf(uploadId, 128);
			buf.writeVarInt(offset);
			buf.writeBytes(data, offset, len);
			ClientPlayNetworking.send(PictureNetworking.UPLOAD_CHUNK_CHANNEL, buf);
			offset += len;
			sent++;
		}
		if (offset >= data.length) {
			FriendlyByteBuf buf = PacketByteBufs.create();
			buf.writeUtf(uploadId, 128);
			ClientPlayNetworking.send(PictureNetworking.UPLOAD_FINISH_CHANNEL, buf);
			reset();
			startNext();
		}
	}

	private static void reset() {
		busy = false;
		waitingAccept = false;
		uploadId = null;
		data = null;
		offset = 0;
	}

	private static void error(String key) {
		Minecraft minecraft = Minecraft.getInstance();
		if (minecraft.player != null) {
			minecraft.player.displayClientMessage(Component.translatable(key), true);
		}
	}
}