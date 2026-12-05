package com.mzycab.mzyctransit.phase6;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mzycab.mzyctransit.MzycTransit;
import com.mzycab.mzyctransit.block.Phase6Light;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.fabricmc.fabric.api.networking.v1.PacketSender;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.ButtonBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.LevelResource;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 相位 6（按钮触发相位）的服务端：按钮分组、触发时刻、人行绿灯时长，以及给客户端的同步。
 *
 * <p><b>分组：</b>一个原版按钮就是一组。用本模组复制的信号连接器先点灯再点按钮（或先点按钮再点灯）
 * 就把这盏灯接进那一组；只有相位 6 的灯能接按钮，相位 1..5 的灯保持原样（它们仍能接 MTR 区间节点）。</p>
 *
 * <p><b>触发：</b>按下按钮时把这一组的触发时刻记成当前世界时间，灯面完全由
 * {@link Phase6Sequence} 按“触发时刻 + 人行绿灯时长”算出来，服务端不需要每 tick 改方块状态，
 * 客户端也不必逐 tick 收包。</p>
 *
 * <p><b>时长：</b>用红绿灯刷子右键这一组里的任意一盏相位 6 灯，改的就是这一组的人行绿灯时长，
 * 所以同组的所有灯一起生效。</p>
 */
public final class Phase6Server {
	public static final ResourceLocation SYNC_CHANNEL = new ResourceLocation(MzycTransit.MOD_ID, "phase6_sync");
	public static final ResourceLocation SET_TIME_CHANNEL = new ResourceLocation(MzycTransit.MOD_ID,
			"phase6_set_time");
	/** 客户端进来后主动要一次全表：万一 JOIN 那一刻的推送丢了，也不至于一直空着。 */
	public static final ResourceLocation REQUEST_CHANNEL = new ResourceLocation(MzycTransit.MOD_ID,
			"phase6_request");

	private static final List<Group> GROUPS = new ArrayList<>();
	/** 连接器点了灯、等着点按钮（或反过来）。 */
	private static final Map<UUID, BlockPos> PENDING_LIGHT = new HashMap<>();
	private static final Map<UUID, BlockPos> PENDING_BUTTON = new HashMap<>();
	/** “维度 id → 世界”的逐 tick 复用表：内容每 tick 重填，避免 20 次/秒新建 HashMap。 */
	private static final Map<String, ServerLevel> LEVELS = new HashMap<>();

	private static MinecraftServer server;

	private Phase6Server() {
	}

	/** 一个按钮分组。 */
	public static final class Group {
		private final BlockPos button;
		private final String dimension;
		private final List<BlockPos> vehicles = new ArrayList<>();
		private final List<BlockPos> pedestrians = new ArrayList<>();
		private int pedGreenTicks = Phase6Sequence.DEFAULT_PED_GREEN_TICKS;
		private long triggerTime = -1L;
		/** 上一 tick 这颗按钮是不是按下状态：按钮“按下去”的上升沿才是触发点。 */
		private boolean powered;

		private Group(BlockPos button, String dimension) {
			this.button = button;
			this.dimension = dimension;
		}
	}

