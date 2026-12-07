package com.mzycab.mzyctransit.net;

import com.mzycab.mzyctransit.MzycTransit;
import io.netty.buffer.Unpooled;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;

import java.util.HashMap;
import java.util.Map;

/**
 * 本模组唯一的 Forge 网络通道。
 *
 * <p>Fabric 版每个逻辑通道（点击、同步、四连点预览……）是独立的 {@code ResourceLocation}；
 * Forge 这边把它们装进一条 {@code SimpleChannel}，由 {@link RawPacket} 带上逻辑通道名转发，
 * 这样各子系统的收发包代码不用重写：仍然按通道名注册接收端、按通道名发
 * {@link FriendlyByteBuf}。</p>
 *
 * <p>接收端在主线程回调，与服务端 / 客户端方块操作的要求一致。</p>
 */
public final class MzycNetwork {
	private static final String PROTOCOL = "1";

	private static final SimpleChannel CHANNEL = NetworkRegistry.ChannelBuilder
			.named(new ResourceLocation(MzycTransit.MOD_ID, "main"))
			.networkProtocolVersion(() -> PROTOCOL)
			// 允许原版客户端连进来：本模组的功能在对方没装时静默失效即可
			.clientAcceptedVersions(NetworkRegistry.acceptMissingOr(PROTOCOL))
			.serverAcceptedVersions(NetworkRegistry.acceptMissingOr(PROTOCOL))
			.simpleChannel();

	/** 一条消息：逻辑通道 + 原始负载。 */
	public record RawPacket(ResourceLocation channel, byte[] data) {
	}

	/** 服务端接收端：已经切回主线程。 */
	public interface ServerHandler {
		void handle(ServerPlayer player, FriendlyByteBuf buf);
	}

	/** 客户端接收端：已经切回主线程。 */
	public interface ClientHandler {
		void handle(FriendlyByteBuf buf);
	}

	private static final Map<ResourceLocation, ServerHandler> SERVER = new HashMap<>();
	private static final Map<ResourceLocation, ClientHandler> CLIENT = new HashMap<>();

	private static boolean initialized;

	private MzycNetwork() {
	}

	/** 在模组构造阶段调用一次。 */
	public static void init() {
		if (initialized) {
			return;
		}
		initialized = true;
		CHANNEL.messageBuilder(RawPacket.class, 0)
				.encoder((packet, buf) -> {
					buf.writeResourceLocation(packet.channel());
					buf.writeByteArray(packet.data());
				})
				.decoder(buf -> new RawPacket(buf.readResourceLocation(), buf.readByteArray()))
				.consumer((java.util.function.BiConsumer<RawPacket, java.util.function.Supplier<net.minecraftforge.network.NetworkEvent.Context>>) (packet, context) -> context.get().enqueueWork(() -> {
					context.get().setPacketHandled(true);
					ServerPlayer sender = context.get().getSender();
					if (sender != null) {
						ServerHandler handler = SERVER.get(packet.channel());
						if (handler != null) {
							handler.handle(sender, new FriendlyByteBuf(Unpooled.wrappedBuffer(packet.data())));
						}
					} else {
						ClientHandler handler = CLIENT.get(packet.channel());
						if (handler != null) {
							handler.handle(new FriendlyByteBuf(Unpooled.wrappedBuffer(packet.data())));
						}
					}
				}))
				.add();
	}

	/** 服务端接收端。 */
	public static void registerServer(ResourceLocation channel, ServerHandler handler) {
		SERVER.put(channel, handler);
	}

	/** 客户端接收端。 */
	public static void registerClient(ResourceLocation channel, ClientHandler handler) {
		CLIENT.put(channel, handler);
	}

	/** 新建一个待写的缓冲（取代 Fabric 的 {@code PacketByteBufs.create()}）。 */
	public static FriendlyByteBuf buf() {
		return new FriendlyByteBuf(Unpooled.buffer());
	}

	/** 发给某个玩家。 */
	public static void sendToPlayer(ServerPlayer player, ResourceLocation channel, FriendlyByteBuf buf) {
		byte[] data = readAll(buf);
		CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), new RawPacket(channel, data));
	}

	/** 发往服务端。 */
	public static void sendToServer(ResourceLocation channel, FriendlyByteBuf buf) {
		byte[] data = readAll(buf);
		CHANNEL.sendToServer(new RawPacket(channel, data));
	}

	private static byte[] readAll(FriendlyByteBuf buf) {
		byte[] data = new byte[buf.readableBytes()];
		buf.readBytes(data);
		return data;
	}
}
