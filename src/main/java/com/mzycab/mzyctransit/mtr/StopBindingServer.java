package com.mzycab.mzyctransit.mtr;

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
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.fabricmc.fabric.api.networking.v1.PacketSender;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.item.ItemStack;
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
	public static final ResourceLocation CLICK_CHANNEL = new ResourceLocation(MzycTransit.MOD_ID, "stop_click");
	public static final ResourceLocation SYNC_CHANNEL = new ResourceLocation(MzycTransit.MOD_ID, "stop_sync");
	/** 四连点进行到一半时把“已选的节点/红绿灯”发给点击者，客户端马上就能画出那条连线。 */
	public static final ResourceLocation PENDING_CHANNEL = new ResourceLocation(MzycTransit.MOD_ID, "stop_pending");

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
	/** “维度 id → 世界”的逐 tick 复用表：内容每 tick 重填，避免 20 次/秒新建 HashMap。 */
	private static final Map<String, ServerLevel> LEVELS = new HashMap<>();
	/** 同一玩家、同一目标、同一 tick 附近重复送达的点击（主手+副手同时回调）只认一次。 */
	private static final Map<UUID, Click> LAST_CLICK = new HashMap<>();

	/** 临时诊断开关：排查期打一行“点了什么、状态怎么变”，确认没问题后可以关掉。 */
	private static final boolean DEBUG = true;

	private record Click(byte kind, BlockPos pos, long tick) {
	}

	private static void log(String message) {
		if (DEBUG) {
			MzycTransit.LOGGER.info("[红绿灯区间] " + message);
		}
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
			LEVELS.clear();
			StopBlocking.update(new long[0]);
		});
		ServerTickEvents.END_SERVER_TICK.register(srv -> tick(srv, true));
		ServerPlayConnectionEvents.JOIN.register((handler, sender, joined) -> sendAll(handler.getPlayer()));
		ServerPlayConnectionEvents.DISCONNECT.register((handler, left) -> PENDING.remove(handler.getPlayer().getUUID()));

		ServerPlayNetworking.registerGlobalReceiver(CLICK_CHANNEL,
				(MinecraftServer srv, ServerPlayer player, ServerGamePacketListenerImpl handler, FriendlyByteBuf buf,
						PacketSender sender) -> {
					byte kind = buf.readByte();
					BlockPos pos = buf.readBlockPos();
					int hand = buf.readByte();
					srv.execute(() -> onClick(player, kind, pos,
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
			log("忽略重复点击 kind=" + kind + " " + pos.toShortString());
			return;
		}
		LAST_CLICK.put(id, new Click(kind, pos, now));
		if (kind == CLICK_NODE || kind == CLICK_REMOVE_NODE) {
			// 端点必须是 MTR 的区间节点；点到别处（杆子、站台、红绿灯）一律不认
			BlockState nodeState = player.level().getBlockState(pos);
			if (!isRailNode(nodeState)) {
				log("不是 MTR 区间节点，忽略：" + pos.toShortString() + " 方块="
						+ BuiltInRegistries.BLOCK.getKey(nodeState.getBlock()));
				return;
			}
		}
		if (kind == CLICK_LIGHT || kind == CLICK_REMOVE_LIGHT) {
			// 点红绿灯时也做一下挥动，手上那件连接器/移除器会跟着“弹”一下
			swingHoldingModifier(player, hand);
		}
		if (kind == CLICK_BUTTON) {
			// 相位 6：连接器点原版按钮，和刚点的灯配成一组
			if (player.level().getBlockState(pos).getBlock() instanceof net.minecraft.world.level.block.ButtonBlock) {
				swingHoldingModifier(player, hand);
				com.mzycab.mzyctransit.phase6.Phase6Server.clickButton(player, pos);
			}
			return;
		}
		if (kind == CLICK_REMOVE_BUTTON) {
			// 相位 6：移除器点原版按钮，和刚点的灯配对删一条“灯 ↔ 按钮”的线
			if (player.level().getBlockState(pos).getBlock() instanceof net.minecraft.world.level.block.ButtonBlock) {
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
		ServerPlayNetworking.send(player, PENDING_CHANNEL, buf);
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
			var tag = stack.getTag();
			if (tag != null && tag.contains("pos") && BlockPos.of(tag.getLong("pos")).equals(pos)) {
				tag.remove("pos");
				player.inventoryMenu.broadcastChanges();
			}
		}
	}

	private static boolean isModifier(ItemStack stack) {
		return CopiedSignalItems.isModifier(stack);
	}

	/** MTR 的区间节点方块（注册名 {@code mtr:rail}）：只有点在这种方块上才算区间的端点。 */
	private static boolean isRailNode(BlockState state) {
		String id = BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString();
		return id.equals("mtr:rail") || id.equals("mtr:rail_node");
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
		var tag = stack.getOrCreateTag();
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
				log("删除器配对成功：灯 " + pos.toShortString() + " + 按钮 " + button.toShortString());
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
			log("删除器取消预选：" + pos.toShortString());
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
			log("删除器记下目标：" + (kind == CLICK_REMOVE_LIGHT ? "灯 " : "节点 ") + pos.toShortString());
			return;
		}
		BlockPos other = BlockPos.of(tag.getLong(otherKey));
		log("删除器配对成功：" + pos.toShortString() + " + " + other.toShortString());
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
		var tag = stack.getOrCreateTag();
		long nowKey = pos.asLong();
		// 按钮和节点不能配对：点按钮时把待选节点、物品自己的选点一起放掉
		tag.remove(TAG_REMOVE_NODE);
		clearPosTag(stack);
		if (tag.contains(TAG_REMOVE_BUTTON) && tag.getLong(TAG_REMOVE_BUTTON) == nowKey) {
			// 再点一次同一颗按钮 = 取消
			tag.remove(TAG_REMOVE_BUTTON);
			tag.remove(TAG_REMOVE_LIGHT);
			player.inventoryMenu.broadcastChanges();
			log("删除器取消预选：按钮 " + pos.toShortString());
			return;
		}
		if (tag.contains(TAG_REMOVE_LIGHT)) {
			// 先点了灯、现在点按钮：删掉“那盏灯 ↔ 这颗按钮”这一条线
			BlockPos light = BlockPos.of(tag.getLong(TAG_REMOVE_LIGHT));
			tag.remove(TAG_REMOVE_LIGHT);
			tag.remove(TAG_REMOVE_BUTTON);
			player.inventoryMenu.broadcastChanges();
			log("删除器配对成功：灯 " + light.toShortString() + " + 按钮 " + pos.toShortString());
			com.mzycab.mzyctransit.phase6.Phase6Server.unbind(player.level(), light, pos);
			return;
		}
		tag.putLong(TAG_REMOVE_BUTTON, nowKey);
		player.inventoryMenu.broadcastChanges();
		log("删除器记下按钮：" + pos.toShortString());
	}

	/** 把物品自己那份 {@code pos} 标签摘掉（只清本模组复制品的选点，不动任何 MTR 物品）。 */
	private static void clearPosTag(ItemStack stack) {
		var tag = stack.getTag();
		if (tag != null && tag.contains("pos")) {
			tag.remove("pos");
		}
	}

	/** MTR 把这两个节点之间的染色删掉了：这段区间上的绑定连同所有“节点-红绿灯”线一起删。 */
	private static void dropSection(ServerPlayer player, BlockPos node1, BlockPos node2) {
		String dimension = player.level().dimension().location().toString();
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
			log("删区间：" + node1.toShortString() + " ↔ " + node2.toShortString() + "，连同其上的线一起删除");
			changed();
		} else {
			log("删区间：没有 " + node1.toShortString() + " ↔ " + node2.toShortString() + " 这条绑定");
		}
	}

	/** 删掉“这个节点 ↔ 这盏灯”这一条线（只动这一端；区间本身留着）。 */
	private static void removeLine(ServerPlayer player, BlockPos node, BlockPos light) {
		String dimension = player.level().dimension().location().toString();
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
			log("删线：" + node.toShortString() + " ↔ 灯 " + light.toShortString() + "，命中 " + matched + " 条绑定");
			changed();
		} else {
			log("删线失败：没有“" + node.toShortString() + " ↔ 灯 " + light.toShortString()
					+ "”这条线（现有绑定 " + LINKS.size() + " 条）");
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
			log("节点 a = " + pos.toShortString());
			return;
		}
		if (pending.light == null) {
			// 选灯之前又点了节点：改起点，不当作终点
			if (!pending.nodeA.equals(pos)) {
				pending.nodeA = pos;
				log("改起点 a = " + pos.toShortString());
			}
			return;
		}
		if (pending.nodeB == null) {
			if (pending.nodeA.equals(pos)) {
				log("节点与 a 相同，忽略：" + pos.toShortString());
				return;
			}
			pending.nodeB = pos;
			log("节点 b = " + pos.toShortString() + "，区间齐了 → 直接提交灯 " + pending.light.toShortString());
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
			log("重复点节点，保持状态：" + pos.toShortString());
			return;
		}
		pending.reset();
		pending.nodeA = pos;
		log("重新开始，节点 a = " + pos.toShortString());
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
			log("点的不是红绿灯，忽略：" + pos.toShortString() + " 方块="
					+ BuiltInRegistries.BLOCK.getKey(state.getBlock()));
			return;
		}
		if (!(state.getBlock() instanceof TrafficLightC3Block)) {
			log("这盏灯是静态/全能红绿灯，没有相位，不能绑区间：" + pos.toShortString());
			return;
		}
		if (pending.nodeA == null) {
			log("没有起点节点，忽略这盏灯：" + pos.toShortString());
			return;
		}
		if (pending.nodeB == null) {
			pending.light = pos;
			log("待绑灯 = " + pos.toShortString());
			return;
		}
		if (pending.light == null || !pending.light.equals(pos)) {
			log("点在另一盏灯上，且区间已齐，忽略：" + pos.toShortString());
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
		String dimension = player.level().dimension().location().toString();
		int color = connectorColor(player.getItemInHand(hand));
		if (color == 0) {
			color = connectorColor(player.getItemInHand(hand == net.minecraft.world.InteractionHand.MAIN_HAND
					? net.minecraft.world.InteractionHand.OFF_HAND : net.minecraft.world.InteractionHand.MAIN_HAND));
		}
		int index = indexOf(dimension, pending.nodeA, pending.nodeB);
		if (index >= 0) {
			StopLink link = LINKS.get(index);
			if (link.usesLight(light) && link.lightsA().contains(light) && link.lightsB().contains(light)) {
				log("提交：这盏灯已经绑在两端了，跳过 " + light.toShortString());
				return;
			}
			LINKS.set(index, link.withLightAdded(light, color));
			log("提交：已有区间 " + pending.nodeA.toShortString() + "→" + pending.nodeB.toShortString()
					+ " 追加灯 " + light.toShortString() + "，现在共 " + LINKS.size() + " 条绑定");
		} else {
			LINKS.add(new StopLink(pending.nodeA, pending.nodeB, dimension, List.of(light), List.of(light),
					color, StopLink.PHASE_OFF, false));
			log("提交：新建区间 " + pending.nodeA.toShortString() + "→" + pending.nodeB.toShortString()
					+ " 两端都绑灯 " + light.toShortString() + "，现在共 " + LINKS.size() + " 条绑定");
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

	/** 每 tick 重算一次的拦车快照；顺带清掉“红绿灯已经被拆掉”的连线。 */
	private static void tick(MinecraftServer srv, boolean broadcast) {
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
		if (structureChanged && broadcast) {
			save(srv);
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
		List<BlockPos> kept = null;
		for (int i = 0; i < lights.size(); i++) {
			BlockPos pos = lights.get(i);
			if (!level.isLoaded(pos) || level.getBlockState(pos).getBlock() instanceof TrafficLightC3Block) {
				continue;
			}
			if (kept == null) {
				kept = new ArrayList<>(lights);
			}
			kept.remove(pos);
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
		boolean any = false;
		boolean green = false;
		boolean red = false;
		boolean yellow = false;
		for (BlockPos light : link.lightsA()) {
			if (!link.lightsB().contains(light)) {
				continue;
			}
			any = true;
			int phase = lightPhase(level, light);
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
	 * <p>相位 5 的灯只要没被自定义相位板接管，就按绿灯放行——它就是“还没配相位的黄闪灯”，
	 * 挂进闭塞区间时不拦车。被路口相位接管后按路口算出来的红/绿/黄走。</p>
	 */
	private static int lightPhase(ServerLevel level, BlockPos pos) {
		BlockState state = level.getBlockState(pos);
		if (!(state.getBlock() instanceof TrafficLightC3Block light)) {
			return StopLink.PHASE_OFF;
		}
		if (state.hasProperty(TrafficLightC3Block.DISPLAY)
				&& state.getValue(TrafficLightC3Block.DISPLAY) == Display.OFF) {
			return StopLink.PHASE_OFF;
		}
		final boolean buttonDriven = light instanceof com.mzycab.mzyctransit.block.Phase6Light;
		final CustomPhaseData phaseData = CustomPhaseData.get(level);
		final CustomPhaseJunction controlling = phaseData.controlling(pos.getX(), pos.getZ());
		// 与 phaseData.displayAt 等价，但把已经算出来的路口直接传下去，不再二次遍历路口表。
		// 相位 6 的灯只认按钮分组，不参与自定义相位板。
		Display display = buttonDriven || controlling == null ? null
				: controlling.display(CustomPhaseJunction.columnKey(pos.getX(), pos.getZ()), level.getGameTime());
		if (display == null) {
			if (controlling != null && !buttonDriven) {
				// 路口已被相位接管，但当前相位里这一列是灰色的：保持黄闪，不算绿灯放行
				return StopLink.PHASE_YELLOW;
			}
			if (light instanceof TrafficLightPlanBlock plan
					&& plan.preset() == TrafficLightPlan.FLASHING_PRESET) {
				return StopLink.PHASE_GREEN;
			}
			display = light.phaseAt(level, pos, level.getGameTime());
		}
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

	/** 本 tick 的“维度 id → 世界”映射，每条绑定按 id 直接取，不再逐个世界字符串比较。 */
	private static Map<String, ServerLevel> levelsByDimension(MinecraftServer srv) {
		LEVELS.clear();
		for (ServerLevel level : srv.getAllLevels()) {
			LEVELS.put(level.dimension().location().toString(), level);
		}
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
		ServerPlayNetworking.send(player, SYNC_CHANNEL, buf);
	}

	// ---------------------------------------------------------------- 持久化（世界存档根目录）

	private static Path file(MinecraftServer srv) {
		return srv.getWorldPath(LevelResource.ROOT).resolve("mzycTransit-stop-links.json");
	}

	private static void load(MinecraftServer srv) {
		LINKS.clear();
		snapshotDirty = true;
		Path path = file(srv);
		if (!Files.exists(path)) {
			return;
		}
		try {
			JsonObject root = JsonParser.parseString(Files.readString(path, StandardCharsets.UTF_8)).getAsJsonObject();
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