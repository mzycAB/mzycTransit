package com.mzycab.mzyctransit.mtr;


import com.mzycab.mzyctransit.phase6.DimensionIds;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mzycab.mzyctransit.MzycTransit;
import com.mzycab.mzyctransit.block.Display;
import com.mzycab.mzyctransit.block.TrafficLightC3Block;
import com.mzycab.mzyctransit.block.TrafficLightC3StaticBlock;
import com.mzycab.mzyctransit.block.TrafficLightPlan;
import com.mzycab.mzyctransit.block.TrafficLightPlanBlock;
import com.mzycab.mzyctransit.block.TrafficLightR2PlanBlock;
import com.mzycab.mzyctransit.traffic.CustomPhaseData;
import com.mzycab.mzyctransit.traffic.CustomPhaseJunction;
import com.mzycab.mzyctransit.net.RawPayload;
import com.mzycab.mzyctransit.mtr.SlabNodeSupport;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.block.Block;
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
 * 红绿灯阻塞区间的服务端：四连点状态机、持久化、以及每 tick 把“该拦哪些车”推给列车模拟。
 *
 * <p><b>绑定流程（全程静默，不产生任何聊天栏输出）：</b>手持本模组复制的彩色信号连接器
 * （{@link CopiedSignalItems}；MTR 原版连接器不再参与红绿灯绑定），</p>
 * <ol>
 *   <li>右键阻塞区间的节点 a —— 记下起点；</li>
 *   <li>右键红绿灯 —— 记下这盏灯；</li>
 *   <li>右键节点 b —— 记下终点（这一次复制品自己会把 a→b 那段轨道染色，区间就是它）；</li>
 *   <li>再右键刚才那盏红绿灯 —— 提交：这盏灯同时绑到 a、b 两端。</li>
 * </ol>
 *
 * <p>重复 1~4 可以把更多红绿灯绑到同一段区间；两端的灯表取交集才生效，所以
 * “a 绑灯 a、b 绑灯 b”时两盏灯都不管这段区间（见 {@link StopLink}）。</p>
 *
 * <p><b>删除：</b>用本模组复制的彩色信号移除器点节点 → 删掉经过该节点的绑定；点灯 → 把这盏灯
 * 从所有区间的两端摘掉。区间本身（MTR 的染色）仍在，只是退回普通阻塞区间。</p>
 *
 * <p><b>拦车：</b>每 tick 按交集里的灯色汇总出一条区间的相位，红/黄写进
 * {@link StopBlocking} 快照；列车模拟线程只读，制动曲线仍由 MTR 自己算。</p>
 */
public final class StopBindingServer {
	public static final CustomPacketPayload.Type<RawPayload> CLICK_CHANNEL = RawPayload.type("stop_click");
	public static final CustomPacketPayload.Type<RawPayload> SYNC_CHANNEL = RawPayload.type("stop_sync");
	/** 四连点进行到一半时把“已选的节点/红绿灯”发给点击者，客户端马上就能画出那条连线。 */
	public static final CustomPacketPayload.Type<RawPayload> PENDING_CHANNEL = RawPayload.type("stop_pending");

	public static final byte CLICK_LIGHT = 0;
	public static final byte CLICK_NODE = 1;
	public static final byte CLICK_REMOVE_LIGHT = 2;
	public static final byte CLICK_REMOVE_NODE = 3;
	/** 连接器点了原版按钮：给相位 6 的灯配按钮。 */
	public static final byte CLICK_BUTTON = 4;
	/** 移除器点了原版按钮：和刚点的相位 6 灯配对，删掉“灯 ↔ 按钮”这一条线。 */
	public static final byte CLICK_REMOVE_BUTTON = 5;

	/** 信号连接器颜色名 → RGB（与原版染料同色）。 */
	private static final Map<String, Integer> CONNECTOR_COLORS = new HashMap<>();

	static {
		CONNECTOR_COLORS.put("white", 0xE9ECEC);
		CONNECTOR_COLORS.put("orange", 0xF07613);
		CONNECTOR_COLORS.put("magenta", 0xBD44B3);
		CONNECTOR_COLORS.put("light_blue", 0x3AAFD9);
		CONNECTOR_COLORS.put("yellow", 0xF8C627);
		CONNECTOR_COLORS.put("lime", 0x70B919);
		CONNECTOR_COLORS.put("pink", 0xED8DAC);
		CONNECTOR_COLORS.put("gray", 0x3E4447);
		CONNECTOR_COLORS.put("light_gray", 0x8E8E86);
		CONNECTOR_COLORS.put("cyan", 0x158991);
		CONNECTOR_COLORS.put("purple", 0x792AAC);
		CONNECTOR_COLORS.put("blue", 0x35399D);
		CONNECTOR_COLORS.put("brown", 0x724728);
		CONNECTOR_COLORS.put("green", 0x546D1B);
		CONNECTOR_COLORS.put("red", 0xA12722);
		CONNECTOR_COLORS.put("black", 0x141519);
	}

	private static final List<StopLink> LINKS = new ArrayList<>();
	/** 每个玩家正在进行的四连点状态（主手、副手共用一套，和以前一样稳）。 */
	private static final Map<UUID, Pending> PENDING = new HashMap<>();
	/** “维度 id → 世界”的复用表：世界集合变了才重填，避免 20 次/秒新建 HashMap。 */
	private static final Map<String, ServerLevel> LEVELS = new HashMap<>();
	/** 建 LEVELS 时的世界集合指纹（维度数 + 各世界身份哈希）：一样就说明表还能直接用。 */
	private static int levelsSignature;

	/**
	 * 每盏“被绑定到区间”的红绿灯的身份快照：维度 id → 位置 → 快照。
	 *
	 * <p>灯色本身是 {@code gameTime} 的纯函数，只需要知道“这是哪一种灯 + 有没有被石斧关机”；
	 * 把这两样抄下来以后，区块没加载时也能算灯色，不必去读方块——未加载时读方块会让
	 * {@code ServerChunkCache} 在主线程同步加载区块，等于把这些区块钉住不让卸载。
	 * 方块取自注册表单例，preset / 方向 / 功能都挂在它身上，跨存档稳定。</p>
	 *
	 * <p>按维度分开存：不同维度里同一坐标（比如主世界和下界都在 0,64,0 修信号）是两盏不同的灯。</p>
	 */
	private static final Map<String, Map<BlockPos, LightSnap>> LIGHT_SNAPSHOTS = new HashMap<>();
	/** 灯快照有变化，需要重新存盘（关机、换灯、新灯第一次被看到）。 */
	private static boolean snapshotsDirty;

	/** 一盏被绑定灯的静态身份：注册表里的方块实例与“是否关机（DISPLAY=OFF）”。 */
	private record LightSnap(Block block, boolean off, int offsetTicks) {
	}
	/** 同一玩家、同一目标、同一 tick 附近重复送达的点击（主手+副手同时回调）只认一次。 */
	private static final Map<UUID, Click> LAST_CLICK = new HashMap<>();

