package com.mzycab.mzyctransit.net;

import com.mzycab.mzyctransit.MzycTransit;
import io.netty.buffer.Unpooled;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload.Type;

public final class RawPayload implements CustomPacketPayload {
   private final Type<RawPayload> type;
   private final byte[] data;

   private RawPayload(Type<RawPayload> type, byte[] data) {
      this.type = type;
      this.data = data;
   }

   public static Type<RawPayload> type(String path) {
      return new Type(MzycTransit.id(path));
   }

   public static StreamCodec<RegistryFriendlyByteBuf, RawPayload> codec(Type<RawPayload> type) {
      return StreamCodec.of((buf, payload) -> buf.writeBytes(payload.data), buf -> {
         byte[] bytes = new byte[buf.readableBytes()];
         buf.readBytes(bytes);
         return new RawPayload(type, bytes);
      });
   }

   public static void registerC2S(Type<RawPayload> type) {
      PayloadTypeRegistry.serverboundPlay().register(type, codec(type));
   }

   public static void registerS2C(Type<RawPayload> type) {
      PayloadTypeRegistry.clientboundPlay().register(type, codec(type));
   }

   public static RawPayload of(Type<RawPayload> type, FriendlyByteBuf buf) {
      byte[] bytes = new byte[buf.readableBytes()];
      buf.readBytes(bytes);
      return new RawPayload(type, bytes);
   }

   public static RawPayload empty(Type<RawPayload> type) {
      return new RawPayload(type, new byte[0]);
   }

   public FriendlyByteBuf buf() {
      return new FriendlyByteBuf(Unpooled.wrappedBuffer(this.data));
   }

   public Type<RawPayload> type() {
      return this.type;
   }
}
