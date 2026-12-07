package com.mzycab.mzyctransit.phase6;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mzycab.mzyctransit.MzycTransit;
import com.mzycab.mzyctransit.block.ManualButton;
import com.mzycab.mzyctransit.block.Phase6Light;
import com.mzycab.mzyctransit.net.MzycNetwork;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.event.server.ServerStartedEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.LevelResource;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 相位 6（按钮触发相位）的服务端：按钮分组、触发时刻、人行绿灯时长，以及给客户端的同步。
 *
 * <p><b>分组：</b>一颗本模组的手动按钮（{@link ManualButton}：贴墙 / 粗杆 / 细杆三款）就是一组。
 * 用本模组复制的信号连接器先点灯再点按钮（或先点按钮再点灯）
 * 就把这盏灯接进那一组；只有相位 6 的灯能接按钮，相位 1..5 的灯保持原样（它们仍能接 MTR 区间节点）。
 * 原版按钮不再参与相位 6 的任何联动。</p>
 *
 * <p><b>多颗按钮：</b>一盏灯可以同时接好几颗按钮（各自成组）。灯面按“触发时刻最新的那一组”走，
 * 也就是按下其中任意一颗按钮都会触发，和只接一颗时的手感一样。</p>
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
	/** 分组表文件格式：1（旧）= 允许原版按钮；2 = 只认本模组的手动按钮。 */
	private static final int FILE_FORMAT = 2;
	/** 连接器点了灯、等着点按钮（或反过来）。 */
	private static final Map<UUID, BlockPos> PENDING_LIGHT = new HashMap<>();
	private static final Map<UUID, BlockPos> PENDING_BUTTON = new HashMap<>();
	/** “维度 id → 世界”的复用表：世界集合变了才重填，避免 20 次/秒新建 HashMap。 */
	private static final Map<String, ServerLevel> LEVELS = new HashMap<>();
	/** 建 LEVELS 时的世界集合指纹（维度数 + 各世界身份哈希）：一样就说明表还能直接用。 */
	private static int levelsSignature;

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

		/** 这颗按钮、或组里任意一盏灯是不是这个位置。 */
		private boolean contains(BlockPos pos) {
			return this.button.equals(pos) || this.vehicles.contains(pos) || this.pedestrians.contains(pos);
		}
	}

	public static void init() {
		MinecraftForge.EVENT_BUS.addListener((ServerStartedEvent event) -> {
			MinecraftServer started = event.getServer();
			server = started;
			load(started);
			Phase6Lookup.setServerSource((level, pos) -> viewAt(level, pos));
			syncAll();
		});
		MinecraftForge.EVENT_BUS.addListener((ServerStoppedEvent event) -> {
			server = null;
			GROUPS.clear();
			PENDING_LIGHT.clear();
			PENDING_BUTTON.clear();
			LEVELS.clear();
			Phase6Lookup.setServerSource(null);
		});
		MinecraftForge.EVENT_BUS.addListener((PlayerEvent.PlayerLoggedInEvent event) -> {
			if (event.getEntity() instanceof ServerPlayer player) {
				sendTo(player);
			}
		});
		MinecraftForge.EVENT_BUS.addListener((PlayerEvent.PlayerLoggedOutEvent event) -> {
			if (event.getEntity() instanceof ServerPlayer player) {
				PENDING_LIGHT.remove(player.getUUID());
				PENDING_BUTTON.remove(player.getUUID());
			}
		});
		MzycNetwork.registerServer(REQUEST_CHANNEL, (player, buf) -> sendTo(player));
		MzycNetwork.registerServer(SET_TIME_CHANNEL, (player, buf) -> {
			BlockPos pos = buf.readBlockPos();
			int seconds = buf.readVarInt();
			setPedGreen(player.level, pos, seconds * 20,
					player.distanceToSqr(pos.getX() + 0.5D, pos.getY() + 0.5D, pos.getZ() + 0.5D) <= 64.0D * 64.0D);
		});
		// 按下按钮 = 组里那颗按钮的“按下”状态出现上升沿，逐 tick 看一次状态。
		// 这样不管是谁按的（手、箭、红石）都算触发，也不依赖右键事件是否被别的模组吃掉。
		MinecraftForge.EVENT_BUS.addListener((TickEvent.ServerTickEvent event) -> {
			if (event.phase == TickEvent.Phase.END) {
				pollButtons(net.minecraftforge.server.ServerLifecycleHooks.getCurrentServer());
			}
		});
		// 拿着连接器/移除器/红绿灯刷子点本模组的手动按钮是在“连线/调时间”，不能把按钮真的按下去。
		// 原版按钮不在这里拦：工具点原版按钮就当成普通右键，按钮照常按下。
		MinecraftForge.EVENT_BUS.addListener((PlayerInteractEvent.RightClickBlock event) -> {
			Level level = event.getWorld();
			BlockState state = level.getBlockState(event.getPos());
			if (!(state.getBlock() instanceof ManualButton)) {
				return;
			}
			ItemStack stack = event.getPlayer().getItemInHand(event.getHand());
			boolean connector = com.mzycab.mzyctransit.mtr.CopiedSignalItems.isModifier(stack);
			boolean brush = stack.is(MzycTransit.TRAFFIC_LIGHT_BRUSH);
			if (!connector && !brush) {
				return;
			}
			if (level.isClientSide) {
				if (brush) {
					// 刷子点按钮：这颗按钮就是这一组的记录点，直接开时长界面。
					// 这一下必须在这里吃掉——否则原版会先把按钮按下去（亮一下、给红石信号），
					// 看起来就像“点按钮触发了灯组”。连接器 / 移除器放行，交给 StopBindingClient
					// 报包并吃掉这次点击（Forge 同一次右键会通知所有监听器，那边只认连接器/移除器，
					// 刷子这一支只在这里处理）。
					if (MzycTransit.PHASE6_SCREEN_OPENER != null) {
						MzycTransit.PHASE6_SCREEN_OPENER.apply(event.getPos());
					}
					cancel(event);
				}
				return;
			}
			// 服务端：两样工具都不让按钮真的按下去
			cancel(event);
		});
	}

	/** 吃掉这次右键（不让按钮真的按下去），并让原版不要再叠一层物品使用。 */
	private static void cancel(PlayerInteractEvent.RightClickBlock event) {
		event.setUseBlock(net.minecraftforge.eventbus.api.Event.Result.DENY);
		event.setUseItem(net.minecraftforge.eventbus.api.Event.Result.DENY);
		event.setCanceled(true);
		event.setCancellationResult(InteractionResult.SUCCESS);
	}

	/** 连接器点了某一盏灯（相位 6 才会走到这里）：已有待选按钮就直接连起来。 */
	public static void clickLight(ServerPlayer player, BlockPos pos) {
		BlockPos button = PENDING_BUTTON.remove(player.getUUID());
		if (button != null) {
			if (bind(player.level, pos, button)) {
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
			if (bind(player.level, light, pos)) {
				PENDING_BUTTON.remove(player.getUUID());
				return;
			}
		}
		if (player.level.getBlockState(pos).getBlock() instanceof ManualButton) {
			PENDING_BUTTON.put(player.getUUID(), pos);
		}
	}

	/** 逐 tick 看每组的按钮：出现“按下去”的上升沿就把这一组的触发时刻记成现在。 */
	private static void pollButtons(MinecraftServer srv) {
		if (GROUPS.isEmpty()) {
			return;
		}
		Map<String, ServerLevel> levels = levelsByDimension(srv);
		boolean dirty = false;
		Iterator<Group> iterator = GROUPS.iterator();
		while (iterator.hasNext()) {
			Group group = iterator.next();
			ServerLevel level = levels.get(group.dimension);
			if (level == null || !level.isLoaded(group.button)) {
				// 区块没加载就什么都不改：此时读不到方块，别把远处的组当成“死数据”删掉
				group.powered = false;
				continue;
			}
			BlockState state = level.getBlockState(group.button);
			if (!(state.getBlock() instanceof ManualButton button)) {
				// 区块已加载、那颗按钮却已经不是本模组的按钮（旧存档里原版按钮配的组、或按钮被换成了
				// 别的东西）：这一组永远不可能再被按到，整组丢掉，不留在存档里当死数据。
				iterator.remove();
				dirty = true;
				continue;
			}
			boolean powered = button.isPressed(state);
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
	 * 本 tick 的“维度 id → 世界”映射。
	 *
	 * <p>世界集合在一个服务端生命周期里是固定的，只有增删维度（数据包重载）才会变，
	 * 所以用“维度数 + 各世界身份哈希”当指纹：没变就直接复用上一张表，不必每 tick
	 * 重建 map，也不必每 tick 为每个维度各新建一个字符串。表被 {@code SERVER_STOPPED}
	 * 清空后 {@code LEVELS.size()} 就不再等于维度数，下一次自然重填。</p>
	 */
	private static Map<String, ServerLevel> levelsByDimension(MinecraftServer srv) {
		int count = 0;
		int signature = 0;
		for (ServerLevel level : srv.getAllLevels()) {
			count++;
			signature += System.identityHashCode(level);
		}
		if (count == LEVELS.size() && signature == levelsSignature) {
			return LEVELS;
		}
		LEVELS.clear();
		for (ServerLevel level : srv.getAllLevels()) {
			LEVELS.put(level.dimension().location().toString(), level);
		}
		levelsSignature = signature;
		return LEVELS;
	}

	/**
	 * 这一组现在能不能被按钮触发：组里每盏灯都不能处在任何一组正在走的时间线里
	 * （也就是上一次序列已经走完，车道灯常绿、人行灯常红）。
	 *
	 * <p>一盏灯可以接多颗按钮：别的按钮正在让这盏灯走路的时候，这里按不下去，
	 * 免得两颗按钮把同一个路口的序列从头上重来一遍。</p>
	 */
	private static boolean canTrigger(Group group, ServerLevel level) {
		final long now = level.getGameTime();
		boolean checked = false;
		for (BlockPos pos : group.vehicles) {
			if (!level.isLoaded(pos)) {
				// 区块没加载的灯不参与判定，避免把远处的灯当成“可以触发”
				continue;
			}
			checked = true;
			if (!isIdleAt(level, pos, now)) {
				return false;
			}
		}
		for (BlockPos pos : group.pedestrians) {
			if (!level.isLoaded(pos)) {
				continue;
			}
			checked = true;
			if (!isIdleAt(level, pos, now)) {
				return false;
			}
		}
		return checked || Phase6Sequence.isIdle(group.pedGreenTicks, group.triggerTime, now);
	}

	/** 这盏灯（可能同时接在多颗按钮上）现在是不是处在待触发状态。 */
	private static boolean isIdleAt(ServerLevel level, BlockPos pos, long now) {
		Phase6View view = viewAt(level, pos);
		return view == null || Phase6Sequence.isIdle(view.pedGreenTicks(), view.triggerTime(), now);
	}

	/**
	 * 用红绿灯刷子改这一组的人行绿灯时长（tick）。
	 *
	 * <p>一盏灯可以接在多颗按钮上：点灯改时长时，把它所在的每一组一起改成同一个值，
	 * 这样几颗按钮按出来的人行绿灯一样长；点按钮则只改那颗按钮自己那组。</p>
	 */
	public static void setPedGreen(Level level, BlockPos pos, int ticks, boolean allowed) {
		if (!allowed || level == null || pos == null) {
			return;
		}
		final String dimension = level.dimension().location().toString();
		final int value = Phase6Sequence.clampPedGreen(ticks);
		boolean dirty = false;
		for (Group group : GROUPS) {
			if (group.dimension.equals(dimension) && group.contains(pos) && group.pedGreenTicks != value) {
				group.pedGreenTicks = value;
				dirty = true;
			}
		}
		if (dirty) {
			changed();
		}
	}

	/**
	 * 这个位置（灯或按钮）当前按哪一组的时间线走。
	 *
	 * <p>一盏灯可能同时接在多颗按钮上：取触发时刻最新的那一组，也就是“最后一次按下的那颗按钮”
	 * 说了算。都没触发过时取任意一组即可（时间线都是待触发的常绿 / 常红）。</p>
	 */
	private static Phase6View viewAt(Level level, BlockPos pos) {
		if (level == null || pos == null) {
			return null;
		}
		final String dimension = DimensionIds.of(level);
		Group best = null;
		for (Group group : GROUPS) {
			if (!group.dimension.equals(dimension) || !group.contains(pos)) {
				continue;
			}
			if (best == null || group.triggerTime > best.triggerTime) {
				best = group;
			}
		}
		return best == null ? null : new Phase6View(best.pedGreenTicks, best.triggerTime);
	}

	/** 把一盏灯接进某个按钮的分组；不是相位 6 的灯、或目标不是按钮一律不接。 */
	private static boolean bind(Level level, BlockPos lightPos, BlockPos buttonPos) {
		BlockState lightState = level.getBlockState(lightPos);
		if (!(lightState.getBlock() instanceof Phase6Light marker)) {
			return false;
		}
		if (!(level.getBlockState(buttonPos).getBlock() instanceof ManualButton)) {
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
		// 一盏灯可以接好几颗按钮：只往这颗按钮的组里加一条，别的按钮的组一点不动。
		// 这样再接第二颗按钮时不会把第一颗按钮上的连接摘掉。
		List<BlockPos> bucket = marker.pedestrian() ? group.pedestrians : group.vehicles;
		if (bucket.contains(lightPos)) {
			return true;
		}
		// 新按钮沿用这盏灯已经配好的人行绿灯时长，接上就能直接按，不用再刷一次
		if (group.vehicles.isEmpty() && group.pedestrians.isEmpty()) {
			for (Group candidate : GROUPS) {
				if (candidate != group && candidate.dimension.equals(dimension) && candidate.contains(lightPos)) {
					group.pedGreenTicks = candidate.pedGreenTicks;
					break;
				}
			}
		}
		bucket.add(lightPos);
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
				return false;
			}
			if (group.vehicles.isEmpty() && group.pedestrians.isEmpty()) {
				GROUPS.remove(i);
			}
			changed();
			return true;
		}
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
		FriendlyByteBuf buf = MzycNetwork.buf();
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
		MzycNetwork.sendToPlayer(player, SYNC_CHANNEL, buf);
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
			// 分组表格式：1（旧）= 按钮可以是原版按钮；2 = 按钮只能是本模组的手动按钮。
			// 旧表里的组全都是拿原版按钮配的，新版再也按不到，读进来也是死数据，整表丢弃并立刻写回新格式。
			int format = root.has("format") ? root.get("format").getAsInt() : 1;
			if (format < FILE_FORMAT) {
				MzycTransit.LOGGER.info("[相位6] 旧版分组表（原版按钮时代）已整表丢弃，等玩家用新的手动按钮重新配对");
				save();
				return;
			}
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
		root.addProperty("format", FILE_FORMAT);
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
