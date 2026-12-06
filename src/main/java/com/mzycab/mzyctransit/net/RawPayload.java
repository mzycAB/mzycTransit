package com.mzycab.mzyctransit.net;

import com.mzycab.mzyctransit.MzycTransit;
import io.netty.buffer.Unpooled;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * 原始字节负载：1.21 起 Fabric 只接受 {@link CustomPacketPayload}，通道不再是一个裸的
 * {@code ResourceLocation}。本类把原来自定义的 {@link FriendlyByteBuf} 整体塞进一个通用负载，
 * 收发两端仍按原来的读写顺序解析，各模块只把“通道常量 + 回调形参”换掉即可。
 *
 * <p>每个通道各自一个 {@link CustomPacketPayload.Type}；{@link #codec} 解码时把整个负载字节
 * 原样读成数组，因此服务端/客户端都能用 {@link #buf()} 重新开一个缓冲区按旧格式读。</p>
 */
public final class RawPayload implements CustomPacketPayload {
	private final CustomPacketPayload.Type<RawPayload> type;
	private final byte[] data;

	private RawPayload(CustomPacketPayload.Type<RawPayload> type, byte[] data) {
		this.type = type;
		this.data = data;
	}

	/** 建一个通道类型：{@code path} 拼在本模组命名空间下。 */
	public static CustomPacketPayload.Type<RawPayload> type(String path) {
		return new CustomPacketPayload.Type<>(MzycTransit.id(path));
	}

	public static StreamCodec<RegistryFriendlyByteBuf, RawPayload> codec(CustomPacketPayload.Type<RawPayload> type) {
		return StreamCodec.of(
				(buf, payload) -> buf.writeBytes(payload.data),
				buf -> {
					byte[] bytes = new byte[buf.readableBytes()];
					buf.readBytes(bytes);
					return new RawPayload(type, bytes);
				});
	}

	/** 客户端 → 服务端通道的类型登记（两侧都要在初始化时调一次）。 */
	public static void registerC2S(CustomPacketPayload.Type<RawPayload> type) {
		PayloadTypeRegistry.playC2S().register(type, codec(type));
	}

	/** 服务端 → 客户端通道的类型登记。 */
	public static void registerS2C(CustomPacketPayload.Type<RawPayload> type) {
		PayloadTypeRegistry.playS2C().register(type, codec(type));
	}

	/** 把已经写好的缓冲区包成负载。 */
	public static RawPayload of(CustomPacketPayload.Type<RawPayload> type, FriendlyByteBuf buf) {
		byte[] bytes = new byte[buf.readableBytes()];
		buf.readBytes(bytes);
		return new RawPayload(type, bytes);
	}

	/** 空负载（只需要“点一下”的请求）。 */
	public static RawPayload empty(CustomPacketPayload.Type<RawPayload> type) {
		return new RawPayload(type, new byte[0]);
	}

	/** 按原格式读取负载内容的新缓冲区。 */
	public FriendlyByteBuf buf() {
		return new FriendlyByteBuf(Unpooled.wrappedBuffer(this.data));
	}

	@Override
	public CustomPacketPayload.Type<RawPayload> type() {
		return this.type;
	}
}
