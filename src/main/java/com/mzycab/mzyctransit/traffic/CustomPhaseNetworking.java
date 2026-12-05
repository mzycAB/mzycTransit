package com.mzycab.mzyctransit.traffic;

import com.mzycab.mzyctransit.MzycTransit;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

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
	public static final ResourceLocation ACTION_CHANNEL = MzycTransit.id("custom_phase_action");
	public static final ResourceLocation SYNC_CHANNEL = MzycTransit.id("custom_phase_sync");

	public static final int OP_CREATE = 0;
	public static final int OP_UPDATE = 1;
	public static final int OP_DELETE = 2;

	private static final int MAX_JUNCTIONS = 128;
	private static final int MAX_SIDE = 128;
	private static final double MAX_EDIT_DISTANCE = 256.0D;

	/** 上次给每个玩家发过哪个维度的路口表；换维度时重发一次。 */
	private static final Map<UUID, ResourceLocation> LAST_DIMENSION = new HashMap<>();

	private CustomPhaseNetworking() {
	}

	public static void init() {
		ServerPlayNetworking.registerGlobalReceiver(ACTION_CHANNEL, (server, player, handler, buf, sender) -> {
			int op = buf.readVarInt();
			int id = op == OP_DELETE ? buf.readVarInt() : -1;
			CustomPhaseJunction incoming = op == OP_DELETE ? null : CustomPhaseJunction.read(buf);
			server.execute(() -> apply(player, op, id, incoming));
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

	private static void apply(ServerPlayer player, int op, int id, CustomPhaseJunction incoming) {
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
		}

		if (changed) {
			data.setDirty(true);
			broadcast(player.server);
		}
	}

	/**
	 * 把客户端发来的路口收拾干净：裁掉越界灯位、钳制时长、限制名字长度。
	 *
	 * @return 结构合法（范围不太大、玩家在附近）时返回 true
	 */
	private static boolean sanitize(ServerPlayer player, CustomPhaseJunction junction) {
		if (junction.width() > MAX_SIDE || junction.depth() > MAX_SIDE) {
			return false;
		}
		Vec3 center = Vec3.atCenterOf(new BlockPos(
				(junction.minX() + junction.maxX()) / 2, player.getBlockY(), (junction.minZ() + junction.maxZ()) / 2));
		if (player.position().distanceToSqr(center) > MAX_EDIT_DISTANCE * MAX_EDIT_DISTANCE) {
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
		buf.writeUtf(level.dimension().location().toString(), 128);
		data.write(buf);
		ServerPlayNetworking.send(player, SYNC_CHANNEL, buf);
	}
}
