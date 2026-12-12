package com.mzycab.mzyctransit.client;

import com.mzycab.mzyctransit.block.Display;
import com.mzycab.mzyctransit.traffic.CustomPhaseData;
import com.mzycab.mzyctransit.traffic.CustomPhaseJunction;
import com.mzycab.mzyctransit.traffic.CustomPhaseNetworking;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;

import java.util.List;

/**
 * 客户端手里的路口表：服务端每次改动都会整份推下来，这里整体替换。
 *
 * <p>渲染红绿灯与地图界面都只读这份副本，不直接碰服务端存档。</p>
 */
public final class CustomPhaseClientData {
	/** 路口表所属维度。存 ResourceLocation 而不是字符串：渲染每帧都要比对，字符串每次都要新建。 */
	private static ResourceLocation dimension = null;
	private static CustomPhaseData data = new CustomPhaseData();
	/** 每收到一次整份路口表就加一，界面靠它判断手里的副本过期了没有。 */
	private static int revision;

	private CustomPhaseClientData() {
	}

	public static void init() {
		ClientPlayNetworking.registerGlobalReceiver(CustomPhaseNetworking.SYNC_CHANNEL,
				(payload, context) -> {
					net.minecraft.network.FriendlyByteBuf buf = payload.buf();
					String dim = buf.readUtf(128);
					ResourceLocation dimId = ResourceLocation.tryParse(dim);
					CustomPhaseData incoming = CustomPhaseData.read(buf);
					context.client().execute(() -> {
						dimension = dimId;
						data = incoming;
						revision++;
					});
				});
	}

	public static int revision() {
		return revision;
	}

	public static List<CustomPhaseJunction> junctions() {
		return data.junctions();
	}

	/** 本维度的避让区间（独立于路口的一级对象）。 */
	public static List<CustomPhaseJunction.AvoidZone> zones() {
		return data.zones();
	}

	public static CustomPhaseData data() {
		return data;
	}

	/** 本维度里的路口表；维度对不上就当没有。 */
	public static CustomPhaseData dataOf(Level level) {
		if (level == null || !level.dimension().location().equals(dimension)) {
			return null;
		}
		return data;
	}

	/**
	 * 某盏灯被路口相位接管时的显示形态；没有接管返回 null（灯按自身预设走）。
	 */
	public static Display displayAt(Level level, BlockPos pos, long gameTime) {
		CustomPhaseData current = dataOf(level);
		if (current == null) {
			return null;
		}
		return current.displayAt(pos, gameTime);
	}

	/** 某盏灯当前绿灯段还剩多少 tick；没有路口接管返回 {@code -1}。 */
	public static int greenRemainingAt(Level level, BlockPos pos, long gameTime) {
		CustomPhaseData current = dataOf(level);
		if (current == null) {
			return -1;
		}
		return current.greenRemainingAt(pos, gameTime);
	}

	public static void sendCreate(CustomPhaseJunction junction) {
		send(CustomPhaseNetworking.OP_CREATE, junction, -1);
	}

	public static void sendUpdate(CustomPhaseJunction junction) {
		send(CustomPhaseNetworking.OP_UPDATE, junction, -1);
	}

	public static void sendDelete(int id) {
		send(CustomPhaseNetworking.OP_DELETE, null, id);
	}

	// ---------------------------------------------------------------- 避让区间（不挂路口）

	public static void sendZoneCreate(CustomPhaseJunction.AvoidZone zone) {
		sendZone(CustomPhaseNetworking.OP_ZONE_CREATE, zone);
	}

	public static void sendZoneUpdate(CustomPhaseJunction.AvoidZone zone) {
		sendZone(CustomPhaseNetworking.OP_ZONE_UPDATE, zone);
	}

	public static void sendZoneDelete(int id) {
		FriendlyByteBuf buf = PacketByteBufs.create();
		buf.writeVarInt(CustomPhaseNetworking.OP_ZONE_DELETE);
		buf.writeVarInt(id);
		ClientPlayNetworking.send(
				com.mzycab.mzyctransit.net.RawPayload.of(CustomPhaseNetworking.ACTION_CHANNEL, buf));
	}

	private static void sendZone(int op, CustomPhaseJunction.AvoidZone zone) {
		FriendlyByteBuf buf = PacketByteBufs.create();
		buf.writeVarInt(op);
		zone.write(buf);
		ClientPlayNetworking.send(
				com.mzycab.mzyctransit.net.RawPayload.of(CustomPhaseNetworking.ACTION_CHANNEL, buf));
	}

	private static void send(int op, CustomPhaseJunction junction, int id) {
		FriendlyByteBuf buf = PacketByteBufs.create();
		buf.writeVarInt(op);
		if (op == CustomPhaseNetworking.OP_DELETE) {
			buf.writeVarInt(id);
		} else {
			junction.write(buf);
		}
		ClientPlayNetworking.send(
				com.mzycab.mzyctransit.net.RawPayload.of(CustomPhaseNetworking.ACTION_CHANNEL, buf));
	}
}
