package com.mzycab.mzyctransit.traffic;


import com.mzycab.mzyctransit.phase6.DimensionIds;
import com.mzycab.mzyctransit.net.RawPayload;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * 自定义相位板的网络层：
 * <ul>
 *   <li>C2S {@link #ACTION_CHANNEL}：新建 / 更新 / 删除一个路口；</li>
 *   <li>S2C {@link #SYNC_CHANNEL}：整份路口表（按玩家所在维度），进服与每次改动后各发一次。</li>
 * </ul>
 *
 * <p>服务端只做三件事：校验范围、落盘、广播。任何失败都静默丢弃，不往聊天栏输出。</p>
 */
public final class CustomPhaseNetworking {
	public static final CustomPacketPayload.Type<RawPayload> ACTION_CHANNEL = RawPayload.type("custom_phase_action");
	public static final CustomPacketPayload.Type<RawPayload> SYNC_CHANNEL = RawPayload.type("custom_phase_sync");

	public static final int OP_CREATE = 0;
	public static final int OP_UPDATE = 1;
	public static final int OP_DELETE = 2;
	/** 避让区间：独立于路口的一级对象（不是路口的子项）。 */
	public static final int OP_ZONE_CREATE = 3;
	public static final int OP_ZONE_UPDATE = 4;
	public static final int OP_ZONE_DELETE = 5;

	private static final int MAX_JUNCTIONS = 128;
	private static final double MAX_EDIT_DISTANCE = 256.0D;

	/** 上次给每个玩家发过哪个维度的路口表；换维度时重发一次。 */
	private static final Map<UUID, ResourceLocation> LAST_DIMENSION = new HashMap<>();

	private CustomPhaseNetworking() {
	}

	public static void init() {
		RawPayload.registerC2S(ACTION_CHANNEL);
		RawPayload.registerS2C(SYNC_CHANNEL);
		ServerPlayNetworking.registerGlobalReceiver(ACTION_CHANNEL, (payload, context) -> {
			FriendlyByteBuf buf = payload.buf();
			int op = buf.readVarInt();
			int id = -1;
			CustomPhaseJunction incoming = null;
			CustomPhaseJunction.AvoidZone zone = null;
			switch (op) {
				case OP_DELETE, OP_ZONE_DELETE -> id = buf.readVarInt();
				case OP_CREATE, OP_UPDATE -> incoming = CustomPhaseJunction.read(buf);
				case OP_ZONE_CREATE, OP_ZONE_UPDATE -> zone = CustomPhaseJunction.AvoidZone.read(buf);
				default -> {
				}
			}
			final int finalOp = op;
			final int finalId = id;
			final CustomPhaseJunction junction = incoming;
			final CustomPhaseJunction.AvoidZone incomingZone = zone;
			ServerPlayer player = context.player();
			context.server().execute(() -> apply(player, finalOp, finalId, junction, incomingZone));
		});

		ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> {
			ServerPlayer player = handler.player;
			if (player.level() instanceof ServerLevel level) {
				LAST_DIMENSION.put(player.getUUID(), level.dimension().location());
				send(player, level, CustomPhaseData.get(level));
			}
		});

		// 换维度后客户端手里的还是上一个维度的路口表，这里按“维度变了”补发一次。
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			for (ServerPlayer player : server.getPlayerList().getPlayers()) {
				if (!(player.level() instanceof ServerLevel level)) {
					continue;
				}
				ResourceLocation dimension = level.dimension().location();
				if (!dimension.equals(LAST_DIMENSION.get(player.getUUID()))) {
					LAST_DIMENSION.put(player.getUUID(), dimension);
					send(player, level, CustomPhaseData.get(level));
				}
			}
		});

		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) ->
				LAST_DIMENSION.remove(handler.player.getUUID()));
	}

	private static void apply(ServerPlayer player, int op, int id, CustomPhaseJunction incoming,
			CustomPhaseJunction.AvoidZone incomingZone) {
		if (!(player.level() instanceof ServerLevel level)) {
			return;
		}
		CustomPhaseData data = CustomPhaseData.get(level);
		boolean changed = false;

		if (op == OP_DELETE) {
			changed = data.remove(id);
		} else if (op == OP_CREATE) {
			if (incoming != null && data.junctions().size() < MAX_JUNCTIONS && sanitize(player, incoming)) {
				incoming.setId(data.allocateId());
				data.add(incoming);
				changed = true;
			}
		} else if (op == OP_UPDATE) {
			// 更新的目标 id 在路口结构体里（write 的第一个字段），不能指望外层 id
			CustomPhaseJunction existing = incoming == null ? null : data.byId(incoming.id());
			if (existing != null && sanitize(player, incoming)) {
				incoming.setId(existing.id());
				int index = data.junctions().indexOf(existing);
				if (index >= 0) {
					data.junctions().set(index, incoming);
					data.setDirty(true);
					changed = true;
				}
			}
		} else if (op == OP_ZONE_DELETE) {
			changed = data.removeZone(id);
		} else if (op == OP_ZONE_CREATE) {
			if (incomingZone != null && data.zones().size() < CustomPhaseJunction.MAX_AVOID_ZONES
					&& sanitizeZone(player, incomingZone)) {
				incomingZone.setId(data.allocateZoneId());
				data.addZone(incomingZone);
				changed = true;
			}
		} else if (op == OP_ZONE_UPDATE) {
			CustomPhaseJunction.AvoidZone existing = incomingZone == null ? null : data.zoneById(incomingZone.id());
			if (existing != null && sanitizeZone(player, incomingZone)) {
				incomingZone.setId(existing.id());
				int index = data.zones().indexOf(existing);
				if (index >= 0) {
					data.zones().set(index, incomingZone);
					data.setDirty(true);
					changed = true;
				}
			}
		}

		if (changed) {
			data.setDirty(true);
			broadcast(player.server);
		}
	}

	/** 避让区间只校验“离玩家不太远 + 名字长度”，它不依赖任何路口。 */
	private static boolean sanitizeZone(ServerPlayer player, CustomPhaseJunction.AvoidZone zone) {
		final double dx = Math.max(0.0, Math.max(zone.minX() - player.getX(),
				player.getX() - (zone.maxX() + 1)));
		final double dz = Math.max(0.0, Math.max(zone.minZ() - player.getZ(),
				player.getZ() - (zone.maxZ() + 1)));
		if (dx * dx + dz * dz > MAX_EDIT_DISTANCE * MAX_EDIT_DISTANCE) {
			return false;
		}
		String name = zone.name() == null ? "" : zone.name().trim();
		if (name.isEmpty()) {
			name = "避让区间";
		}
		zone.setName(name.length() > 32 ? name.substring(0, 32) : name);
		return true;
	}

	/**
	 * 把客户端发来的路口收拾干净：裁掉越界灯位、钳制时长、限制名字长度。
	 *
	 * <p>路口范围本身不设大小上限：只要求矩形离玩家不太远（按矩形最近的一格算，
	 * 玩家站在路口里时距离是 0），避免有人在几千格外遥控改相位。</p>
	 *
	 * @return 结构合法（玩家在附近）时返回 true
	 */
	private static boolean sanitize(ServerPlayer player, CustomPhaseJunction junction) {
		// 玩家到矩形最近一格的横向距离：大路口也让站在边上的玩家能保存
		final double dx = Math.max(0.0, Math.max(junction.minX() - player.getX(),
				player.getX() - (junction.maxX() + 1)));
		final double dz = Math.max(0.0, Math.max(junction.minZ() - player.getZ(),
				player.getZ() - (junction.maxZ() + 1)));
		if (dx * dx + dz * dz > MAX_EDIT_DISTANCE * MAX_EDIT_DISTANCE) {
			return false;
		}
		String name = junction.name() == null ? "" : junction.name().trim();
		if (name.isEmpty()) {
			name = "路口";
		}
		junction.setName(name.length() > 32 ? name.substring(0, 32) : name);
		if (junction.phases().size() > CustomPhaseJunction.MAX_PHASES) {
			return false;
		}
		for (int i = 0; i < junction.phases().size(); i++) {
			CustomPhaseJunction.Phase phase = junction.phases().get(i);
			String phaseName = phase.name() == null ? "" : phase.name().trim();
			if (phaseName.isEmpty()) {
				phaseName = "相位" + (i + 1);
			}
			phase.setName(phaseName.length() > 32 ? phaseName.substring(0, 32) : phaseName);
			Set<Long> green = phase.green();
			green.removeIf(key -> !junction.contains(CustomPhaseJunction.keyX(key), CustomPhaseJunction.keyZ(key)));
		}
		return true;
	}

	/** 给每个在线玩家重发他自己维度的路口表。 */
	public static void broadcast(MinecraftServer server) {
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			if (player.level() instanceof ServerLevel level) {
				send(player, level, CustomPhaseData.get(level));
			}
		}
	}

	private static void send(ServerPlayer player, ServerLevel level, CustomPhaseData data) {
		FriendlyByteBuf buf = PacketByteBufs.create();
		buf.writeUtf(DimensionIds.of(level), 128);
		data.write(buf);
		ServerPlayNetworking.send(player, RawPayload.of(SYNC_CHANNEL, buf));
	}
}
