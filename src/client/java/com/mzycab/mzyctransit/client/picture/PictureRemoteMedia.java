package com.mzycab.mzyctransit.client.picture;

import com.mzycab.mzyctransit.picture.PictureLibrary;
import com.mzycab.mzyctransit.picture.PictureNetworking;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.minecraft.network.FriendlyByteBuf;

import java.io.ByteArrayOutputStream;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * 客户端媒体字节缓存：
 * 内置条目第一次用到时读一份模组资源并缓存；导入条目（服务端存档 MT_Pictures/）第一次用到时向服务端请求，
 * 收到分块后拼成完整字节数组缓存，供缩略图与墙面渲染解码使用。
 */
final class PictureRemoteMedia {
	private static final Map<String, byte[]> READY = new HashMap<>();
	private static final Map<String, ByteArrayOutputStream> BUFFERS = new HashMap<>();
	private static final Map<String, Integer> TOTALS = new HashMap<>();
	private static final Set<String> REQUESTED = new HashSet<>();

	private PictureRemoteMedia() {
	}

	/**
	 * 取媒体字节：内置条目直接读；导入条目若已在缓存返回，若还没下载则发一次请求并返回 null
	 * （调用方看到 null 只需直接返回、不要标 FAILED，下帧字节到了会自动重试）。
	 */
	static byte[] getOrRequest(PictureLibrary.Entry entry) {
		if (entry == null) {
			return null;
		}
		byte[] ready = READY.get(entry.id());
		if (ready != null) {
			return ready;
		}
		if (entry.builtIn()) {
			// 内置媒体也缓存一份字节，墙面与缩略图共用，避免重复读 jar 资源
			byte[] builtIn = PictureLibrary.read(entry);
			if (builtIn != null) {
				READY.put(entry.id(), builtIn);
			}
			return builtIn;
		}
		if (REQUESTED.add(entry.id())) {
			FriendlyByteBuf buf = PacketByteBufs.create();
			buf.writeUtf(entry.id(), 256);
			ClientPlayNetworking.send(PictureNetworking.REQUEST_MEDIA_CHANNEL, buf);
		}
		return null;
	}

	/** 收到一段媒体字节（客户端主线程调用）；收满后放进 READY。 */
	static void onChunk(String id, int total, int offset, byte[] data) {
		if (id == null || id.isEmpty() || total <= 0 || total > PictureNetworking.MAX_MEDIA_BYTES
				|| offset < 0 || data == null || data.length <= 0 || offset + data.length > total) {
			return;
		}
		ByteArrayOutputStream out = BUFFERS.get(id);
		if (out == null) {
			if (offset != 0) {
				return;
			}
			out = new ByteArrayOutputStream(total);
			BUFFERS.put(id, out);
			TOTALS.put(id, total);
		} else if (out.size() != offset) {
			return;
		}
		out.write(data, 0, data.length);
		if (out.size() >= total) {
			READY.put(id, out.toByteArray());
			BUFFERS.remove(id);
			TOTALS.remove(id);
			REQUESTED.remove(id);
		}
	}

	static void retainIds(Set<String> validIds) {
		READY.keySet().removeIf(id -> !validIds.contains(id));
		BUFFERS.keySet().removeIf(id -> !validIds.contains(id));
		TOTALS.keySet().removeIf(id -> !validIds.contains(id));
		REQUESTED.removeIf(id -> !validIds.contains(id));
	}

	static void clearAll() {
		READY.clear();
		BUFFERS.clear();
		TOTALS.clear();
		REQUESTED.clear();
	}
}