	public static void init() {
		ServerLifecycleEvents.SERVER_STARTED.register(started -> {
			server = started;
			load(started);
			Phase6Lookup.setServerSource((level, pos) -> {
				Group group = groupAt(level, pos);
				return group == null ? null : new Phase6View(group.pedGreenTicks, group.triggerTime);
			});
			syncAll();
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(stopped -> {
			server = null;
			GROUPS.clear();
			PENDING_LIGHT.clear();
			PENDING_BUTTON.clear();
			LEVELS.clear();
			Phase6Lookup.setServerSource(null);
		});
		ServerPlayConnectionEvents.JOIN.register((handler, sender, joined) -> sendTo(handler.player));
		ServerPlayConnectionEvents.DISCONNECT.register((handler, left) -> {
			PENDING_LIGHT.remove(handler.player.getUUID());
			PENDING_BUTTON.remove(handler.player.getUUID());
		});
		ServerPlayNetworking.registerGlobalReceiver(REQUEST_CHANNEL,
				(MinecraftServer srv, ServerPlayer player, ServerGamePacketListenerImpl handler, FriendlyByteBuf buf,
						PacketSender sender) -> srv.execute(() -> sendTo(player)));
		ServerPlayNetworking.registerGlobalReceiver(SET_TIME_CHANNEL,
				(MinecraftServer srv, ServerPlayer player, ServerGamePacketListenerImpl handler, FriendlyByteBuf buf,
						PacketSender sender) -> {
					BlockPos pos = buf.readBlockPos();
					int seconds = buf.readVarInt();
					srv.execute(() -> setPedGreen(player.level(), pos, seconds * 20,
							player.distanceToSqr(pos.getX() + 0.5D, pos.getY() + 0.5D, pos.getZ() + 0.5D) <= 64.0D * 64.0D));
				});
		// 按下按钮 = 组里那颗按钮的“按下”状态出现上升沿，逐 tick 看一次状态。
		// 这样不管是谁按的（手、箭、红石）都算触发，也不依赖右键事件是否被别的模组吃掉。
		ServerTickEvents.END_SERVER_TICK.register(Phase6Server::pollButtons);
		// 拿着连接器/移除器/红绿灯刷子点按钮是在“连线/调时间”，不能把按钮真的按下去
		// （否则会亮一下、还会给红石信号）。
		UseBlockCallback.EVENT.register((player, level, hand, hitResult) -> {
			BlockState state = level.getBlockState(hitResult.getBlockPos());
			if (!(state.getBlock() instanceof ButtonBlock)) {
				return InteractionResult.PASS;
			}
			ItemStack stack = player.getItemInHand(hand);
			boolean connector = com.mzycab.mzyctransit.mtr.CopiedSignalItems.isModifier(stack);
			boolean brush = stack.is(MzycTransit.TRAFFIC_LIGHT_BRUSH);
			if (!connector && !brush) {
				return InteractionResult.PASS;
			}
			if (level.isClientSide()) {
				if (brush) {
					// 刷子点按钮：这颗按钮就是这一组的记录点，直接开时长界面。
					// 这一下必须在这里吃掉——否则原版会先把按钮按下去（亮一下、给红石信号），
					// 看起来就像“点按钮触发了灯组”。连接器 / 移除器放行，交给 StopBindingClient
					// 报包并返回 SUCCESS 吃掉（本监听器比它先注册，这里一返回非 PASS 它就收不到这次点击）。
					if (MzycTransit.PHASE6_SCREEN_OPENER != null) {
						MzycTransit.PHASE6_SCREEN_OPENER.apply(hitResult.getBlockPos());
					}
					return InteractionResult.SUCCESS;
				}
				return InteractionResult.PASS;
			}
			// 服务端：两样工具都不让按钮真的按下去
			return InteractionResult.SUCCESS;
		});
	}

	/** 连接器点了某一盏灯（相位 6 才会走到这里）：已有待选按钮就直接连起来。 */
	public static void clickLight(ServerPlayer player, BlockPos pos) {
		BlockPos button = PENDING_BUTTON.remove(player.getUUID());
		if (button != null) {
			if (bind(player.level(), pos, button)) {
				PENDING_LIGHT.remove(player.getUUID());
				return;
			}
		}
		PENDING_LIGHT.put(player.getUUID(), pos);
	}

	/** 连接器点了按钮：已有待选灯就直接连起来，否则记下这个按钮等灯。 */
	public static void clickButton(ServerPlayer player, BlockPos pos) {
		BlockPos light = PENDING_LIGHT.remove(player.getUUID());
		if (light != null) {
			if (bind(player.level(), light, pos)) {
				PENDING_BUTTON.remove(player.getUUID());
				return;
			}
		}
		if (player.level().getBlockState(pos).getBlock() instanceof ButtonBlock) {
			PENDING_BUTTON.put(player.getUUID(), pos);
		}
	}

	/** 逐 tick 看每组的按钮：出现“按下去”的上升沿就把这一组的触发时刻记成现在。 */
	private static void pollButtons(MinecraftServer srv) {
		if (GROUPS.isEmpty()) {
			return;
		}
		Map<String, ServerLevel> levels = LEVELS;
		levels.clear();
		for (ServerLevel level : srv.getAllLevels()) {
			levels.put(level.dimension().location().toString(), level);
		}
		boolean dirty = false;
		for (Group group : GROUPS) {
			ServerLevel level = levels.get(group.dimension);
			if (level == null || !level.isLoaded(group.button)) {
				group.powered = false;
				continue;
			}
			BlockState state = level.getBlockState(group.button);
			if (!(state.getBlock() instanceof ButtonBlock)) {
				group.powered = false;
				continue;
			}
			boolean powered = state.getValue(ButtonBlock.POWERED);
			if (powered && !group.powered) {
				// 只有车道灯全是“常绿、无读秒”时才受理这次按下：读秒 / 黄灯 / 人行红灯期间
				// 再按按钮不作数，免得把正在走的序列从头上重来一遍。
				if (canTrigger(group, level)) {
					group.triggerTime = level.getGameTime();
					dirty = true;
				}
			}
			group.powered = powered;
		}
		if (dirty) {
			changed();
		}
	}

	/**
	 * 这一组现在能不能被按钮触发：组里的车道灯必须全部是绿灯、且不在读秒（也就是上一次序列已经走完）。
	 *
	 * <p>组里只接了人行灯、没有车道灯时，按这一组自己的时间线判断，序列走完才受理。</p>
	 */
	private static boolean canTrigger(Group group, ServerLevel level) {
		long now = level.getGameTime();
		boolean anyVehicle = false;
		for (BlockPos pos : group.vehicles) {
			if (!level.isLoaded(pos)) {
				// 区块没加载的灯不参与判定，避免把远处的灯当成“可以触发”
				continue;
			}
			BlockState state = level.getBlockState(pos);
			if (!(state.getBlock() instanceof com.mzycab.mzyctransit.block.TrafficLightC3Block light)
					|| !(state.getBlock() instanceof Phase6Light)) {
				continue;
			}
			anyVehicle = true;
			if (light.phaseAt(level, pos, now) != com.mzycab.mzyctransit.block.Display.GREEN
					|| light.greenRemainingAt(level, pos, now) >= 0) {
				return false;
			}
		}
		return anyVehicle || Phase6Sequence.isIdle(group.pedGreenTicks, group.triggerTime, now);
	}

	/** 用红绿灯刷子改这一组的人行绿灯时长（tick）。 */
	public static void setPedGreen(Level level, BlockPos pos, int ticks, boolean allowed) {
		if (!allowed) {
			return;
		}
		Group group = groupAt(level, pos);
		if (group == null) {
			return;
		}
		group.pedGreenTicks = Phase6Sequence.clampPedGreen(ticks);
		changed();
	}

	/** 查这个位置属于哪个分组（灯或按钮本身都算）。 */
	public static Group groupAt(Level level, BlockPos pos) {
		if (level == null || pos == null) {
			return null;
		}
		String dimension = level.dimension().location().toString();
		for (Group group : GROUPS) {
			if (!group.dimension.equals(dimension)) {
				continue;
			}
			if (group.button.equals(pos) || group.vehicles.contains(pos) || group.pedestrians.contains(pos)) {
				return group;
			}
		}
		return null;
	}

	/** 把一盏灯接进某个按钮的分组；不是相位 6 的灯、或目标不是按钮一律不接。 */
	private static boolean bind(Level level, BlockPos lightPos, BlockPos buttonPos) {
		BlockState lightState = level.getBlockState(lightPos);
		if (!(lightState.getBlock() instanceof Phase6Light marker)) {
			MzycTransit.LOGGER.info("[相位6] 这盏灯不是相位 6，不能接按钮：" + lightPos.toShortString() + " 方块="
					+ net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(lightState.getBlock()));
			return false;
		}
		if (!(level.getBlockState(buttonPos).getBlock() instanceof ButtonBlock)) {
			MzycTransit.LOGGER.info("[相位6] 目标不是按钮：" + buttonPos.toShortString());
			return false;
		}
		String dimension = level.dimension().location().toString();
		Group group = null;
		for (Group candidate : GROUPS) {
			if (candidate.dimension.equals(dimension) && candidate.button.equals(buttonPos)) {
				group = candidate;
				break;
			}
		}
		if (group == null) {
			group = new Group(buttonPos, dimension);
			GROUPS.add(group);
		}
		// 一盏灯只属于一个分组：换按钮时先从旧分组摘干净
		for (Group candidate : GROUPS) {
			candidate.vehicles.remove(lightPos);
			candidate.pedestrians.remove(lightPos);
		}
		if (marker.pedestrian()) {
			group.pedestrians.add(lightPos);
		} else {
			group.vehicles.add(lightPos);
		}
		MzycTransit.LOGGER.info("[相位6] 已把灯 " + lightPos.toShortString() + " 接到按钮 " + buttonPos.toShortString());
		changed();
		return true;
	}

	private static void changed() {
		save();
		syncAll();
	}

	/**
	 * 删除器：把这盏灯从这颗按钮的分组里摘掉，只删“灯 ↔ 按钮”这一条线。
	 *
	 * <p>和 MTR 区间的删线一样：先点红绿灯、再点按钮（顺序反过来也行）就删一条。
	 * 组里一盏灯都不剩时整组一起删掉；别的灯、别的按钮一点不动。</p>
	 *
	 * @return 确实删掉了返回 true
	 */
	public static boolean unbind(Level level, BlockPos lightPos, BlockPos buttonPos) {
		if (level == null || lightPos == null || buttonPos == null) {
			return false;
		}
		String dimension = level.dimension().location().toString();
		for (int i = 0; i < GROUPS.size(); i++) {
			Group group = GROUPS.get(i);
			if (!group.dimension.equals(dimension) || !group.button.equals(buttonPos)) {
				continue;
			}
			boolean removed = group.vehicles.remove(lightPos);
			removed |= group.pedestrians.remove(lightPos);
			if (!removed) {
				MzycTransit.LOGGER.info("[相位6] 这盏灯本来就没接在这颗按钮上：" + lightPos.toShortString() + " ↔ 按钮 "
						+ buttonPos.toShortString());
				return false;
			}
			if (group.vehicles.isEmpty() && group.pedestrians.isEmpty()) {
				GROUPS.remove(i);
			}
			MzycTransit.LOGGER.info("[相位6] 已把灯 " + lightPos.toShortString() + " 从按钮 " + buttonPos.toShortString()
					+ " 上断开");
			changed();
			return true;
		}
		MzycTransit.LOGGER.info("[相位6] 删线失败：按钮 " + buttonPos.toShortString() + " 上没有任何灯分组");
		return false;
	}

	private static void syncAll() {
		if (server == null) {
			return;
		}
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			sendTo(player);
		}
	}

	/** 把全部分组推给一个玩家：数量很少，直接整表同步，客户端按位置查，无需增量协议。 */
	public static void sendTo(ServerPlayer player) {
		FriendlyByteBuf buf = PacketByteBufs.create();
		buf.writeVarInt(GROUPS.size());
		for (Group group : GROUPS) {
			buf.writeBlockPos(group.button);
			buf.writeUtf(group.dimension);
			buf.writeVarInt(group.pedGreenTicks);
			buf.writeLong(group.triggerTime);
			buf.writeVarInt(group.vehicles.size());
			for (BlockPos pos : group.vehicles) {
				buf.writeBlockPos(pos);
			}
			buf.writeVarInt(group.pedestrians.size());
			for (BlockPos pos : group.pedestrians) {
				buf.writeBlockPos(pos);
			}
		}
		ServerPlayNetworking.send(player, SYNC_CHANNEL, buf);
		MzycTransit.LOGGER.info("[相位6] 分组表已同步给 " + player.getName().getString() + "，组数=" + GROUPS.size());
	}	// ---------------------------------------------------------------- 持久化（世界存档根目录）

	private static Path file(MinecraftServer srv) {
		return srv.getWorldPath(LevelResource.ROOT).resolve("mzycTransit-phase6.json");
	}

	private static void load(MinecraftServer srv) {
		GROUPS.clear();
		Path path = file(srv);
		if (!Files.exists(path)) {
			return;
		}
		try {
			JsonObject root = JsonParser.parseString(Files.readString(path, StandardCharsets.UTF_8)).getAsJsonObject();
			JsonArray array = root.getAsJsonArray("groups");
			if (array == null) {
				return;
			}
			for (JsonElement element : array) {
				JsonObject entry = element.getAsJsonObject();
				BlockPos button = readPos(entry.getAsJsonArray("button"));
				if (button == null) {
					continue;
				}
				String dimension = entry.has("dim") ? entry.get("dim").getAsString() : "minecraft:overworld";
				Group group = new Group(button, dimension);
				group.pedGreenTicks = Phase6Sequence.clampPedGreen(
						entry.has("ped") ? entry.get("ped").getAsInt() : Phase6Sequence.DEFAULT_PED_GREEN_TICKS);
				group.triggerTime = entry.has("trigger") ? entry.get("trigger").getAsLong() : -1L;
				readPosList(entry.getAsJsonArray("vehicles"), group.vehicles);
				readPosList(entry.getAsJsonArray("pedestrians"), group.pedestrians);
				GROUPS.add(group);
			}
		} catch (IOException | RuntimeException exception) {
			MzycTransit.LOGGER.warn("读取相位 6 按钮分组失败，本次以空表启动", exception);
		}
	}

	private static void save() {
		if (server == null) {
			return;
		}
		JsonObject root = new JsonObject();
		JsonArray array = new JsonArray();
		for (Group group : GROUPS) {
			JsonObject entry = new JsonObject();
			entry.add("button", writePos(group.button));
			entry.addProperty("dim", group.dimension);
			entry.addProperty("ped", group.pedGreenTicks);
			entry.addProperty("trigger", group.triggerTime);
			entry.add("vehicles", writePosList(group.vehicles));
			entry.add("pedestrians", writePosList(group.pedestrians));
			array.add(entry);
		}
		root.add("groups", array);
		try {
			Path path = file(server);
			Files.createDirectories(path.getParent());
			Files.writeString(path, root.toString(), StandardCharsets.UTF_8);
		} catch (IOException exception) {
			MzycTransit.LOGGER.warn("保存相位 6 按钮分组失败", exception);
		}
	}

	private static BlockPos readPos(JsonArray array) {
		if (array == null || array.size() < 3) {
			return null;
		}
		return new BlockPos(array.get(0).getAsInt(), array.get(1).getAsInt(), array.get(2).getAsInt());
	}

	private static void readPosList(JsonArray array, List<BlockPos> target) {
		if (array == null) {
			return;
		}
		for (JsonElement element : array) {
			if (element != null && element.isJsonArray()) {
				BlockPos pos = readPos(element.getAsJsonArray());
				if (pos != null) {
					target.add(pos);
				}
			}
		}
	}

	private static JsonArray writePos(BlockPos pos) {
		JsonArray array = new JsonArray();
		array.add(pos.getX());
		array.add(pos.getY());
		array.add(pos.getZ());
		return array;
	}

	private static JsonArray writePosList(List<BlockPos> positions) {
		JsonArray array = new JsonArray();
		for (BlockPos pos : positions) {
			array.add(writePos(pos));
		}
		return array;
	}
}