	private record Click(byte kind, BlockPos pos, long tick) {
	}

	private static MinecraftServer server;
	/** 拦车快照是否需要在下一个 tick 重建（区间增删、读盘、灯色变化时才需要）。 */
	private static boolean snapshotDirty = true;

	private StopBindingServer() {
	}

	public static void init() {
		ServerLifecycleEvents.SERVER_STARTED.register(started -> {
			server = started;
			load(started);
			refresh();
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(stopped -> {
			server = null;
			LINKS.clear();
			PENDING.clear();
			LAST_CLICK.clear();
			LEVELS.clear();
			LIGHT_SNAPSHOTS.clear();
			snapshotsDirty = false;
			StopBlocking.update(new long[0]);
		});
		ServerTickEvents.END_SERVER_TICK.register(srv -> tick(srv, true));
		ServerPlayConnectionEvents.JOIN.register((handler, sender, joined) -> sendAll(handler.getPlayer()));
		ServerPlayConnectionEvents.DISCONNECT.register((handler, left) -> {
			UUID playerId = handler.getPlayer().getUUID();
			PENDING.remove(playerId);
			LAST_CLICK.remove(playerId);
		});

		RawPayload.registerC2S(CLICK_CHANNEL);
		RawPayload.registerS2C(SYNC_CHANNEL);
		RawPayload.registerS2C(PENDING_CHANNEL);
		ServerPlayNetworking.registerGlobalReceiver(CLICK_CHANNEL, (payload, context) -> {
			FriendlyByteBuf buf = payload.buf();
			byte kind = buf.readByte();
			BlockPos pos = buf.readBlockPos();
			int hand = buf.readByte();
			ServerPlayer player = context.player();
			context.server().execute(() -> onClick(player, kind, pos,
					hand == 1 ? net.minecraft.world.InteractionHand.OFF_HAND
							: net.minecraft.world.InteractionHand.MAIN_HAND));
		});
	}

	/** 列表里的绑定（只读快照）。 */
	public static List<StopLink> links() {
		return LINKS;
	}

	private static void onClick(ServerPlayer player, byte kind, BlockPos pos,
			net.minecraft.world.InteractionHand hand) {
		UUID id = player.getUUID();
		long now = player.level().getGameTime();
		Click last = LAST_CLICK.get(id);
		if (last != null && last.kind() == kind && last.pos().equals(pos) && now - last.tick() <= 2L) {
			// 主手与副手、或重复发包导致的同一下点击：只处理一次，避免把四连点状态推过头
			return;
		}
		LAST_CLICK.put(id, new Click(kind, pos, now));
		if (kind == CLICK_NODE || kind == CLICK_REMOVE_NODE) {
			// 端点必须是 MTR 的区间节点；点到别处（杆子、站台、红绿灯）一律不认
			BlockState nodeState = player.level().getBlockState(pos);
			if (!isRailNode(nodeState)) {
				return;
			}
		}
		if (kind == CLICK_LIGHT || kind == CLICK_REMOVE_LIGHT) {
			// 点红绿灯时也做一下挥动，手上那件连接器/移除器会跟着“弹”一下
			swingHoldingModifier(player, hand);
		}
		if (kind == CLICK_BUTTON) {
			// 相位 6：连接器点本模组的手动按钮（贴墙 / 粗杆 / 细杆），和刚点的灯配成一组
			if (player.level().getBlockState(pos).getBlock() instanceof com.mzycab.mzyctransit.block.ManualButton) {
				swingHoldingModifier(player, hand);
				com.mzycab.mzyctransit.phase6.Phase6Server.clickButton(player, pos);
			}
			return;
		}
		if (kind == CLICK_REMOVE_BUTTON) {
			// 相位 6：移除器点本模组的手动按钮，和刚点的灯配对删一条“灯 ↔ 按钮”的线
			if (player.level().getBlockState(pos).getBlock() instanceof com.mzycab.mzyctransit.block.ManualButton) {
				swingHoldingModifier(player, hand);
				clickRemoveButton(player, hand, pos);
			}
			return;
		}
		if (kind == CLICK_LIGHT && player.level().getBlockState(pos).getBlock()
				instanceof com.mzycab.mzyctransit.block.Phase6Light) {
			// 相位 6 的灯：连接器顺便拿来接按钮（MTR 区间节点那条链照旧走下面）
			com.mzycab.mzyctransit.phase6.Phase6Server.clickLight(player, pos);
		}
		if (kind == CLICK_REMOVE_NODE || kind == CLICK_REMOVE_LIGHT) {
			clickRemove(player, hand, kind, pos);
			return;
		}
		Pending pending = PENDING.computeIfAbsent(id, key -> new Pending());
		if (kind == CLICK_NODE) {
			clickNode(player, pending, pos, hand);
		} else if (kind == CLICK_LIGHT) {
			clickLight(player, pending, pos, hand);
		}
		sendPending(player, pending, hand);
	}

	/** 把当前“已选中的节点 / 红绿灯”推给点击者：点到哪一步，客户端就画到哪一步的连线。 */
	private static void sendPending(ServerPlayer player, Pending pending,
			net.minecraft.world.InteractionHand hand) {
		FriendlyByteBuf buf = PacketByteBufs.create();
		buf.writeBoolean(pending.nodeA != null);
		if (pending.nodeA != null) {
			buf.writeBlockPos(pending.nodeA);
		}
		buf.writeBoolean(pending.light != null);
		if (pending.light != null) {
			buf.writeBlockPos(pending.light);
		}
		buf.writeBoolean(pending.nodeB != null);
		if (pending.nodeB != null) {
			buf.writeBlockPos(pending.nodeB);
		}
		int color = connectorColor(player.getItemInHand(hand));
		if (color == 0) {
			color = connectorColor(player.getItemInHand(hand == net.minecraft.world.InteractionHand.MAIN_HAND
					? net.minecraft.world.InteractionHand.OFF_HAND : net.minecraft.world.InteractionHand.MAIN_HAND));
		}
		buf.writeInt(color);
		ServerPlayNetworking.send(player, RawPayload.of(PENDING_CHANNEL, buf));
	}

	/** 手上拿的是哪只手就挥哪只手，和服务端点轨道节点时 MTR 自己触发的挥动一致。 */
	private static void swingHoldingModifier(ServerPlayer player, net.minecraft.world.InteractionHand hand) {
		player.swing(hand, true);
	}

	/**
	 * 取消预选时把物品自己那份 {@code pos} 标签（MTR 基类用它记“待选节点”）也摘掉，
	 * 否则客户端刚退掉的“待选”会被下一次物品同步又盖回来。只摘“正好是刚点的那个方块”的标签，
	 * 其它待选节点不动。
	 */
	private static void clearModifierTag(ServerPlayer player, BlockPos pos) {
		for (net.minecraft.world.InteractionHand hand : net.minecraft.world.InteractionHand.values()) {
			ItemStack stack = player.getItemInHand(hand);
			if (!isModifier(stack)) {
				continue;
			}
			if (pos.equals(selectedNode(stack))) {
				clearPosTag(stack);
				player.inventoryMenu.broadcastChanges();
			}
		}
	}

	/**
	 * MTR 基类记“待选节点”的那一格：4.1 起改成物品自己的 {@code START_POS} 组件，
	 * 不再是物品 NBT 里的 {@code pos} 标签。
	 *
	 * <p>组件类型由 {@link CopiedSignalItems#startPos} 反射取：没装 MTR 时这 32 件是本模组的
	 * 普通工具物品，这里不能硬链接 {@code org.mtr.registry.DataComponentTypes}，
	 * 否则点一下就 {@code NoClassDefFoundError}。</p>
	 */
	private static BlockPos selectedNode(ItemStack stack) {
		return CopiedSignalItems.startPos(stack);
	}

	private static boolean isModifier(ItemStack stack) {
		return CopiedSignalItems.isModifier(stack);
	}

	/** MTR 的区间节点方块（注册名 {@code mtr:rail}）：只有点在这种方块上才算区间的端点。 */
	private static boolean isRailNode(BlockState state) {
		String id = BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString();
		return id.equals("mtr:rail") || id.equals("mtr:rail_node") || SlabNodeSupport.isSlabNodeId(id);
	}

	/** 删除器手上的配对状态就存在这份物品自己的 NBT 里，跟 MTR 一样：扔了物品，配对自然没了。 */
	private static final String TAG_REMOVE_NODE = "mzycStopRemoveNode";
	private static final String TAG_REMOVE_LIGHT = "mzycStopRemoveLight";
	/** 移除器先点过的原版按钮（相位 6 的“灯 ↔ 按钮”线），等下一次点灯配对删线。 */
	private static final String TAG_REMOVE_BUTTON = "mzycStopRemoveButton";

	/**
	 * 阻塞区间删除器：一次只删“一条线”，所以要两下 —— 先点红绿灯或节点，再点另一个。
	 * <p>第一次点击记在被点的那份物品上，没有超时；拿着它等多久都算数，换手/换物品则各自配对。</p>
	 * <p>再点一次同一个目标 = 取消这次配对。</p>
	 * <p><b>连续点两个节点</b>是复制品自己“删掉这段区间的染色”，这时把这段区间上的线一起删掉。</p>
	 */
	private static void clickRemove(ServerPlayer player, net.minecraft.world.InteractionHand hand, byte kind,
			BlockPos pos) {
		ItemStack stack = player.getItemInHand(hand);
		if (stack.isEmpty() || !isModifier(stack)) {
			return;
		}
		CompoundTag tag = readCustomTag(stack);
		try {
			clickRemoveTagged(player, hand, kind, pos, stack, tag);
		} finally {
			writeCustomTag(stack, tag);
		}
	}

	/** {@link #clickRemove} 的正文：只改内存里的标签副本，落盘由外层 finally 统一写回物品。 */
	private static void clickRemoveTagged(ServerPlayer player, net.minecraft.world.InteractionHand hand, byte kind,
			BlockPos pos, ItemStack stack, CompoundTag tag) {
		if (kind == CLICK_REMOVE_LIGHT) {
			// 移除器点灯不参与“两下点节点删区间”的攒点：物品上待选的节点一律清掉，
			// 否则“点节点 → 点灯取消”之后随手再点一个节点会把那段区间染色删掉。
			clearPosTag(stack);
			if (tag.contains(TAG_REMOVE_BUTTON)) {
				// 先点了按钮、现在点灯：删掉“这盏灯 ↔ 那颗按钮”这一条线（相位 6）
				BlockPos button = BlockPos.of(tag.getLong(TAG_REMOVE_BUTTON));
				tag.remove(TAG_REMOVE_BUTTON);
				tag.remove(TAG_REMOVE_LIGHT);
				tag.remove(TAG_REMOVE_NODE);
				player.inventoryMenu.broadcastChanges();
				com.mzycab.mzyctransit.phase6.Phase6Server.unbind(player.level(), pos, button);
				clearPosTag(stack);
				return;
			}
		}
		if (kind == CLICK_REMOVE_NODE) {
			// 按钮和节点不能配对：先点过按钮又改点节点时，把待选按钮放掉
			tag.remove(TAG_REMOVE_BUTTON);
		}
		String ownKey = kind == CLICK_REMOVE_LIGHT ? TAG_REMOVE_LIGHT : TAG_REMOVE_NODE;
		String otherKey = kind == CLICK_REMOVE_LIGHT ? TAG_REMOVE_NODE : TAG_REMOVE_LIGHT;
		long nowKey = pos.asLong();
		if (tag.contains(ownKey) && tag.getLong(ownKey) == nowKey) {
			// 再点一次同一个目标 = 取消
			tag.remove(ownKey);
			tag.remove(otherKey);
			player.inventoryMenu.broadcastChanges();
			clearModifierTag(player, pos);
			return;
		}
		if (!tag.contains(otherKey)) {
			if (kind == CLICK_REMOVE_NODE && tag.contains(TAG_REMOVE_NODE)) {
				// 节点 → 节点：MTR 会把这两点之间的染色删掉，这段区间上的“节点-红绿灯”线跟着全删
				BlockPos first = BlockPos.of(tag.getLong(TAG_REMOVE_NODE));
				if (!first.equals(pos)) {
					dropSection(player, first, pos);
				}
			}
			tag.putLong(ownKey, nowKey);
			player.inventoryMenu.broadcastChanges();
			return;
		}
		BlockPos other = BlockPos.of(tag.getLong(otherKey));
		tag.remove(ownKey);
		tag.remove(otherKey);
		player.inventoryMenu.broadcastChanges();
		BlockPos node = kind == CLICK_REMOVE_NODE ? pos : other;
		BlockPos light = kind == CLICK_REMOVE_LIGHT ? pos : other;
		removeLine(player, node, light);
		// 这条线里的那个节点点击不能被攒成“区间起终点”（复制品沿用了 MTR 基类的两下成区间），
		// 否则下一次点节点会把整段区间删掉
		clearPosTag(stack);
	}

	/**
	 * 相位 6 的“灯 ↔ 按钮”删线：和阻塞区间删线一样攒两下 —— 先点灯再点按钮，或先点按钮再点灯；
	 * 再点一次同一个目标 = 取消。只删这一条线，按钮分组里的别的灯、别的按钮都不动。
	 */
	private static void clickRemoveButton(ServerPlayer player, net.minecraft.world.InteractionHand hand, BlockPos pos) {
		ItemStack stack = player.getItemInHand(hand);
		if (stack.isEmpty() || !isModifier(stack)) {
			return;
		}
		CompoundTag tag = readCustomTag(stack);
		try {
			clickRemoveButtonTagged(player, pos, stack, tag);
		} finally {
			writeCustomTag(stack, tag);
		}
	}

	private static void clickRemoveButtonTagged(ServerPlayer player, BlockPos pos, ItemStack stack, CompoundTag tag) {
		long nowKey = pos.asLong();
		// 按钮和节点不能配对：点按钮时把待选节点、物品自己的选点一起放掉
		tag.remove(TAG_REMOVE_NODE);
		clearPosTag(stack);
		if (tag.contains(TAG_REMOVE_BUTTON) && tag.getLong(TAG_REMOVE_BUTTON) == nowKey) {
			// 再点一次同一颗按钮 = 取消
			tag.remove(TAG_REMOVE_BUTTON);
			tag.remove(TAG_REMOVE_LIGHT);
			player.inventoryMenu.broadcastChanges();
			return;
		}
		if (tag.contains(TAG_REMOVE_LIGHT)) {
			// 先点了灯、现在点按钮：删掉“那盏灯 ↔ 这颗按钮”这一条线
			BlockPos light = BlockPos.of(tag.getLong(TAG_REMOVE_LIGHT));
			tag.remove(TAG_REMOVE_LIGHT);
			tag.remove(TAG_REMOVE_BUTTON);
			player.inventoryMenu.broadcastChanges();
			com.mzycab.mzyctransit.phase6.Phase6Server.unbind(player.level(), light, pos);
			return;
		}
		tag.putLong(TAG_REMOVE_BUTTON, nowKey);
		player.inventoryMenu.broadcastChanges();
	}

	/** 把物品自己那份 {@code START_POS} 组件摘掉（只清本模组复制品的选点，不动任何 MTR 物品）。 */
	private static void clearPosTag(ItemStack stack) {
		if (isModifier(stack)) {
			CopiedSignalItems.clearStartPos(stack);
		}
	}

	/** 本模组自己用的物品标签（阻塞配对状态）：存在 {@code CUSTOM_DATA} 组件里。 */
	private static CompoundTag readCustomTag(ItemStack stack) {
		CustomData data = stack.get(DataComponents.CUSTOM_DATA);
		return data == null ? new CompoundTag() : data.copyTag();
	}

	private static void writeCustomTag(ItemStack stack, CompoundTag tag) {
		if (tag.isEmpty()) {
			stack.remove(DataComponents.CUSTOM_DATA);
		} else {
			stack.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
		}
	}

	/** MTR 把这两个节点之间的染色删掉了：这段区间上的绑定连同所有“节点-红绿灯”线一起删。 */
	private static void dropSection(ServerPlayer player, BlockPos node1, BlockPos node2) {
		String dimension = DimensionIds.of(player.level());
		boolean removed = false;
		for (int i = LINKS.size() - 1; i >= 0; i--) {
			StopLink link = LINKS.get(i);
			if (!link.dimension().equals(dimension)) {
				continue;
			}
			boolean forward = link.nodeA().equals(node1) && link.nodeB().equals(node2);
			boolean backward = link.nodeA().equals(node2) && link.nodeB().equals(node1);
			if (forward || backward) {
				LINKS.remove(i);
				removed = true;
			}
		}
		if (removed) {
			changed();
		}
	}

	/** 删掉“这个节点 ↔ 这盏灯”这一条线（只动这一端；区间本身留着）。 */
	private static void removeLine(ServerPlayer player, BlockPos node, BlockPos light) {
		String dimension = DimensionIds.of(player.level());
		int matched = 0;
		for (int i = LINKS.size() - 1; i >= 0; i--) {
			StopLink link = LINKS.get(i);
			if (!link.dimension().equals(dimension) || !link.usesNode(node) || !link.usesLight(light)) {
				continue;
			}
			matched++;
			// 只摘这一端的这盏灯；区间（也就是 MTR 那段染色）继续存在，
			// 未来还能再绑灯，所以这条绑定本身不删。
			LINKS.set(i, link.withoutLightAt(node, light));
		}
		if (matched > 0) {
			changed();
		}
	}

	/**
	 * 节点点击：
	 * <ul>
	 *   <li>还没点灯 → 这是（新的）起点 a；</li>
	 *   <li>已经点过灯 → 这是终点 b；</li>
	 *   <li>四连点已凑齐、却点了下一个节点 → 从头开始，把这一点当作新的 a。</li>
	 * </ul>
	 */
	private static void clickNode(ServerPlayer player, Pending pending, BlockPos pos,
			net.minecraft.world.InteractionHand hand) {
		if (pending.nodeA == null) {
			pending.nodeA = pos;
			return;
		}
		if (pending.light == null) {
			// 选灯之前又点了节点：改起点，不当作终点
			if (!pending.nodeA.equals(pos)) {
				pending.nodeA = pos;
			}
			return;
		}
		if (pending.nodeB == null) {
			if (pending.nodeA.equals(pos)) {
				return;
			}
			pending.nodeB = pos;
			// 第三个点（节点 b）一落，这条区间就该生效了：不再要求“第四下必须再点到同一盏灯”，
			// 第四下仍然有效（幂等），但绑不上也不会再因为第四下没送到而整段空掉。
			commit(player, pending, pending.light, hand);
			// 提交完立刻清掉临时状态：否则客户端会一直把这两条“预览线”画着，
			// 之后用删除器删掉正式线，预览线还挂在屏幕上。
			pending.reset();
			return;
		}
		if (pending.nodeB.equals(pos) || pending.nodeA.equals(pos)) {
			// 同一个节点又点了一下（手抖、或主副手各回调一次）：保持原状态，绝不清空
			return;
		}
		pending.reset();
		pending.nodeA = pos;
	}

	/**
	 * 红绿灯点击：
	 * <ul>
	 *   <li>没有起点 → 忽略；</li>
	 *   <li>有起点、没有终点 → 这是待绑的灯（再点第二盏灯就是改绑这一盏）；</li>
	 *   <li>已有终点 → 只有点回同一盏灯才提交，点别的灯忽略（避免误绑）。</li>
	 * </ul>
	 */
	private static void clickLight(ServerPlayer player, Pending pending, BlockPos pos,
			net.minecraft.world.InteractionHand hand) {
		BlockState state = player.level().getBlockState(pos);
		if (!isLight(state)) {
			return;
		}
		if (!(state.getBlock() instanceof TrafficLightC3Block)) {
			return;
		}
		if (pending.nodeA == null) {
			return;
		}
		if (pending.nodeB == null) {
			pending.light = pos;
			return;
		}
		if (pending.light == null || !pending.light.equals(pos)) {
			return;
		}
		commit(player, pending, pos, hand);
		pending.reset();
	}

	/** 本模组的红绿灯方块（相位灯与静态展示灯都算；人行灯只跟行人相位，不参与列车区间）。 */
	private static boolean isLight(BlockState state) {
		return (state.getBlock() instanceof TrafficLightC3Block
				&& !(state.getBlock() instanceof TrafficLightR2PlanBlock))
				|| state.getBlock() instanceof TrafficLightC3StaticBlock;
	}

	/** 提交：这盏灯同时绑到区间两端；已存在同一段区间就追加一盏灯。 */
	private static void commit(ServerPlayer player, Pending pending, BlockPos light,
			net.minecraft.world.InteractionHand hand) {
		String dimension = DimensionIds.of(player.level());
		int color = connectorColor(player.getItemInHand(hand));
		if (color == 0) {
			color = connectorColor(player.getItemInHand(hand == net.minecraft.world.InteractionHand.MAIN_HAND
					? net.minecraft.world.InteractionHand.OFF_HAND : net.minecraft.world.InteractionHand.MAIN_HAND));
		}
		int index = indexOf(dimension, pending.nodeA, pending.nodeB);
		if (index >= 0) {
			StopLink link = LINKS.get(index);
			if (link.usesLight(light) && link.lightsA().contains(light) && link.lightsB().contains(light)) {
				return;
			}
			LINKS.set(index, link.withLightAdded(light, color));
		} else {
			LINKS.add(new StopLink(pending.nodeA, pending.nodeB, dimension, List.of(light), List.of(light),
					color, StopLink.PHASE_OFF, false));
		}
		changed();
	}

	private static int indexOf(String dimension, BlockPos nodeA, BlockPos nodeB) {
		for (int i = 0; i < LINKS.size(); i++) {
			StopLink link = LINKS.get(i);
			if (link.dimension().equals(dimension) && link.nodeA().equals(nodeA) && link.nodeB().equals(nodeB)) {
				return i;
			}
		}
		return -1;
	}

	private static void changed() {
		snapshotDirty = true;
		refresh();
		if (server != null) {
			save(server);
			// 这次存盘已经把刚刷新的灯快照一起写了，别再让下一个 tick 重复写一遍
			snapshotsDirty = false;
		}
		broadcastSync();
	}

	private static void broadcastSync() {
		if (server == null) {
			return;
		}
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			sendAll(player);
		}
	}

	/**
	 * 服务端是否处于“单人暂停”。
	 *
	 * <p>{@code MinecraftServer#isPaused()} 在 1.21 上存在，但仍用反射问一声：万一换到没有该方法的
	 * 运行时不至于崩，只是失去“暂停期间不拦车”这一层保护。</p>
	 */
	private static boolean pausedByGameMenu(MinecraftServer srv) {
		try {
			Object value = srv.getClass().getMethod("isPaused").invoke(srv);
			return value instanceof Boolean paused && paused;
		} catch (Throwable ignored) {
			return false;
		}
	}

	/** 每 tick 重算一次的拦车快照；顺带清掉“红绿灯已经被拆掉”的连线。 */
	private static void tick(MinecraftServer srv, boolean broadcast) {
		// 单人暂停（ESC / 失焦）：世界时钟停走、灯色冻在原地，而 MTR 的仿真仍按真实时间推进，
		// 于是任何红灯都变成永久红灯。这里把区间整体停用（空快照），列车不再被灯拦住；
		// LINKS 与灯快照一律不动，恢复后下一 tick 立刻重建，界面上的连线状态也不会闪。
		final boolean paused = pausedByGameMenu(srv);
		StopBlocking.setPaused(paused);
		if (paused) {
			if (StopBlocking.snapshot().length != 0) {
				StopBlocking.update(new long[0]);
			}
			snapshotDirty = true;
			return;
		}
		prunePending(srv);
		// 维度 → 世界只在本 tick 解析一次：原来每条绑定都要遍历全部世界并 toString 比较。
		Map<String, ServerLevel> levels = LINKS.isEmpty() ? Map.of() : levelsByDimension(srv);
		boolean stateChanged = false;
		boolean structureChanged = false;
		for (int i = LINKS.size() - 1; i >= 0; i--) {
			StopLink link = LINKS.get(i);
			ServerLevel level = levels.get(link.dimension());
			if (level != null) {
				StopLink pruned = pruneMissingLights(level, link);
				if (pruned != link) {
					structureChanged = true;
					if (pruned == null) {
						LINKS.remove(i);
						continue;
					}
					LINKS.set(i, pruned);
					link = pruned;
				}
			}
			int phase = phaseOf(level, link);
			boolean active = phase == StopLink.PHASE_RED || phase == StopLink.PHASE_YELLOW;
			if (link.phase() != phase || link.active() != active) {
				LINKS.set(i, link.withState(phase, active));
				stateChanged = true;
			}
		}
		if (snapshotDirty || structureChanged || stateChanged) {
			long[] data = new long[LINKS.size() * StopBlocking.stride()];
			for (int i = 0; i < LINKS.size(); i++) {
				StopLink link = LINKS.get(i);
				int base = i * StopBlocking.stride();
				data[base] = link.nodeA().getX();
				data[base + 1] = link.nodeA().getY();
				data[base + 2] = link.nodeA().getZ();
				data[base + 3] = link.nodeB().getX();
				data[base + 4] = link.nodeB().getY();
				data[base + 5] = link.nodeB().getZ();
				data[base + 6] = link.active() ? 1L : 0L;
			}
			StopBlocking.update(data);
			snapshotDirty = false;
		}
		if (structureChanged) {
			pruneSnapshots();
		}
		if ((structureChanged || snapshotsDirty) && broadcast) {
			save(srv);
			snapshotsDirty = false;
		}
		if ((structureChanged || stateChanged) && broadcast) {
			broadcastSync();
		}
	}

	/**
	 * 四连点里已经选好的节点 / 红绿灯被拆掉后立刻作废，并把新的“空状态”推给点击者。
	 *
	 * <p>只连了一根线（选了节点和灯、还没点终点）时，客户端画的那条线只是<b>预览线</b>，
	 * 不在 {@link #LINKS} 里，拆灯的时候没有任何地方会去清它，于是线就一直挂在空气上；
	 * 四连点走完（两根线）以后用的是正式绑定，拆灯会被 {@link #pruneMissingLights} 清掉，
	 * 所以才出现“连一根线时不删、连两根线时正常”。</p>
	 *
	 * <p>区块没加载就先留着，避免“走远了 = 拆掉了”的误判。</p>
	 */
	private static void prunePending(MinecraftServer srv) {
		if (PENDING.isEmpty()) {
			return;
		}
		for (Map.Entry<UUID, Pending> entry : List.copyOf(PENDING.entrySet())) {
			ServerPlayer player = srv.getPlayerList().getPlayer(entry.getKey());
			if (player == null) {
				PENDING.remove(entry.getKey());
				continue;
			}
			Pending pending = entry.getValue();
			ServerLevel level = (ServerLevel) player.level();
			boolean changed = false;
			if (pending.light != null && level.isLoaded(pending.light)
					&& !isLight(level.getBlockState(pending.light))) {
				pending.light = null;
				changed = true;
			}
			if (pending.nodeB != null && level.isLoaded(pending.nodeB)
					&& !isRailNode(level.getBlockState(pending.nodeB))) {
				pending.nodeB = null;
				changed = true;
			}
			if (pending.nodeA != null && level.isLoaded(pending.nodeA)
					&& !isRailNode(level.getBlockState(pending.nodeA))) {
				pending.nodeA = null;
				pending.light = null;
				pending.nodeB = null;
				changed = true;
			}
			if (!changed) {
				continue;
			}
			if (pending.nodeA == null && pending.light == null && pending.nodeB == null) {
				PENDING.remove(entry.getKey());
			}
			sendPending(player, pending, net.minecraft.world.InteractionHand.MAIN_HAND);
		}
	}

	/**
	 * 红绿灯被拆掉（或被换成别的方块）后，和它连着的线自动全删：两端一起摘掉这盏灯，
	 * 一条线两盏灯都没了就连同这条绑定一起消失；别的红绿灯、别的线一点不动。
	 *
	 * @return 改过的绑定；什么都没变返回原对象；两端都不剩灯了返回 {@code null}
	 */
	private static StopLink pruneMissingLights(ServerLevel level, StopLink link) {
		List<BlockPos> lightsA = pruneMissing(level, link.lightsA());
		List<BlockPos> lightsB = pruneMissing(level, link.lightsB());
		if (lightsA == link.lightsA() && lightsB == link.lightsB()) {
			return link;
		}
		if (lightsA.isEmpty() && lightsB.isEmpty()) {
			return null;
		}
		return new StopLink(link.nodeA(), link.nodeB(), link.dimension(), lightsA, lightsB,
				link.color(), link.phase(), link.active());
	}

	/** 区块没加载就先留着，避免“卸载区块 = 拆掉红绿灯”的误删。 */
	private static List<BlockPos> pruneMissing(ServerLevel level, List<BlockPos> lights) {
		// 一遍过：原来是“先整份复制、再逐个 remove(Object)”，每删一盏都要从头扫一次，灯多的区间是 O(n²)。
		// 现在直接挑出要留的，顺序与原表一致，返回结果与原来完全相同。
		List<BlockPos> kept = null;
		for (int i = 0; i < lights.size(); i++) {
			BlockPos pos = lights.get(i);
			if (!level.isLoaded(pos) || level.getBlockState(pos).getBlock() instanceof TrafficLightC3Block) {
				if (kept != null) {
					kept.add(pos);
				}
				continue;
			}
			if (kept == null) {
				kept = new ArrayList<>(lights.size());
				for (int j = 0; j < i; j++) {
					kept.add(lights.get(j));
				}
			}
		}
		return kept == null ? lights : kept;
	}

	private static void refresh() {
		if (server != null) {
			tick(server, false);
		}
	}

	/** 区间相位：交集里的灯，任一绿灯 → 绿；否则有红 → 红；否则有黄 → 黄；都不在 → 灭。 */
	private static int phaseOf(ServerLevel level, StopLink link) {
		if (level == null) {
			return StopLink.PHASE_OFF;
		}
		// 直接遍历 A 端灯表、用 B 端灯表做交集判断：不再为每 tick 的每条绑定新建一个 List。
		final long gameTime = level.getGameTime();
		boolean any = false;
		boolean green = false;
		boolean red = false;
		boolean yellow = false;
		for (BlockPos light : link.lightsA()) {
			if (!link.lightsB().contains(light)) {
				continue;
			}
			any = true;
			int phase = lightPhase(level, light, gameTime);
			if (phase == StopLink.PHASE_GREEN) {
				green = true;
			} else if (phase == StopLink.PHASE_RED) {
				red = true;
			} else if (phase == StopLink.PHASE_YELLOW) {
				yellow = true;
			}
		}
		if (!any) {
			return StopLink.PHASE_OFF;
		}
		if (green) {
			return StopLink.PHASE_GREEN;
		}
		if (red) {
			return StopLink.PHASE_RED;
		}
		if (yellow) {
			return StopLink.PHASE_YELLOW;
		}
		return StopLink.PHASE_OFF;
	}

	/**
	 * 单盏灯当前的颜色；方块被拆掉、关机、或不是动态红绿灯时返回 {@link StopLink#PHASE_OFF}。
	 *
	 * <p><b>区块没加载时不读方块：</b>灯色只取决于“哪种灯 + 是否关机”，所以先用
	 * {@link #LIGHT_SNAPSHOTS} 里抄下的身份快照算；只有区块已加载时才去读方块（那时读的才是
	 * 权威状态），顺手把快照校正回最新。这样区间在区块卸载后照常运行，也不会因为每 tick 读方块
	 * 而把区块重新加载起来。</p>
	 *
	 * <p><b>快照缺失：</b>从不存在的灯（旧存档、或重启后这盏灯所在区块还没被加载过）按“灭 / 不拦车”
	 * 处理，等它第一次被加载时自动补上，宁可少拦也不误拦。</p>
	 */
	private static int lightPhase(ServerLevel level, BlockPos pos, long gameTime) {
		if (!level.isLoaded(pos)) {
			Map<BlockPos, LightSnap> snapshots = LIGHT_SNAPSHOTS.get(DimensionIds.of(level));
			LightSnap snap = snapshots == null ? null : snapshots.get(pos);
			if (snap == null || !(snap.block() instanceof TrafficLightC3Block light)) {
				return StopLink.PHASE_OFF;
			}
			return phaseOfLight(level, pos, light, snap.off(), gameTime, snap.offsetTicks());
		}
		BlockState state = level.getBlockState(pos);
		if (!(state.getBlock() instanceof TrafficLightC3Block light)) {
			return StopLink.PHASE_OFF;
		}
		boolean off = state.hasProperty(TrafficLightC3Block.DISPLAY)
				&& state.getValue(TrafficLightC3Block.DISPLAY) == Display.OFF;
		rememberLight(level, pos, light, off);
		// 区块已加载：偏移由 phaseAt 自己从方块实体里取，这里不再重复加
		return phaseOfLight(level, pos, light, off, gameTime, 0);
	}

	/**
	 * 记下这盏灯的身份；只在真的变了（换灯、开关机、改偏移、第一次被看到）时才写，并标记需要重新存盘。
	 *
	 * <p>偏移也进快照：区块卸载后灯色仍要按“这盏灯自己的时间轴”算，否则区间会在区块卸载瞬间跳相位。</p>
	 */
	private static void rememberLight(ServerLevel level, BlockPos pos, Block block, boolean off) {
		String dimension = DimensionIds.of(level);
		Map<BlockPos, LightSnap> snapshots = LIGHT_SNAPSHOTS.get(dimension);
		if (snapshots == null) {
			snapshots = new HashMap<>();
			LIGHT_SNAPSHOTS.put(dimension, snapshots);
		}
		final int offsetTicks = com.mzycab.mzyctransit.block.entity.TrafficLightDisplayBlockEntity
				.offsetAt(level, pos);
		LightSnap snap = snapshots.get(pos);
		if (snap != null && snap.block() == block && snap.off() == off
				&& snap.offsetTicks() == offsetTicks) {
			return;
		}
		snapshots.put(pos, new LightSnap(block, off, offsetTicks));
		snapshotsDirty = true;
	}

	/** 绑定结构变了：丢掉不再被任何绑定引用的灯快照，免得存档越攒越多。 */
	private static void pruneSnapshots() {
		for (Map<BlockPos, LightSnap> snapshots : LIGHT_SNAPSHOTS.values()) {
			if (snapshots.isEmpty()) {
				continue;
			}
			snapshots.keySet().removeIf(pos -> {
				for (StopLink link : LINKS) {
					if (link.usesLight(pos)) {
						return false;
					}
				}
				return true;
			});
		}
	}

	/**
	 * 拿到灯的身份（方块实例 + 是否关机）之后算颜色，已加载 / 未加载两条路共用。
	 *
	 * <p>只有相位 5（黄闪）的灯才参与自定义相位板：没被路口接管时按绿灯放行（它就是“还没配相位的
	 * 黄闪灯”，挂进闭塞区间时不拦车），被接管后按路口算出来的红/绿/黄走。相位 1–4 的灯一律按
	 * 自己的相位表走。</p>
	 *
	 * <p>这里不含任何“会加载区块”的读取：相位表灯吃 {@code gameTime + 该灯的初始偏移}，
	 * 相位 6 的灯查的是内存里的按钮分组，相位 5 的路口覆盖查的是存档里的相位数据，
	 * 所以区块卸载与否结果都一样（未加载时偏移由 {@link LightSnap} 补上）。</p>
	 */
	private static int phaseOfLight(ServerLevel level, BlockPos pos, TrafficLightC3Block light, boolean off,
			long gameTime, int offsetTicks) {
		if (off) {
			return StopLink.PHASE_OFF;
		}
		final boolean buttonDriven = light instanceof com.mzycab.mzyctransit.block.Phase6Light;
		// 只有相位 5（黄闪）的灯才是自定义相位板的候选灯——和客户端渲染
		// （TrafficLightDisplayRenderer 只对 preset==FLASHING_PRESET 取路口覆盖）保持同一口径。
		// 相位 1–4 的灯即使落在路口范围里，也一律按自己的相位表走；否则它们会掉进下面
		// “路口接管了但这一列没设置”的黄闪分支，线一直黄、绿灯也照样拦车。
		final boolean junctionLight = !buttonDriven && light instanceof TrafficLightPlanBlock plan
				&& plan.preset() == TrafficLightPlan.FLASHING_PRESET;
		final CustomPhaseJunction controlling = junctionLight
				? CustomPhaseData.get(level).controlling(pos.getX(), pos.getZ())
				: null;
		// 与 phaseData.displayAt 等价，但把已经算出来的路口直接传下去，不再二次遍历路口表。
		// 相位 6 的灯只认按钮分组，不参与自定义相位板。
		Display display = controlling == null ? null
				: controlling.display(CustomPhaseJunction.columnKey(pos.getX(), pos.getZ()), gameTime);
		final int phase;
		if (display == null) {
			if (controlling != null) {
				// 路口已被相位接管，但当前相位里这一列是灰色的：保持黄闪，不算绿灯放行
				phase = StopLink.PHASE_YELLOW;
			} else if (junctionLight) {
				// 相位 5 的黄闪灯没被路口接管：它就是“还没配相位的黄闪灯”，不拦车
				phase = StopLink.PHASE_GREEN;
			} else {
				phase = phaseOfDisplay(light.phaseAt(level, pos, gameTime + offsetTicks));
			}
		} else {
			phase = phaseOfDisplay(display);
		}
		// 同一盏灯可以同时连红绿灯区间和避让区间：避让区间里有车时它被压成红，
		// 这里的闭塞区间就跟着拦车（绿读秒阶段照常放行）。灯自己的颜色是底色。
		return AvoidServer.mergeLightPhase(level, pos, phase);
	}

	/** 灯面颜色 → 拦车相位。 */
	private static int phaseOfDisplay(Display display) {
		if (display.isGreenFamily()) {
			return StopLink.PHASE_GREEN;
		}
		if (display.isRedFamily()) {
			return StopLink.PHASE_RED;
		}
		if (display.isYellow()) {
			return StopLink.PHASE_YELLOW;
		}
		return StopLink.PHASE_OFF;
	}

	/**
	 * 本 tick 的“维度 id → 世界”映射，每条绑定按 id 直接取，不再逐个世界字符串比较。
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
			LEVELS.put(DimensionIds.of(level), level);
		}
		levelsSignature = signature;
		return LEVELS;
	}

	/** 手持的彩色信号连接器是哪种颜色（RGB）；不是连接器时返回 0。 */
	private static int connectorColor(ItemStack stack) {
		if (stack.isEmpty()) {
			return 0;
		}
		String id = BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
		String prefix = null;
		if (id.startsWith(CopiedSignalItems.CONNECTOR_PREFIX)) {
			prefix = CopiedSignalItems.CONNECTOR_PREFIX;
		} else if (id.startsWith(CopiedSignalItems.REMOVER_PREFIX)) {
			prefix = CopiedSignalItems.REMOVER_PREFIX;
		}
		if (prefix == null) {
			return 0;
		}
		Integer color = CONNECTOR_COLORS.get(id.substring(prefix.length()));
		return color == null ? 0 : color;
	}

	// ---------------------------------------------------------------- 同步给客户端（高亮与两条边线）

	private static void sendAll(ServerPlayer player) {
		FriendlyByteBuf buf = PacketByteBufs.create();
		buf.writeVarInt(LINKS.size());
		for (StopLink link : LINKS) {
			buf.writeBlockPos(link.nodeA());
			buf.writeBlockPos(link.nodeB());
			buf.writeVarInt(link.color());
			buf.writeByte(link.phase());
			buf.writeVarInt(link.lightsA().size());
			for (BlockPos light : link.lightsA()) {
				buf.writeBlockPos(light);
			}
			buf.writeVarInt(link.lightsB().size());
			for (BlockPos light : link.lightsB()) {
				buf.writeBlockPos(light);
			}
		}
		ServerPlayNetworking.send(player, RawPayload.of(SYNC_CHANNEL, buf));
	}

	// ---------------------------------------------------------------- 持久化（世界存档根目录）

	private static Path file(MinecraftServer srv) {
		return srv.getWorldPath(LevelResource.ROOT).resolve("mzycTransit-stop-links.json");
	}

	private static void load(MinecraftServer srv) {
		LINKS.clear();
		LIGHT_SNAPSHOTS.clear();
		snapshotDirty = true;
		Path path = file(srv);
		if (!Files.exists(path)) {
			return;
		}
		try {
			JsonObject root = JsonParser.parseString(Files.readString(path, StandardCharsets.UTF_8)).getAsJsonObject();
			readLightSnapshots(root);
			JsonArray array = root.getAsJsonArray("links");
			if (array == null) {
				return;
			}
			for (JsonElement element : array) {
				JsonObject entry = element.getAsJsonObject();
				BlockPos a = readPos(entry.getAsJsonArray("a"));
				BlockPos b = readPos(entry.getAsJsonArray("b"));
				if (a == null || b == null) {
					continue;
				}
				String dimension = entry.has("dim") ? entry.get("dim").getAsString() : "minecraft:overworld";
				List<BlockPos> lightsA = readPosList(entry.getAsJsonArray("lightsA"));
				List<BlockPos> lightsB = readPosList(entry.getAsJsonArray("lightsB"));
				// 旧存档（木棍时代）：一条绑定只有一盏灯，两端都算绑了它
				BlockPos legacy = readPos(entry.getAsJsonArray("light"));
				if (lightsA.isEmpty() && lightsB.isEmpty() && legacy != null) {
					lightsA = List.of(legacy);
					lightsB = List.of(legacy);
				}
				if (lightsA.isEmpty() && lightsB.isEmpty()) {
					continue;
				}
				int color = entry.has("color") ? entry.get("color").getAsInt() : 0;
				LINKS.add(new StopLink(a, b, dimension, lightsA, lightsB, color, StopLink.PHASE_OFF, false));
			}
		} catch (IOException | RuntimeException exception) {
			MzycTransit.LOGGER.warn("读取红绿灯阻塞区间失败，本次以空表启动", exception);
		}
	}

	private static BlockPos readPos(JsonArray array) {
		if (array == null || array.size() < 3) {
			return null;
		}
		return new BlockPos(array.get(0).getAsInt(), array.get(1).getAsInt(), array.get(2).getAsInt());
	}

	private static List<BlockPos> readPosList(JsonArray array) {
		if (array == null || array.isEmpty()) {
			return List.of();
		}
		List<BlockPos> result = new ArrayList<>(array.size());
		for (JsonElement element : array) {
			if (element != null && element.isJsonArray()) {
				BlockPos pos = readPos(element.getAsJsonArray());
				if (pos != null) {
					result.add(pos);
				}
			}
		}
		return result;
	}

	/**
	 * 读回灯的身份快照（区块没加载时靠它算灯色）。
	 *
	 * <p>方块写成注册表 id 而不是方块状态编号：状态编号是本次启动现分配的，跨存档不稳定。
	 * 认不出的 id（模组换了、灯被删了）直接跳过，那盏灯退回“未加载就不拦车”。</p>
	 */
	private static void readLightSnapshots(JsonObject root) {
		JsonArray array = root.getAsJsonArray("lights");
		if (array == null) {
			return;
		}
		for (JsonElement element : array) {
			if (element == null || !element.isJsonObject()) {
				continue;
			}
			JsonObject entry = element.getAsJsonObject();
			BlockPos pos = readPos(entry.getAsJsonArray("p"));
			if (pos == null || !entry.has("b")) {
				continue;
			}
			ResourceLocation id = ResourceLocation.tryParse(entry.get("b").getAsString());
			if (id == null || !BuiltInRegistries.BLOCK.containsKey(id)) {
				continue;
			}
			Block block = BuiltInRegistries.BLOCK.get(id);
			if (!(block instanceof TrafficLightC3Block)) {
				continue;
			}
			boolean off = entry.has("o") && entry.get("o").getAsBoolean();
			// 旧存档没有偏移键 → 0，与升级前一致
			int offsetTicks = entry.has("of") ? Math.max(0, entry.get("of").getAsInt()) : 0;
			String dimension = entry.has("dim") ? entry.get("dim").getAsString() : "minecraft:overworld";
			LIGHT_SNAPSHOTS.computeIfAbsent(dimension, key -> new HashMap<>())
					.put(pos, new LightSnap(block, off, offsetTicks));
		}
	}

	private static void save(MinecraftServer srv) {
		JsonObject root = new JsonObject();
		JsonArray array = new JsonArray();
		for (StopLink link : LINKS) {
			if (!link.hasAnyLight()) {
				// 删完线、还没重新绑灯的区间不写盘（区间本身是 MTR 的染色，不归这里管）
				continue;
			}
			JsonObject entry = new JsonObject();
			entry.add("a", writePos(link.nodeA()));
			entry.add("b", writePos(link.nodeB()));
			entry.addProperty("dim", link.dimension());
			entry.addProperty("color", link.color());
			entry.add("lightsA", writePosList(link.lightsA()));
			entry.add("lightsB", writePosList(link.lightsB()));
			array.add(entry);
		}
		root.add("links", array);
		// 只写还被绑定引用的灯：结构与 LINKS 同步，不会因为删区间留下垃圾条目
		JsonArray lights = new JsonArray();
		for (Map.Entry<String, Map<BlockPos, LightSnap>> dimension : LIGHT_SNAPSHOTS.entrySet()) {
			for (Map.Entry<BlockPos, LightSnap> entry : dimension.getValue().entrySet()) {
				JsonObject object = new JsonObject();
				object.add("p", writePos(entry.getKey()));
				object.addProperty("dim", dimension.getKey());
				object.addProperty("b", BuiltInRegistries.BLOCK.getKey(entry.getValue().block()).toString());
				if (entry.getValue().off()) {
					object.addProperty("o", true);
				}
				if (entry.getValue().offsetTicks() != 0) {
					// 区块卸载后要靠这个值把灯色对齐，不写就会在卸载瞬间跳相位
					object.addProperty("of", entry.getValue().offsetTicks());
				}
				lights.add(object);
			}
		}
		root.add("lights", lights);
		try {
			Path path = file(srv);
			Files.createDirectories(path.getParent());
			Files.writeString(path, root.toString(), StandardCharsets.UTF_8);
		} catch (IOException exception) {
			MzycTransit.LOGGER.warn("保存红绿灯阻塞区间失败", exception);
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
	/** 给避让区间做互斥用：这个位置是不是某条红绿灯区间绑过的灯。 */
	public static boolean usesLight(BlockPos pos) {
		synchronized (LINKS) {
			for (StopLink link : LINKS) {
				if (link.usesLight(pos)) {
					return true;
				}
			}
		}
		return false;
	}

	/** 一个玩家正在进行的四连点。 */
	private static final class Pending {
		private BlockPos nodeA;
		private BlockPos light;
		private BlockPos nodeB;

		private void reset() {
			nodeA = null;
			light = null;
			nodeB = null;
		}
	}
}
