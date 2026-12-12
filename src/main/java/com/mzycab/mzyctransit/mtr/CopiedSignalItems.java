package com.mzycab.mzyctransit.mtr;

import com.mzycab.mzyctransit.MzycTransit;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * MTR「信号连接器 / 信号移除器」在本模组内的复制品（白色一套：连接器 + 移除器 = 2 个物品）。
 *
 * <p><b>为什么是复制品：</b>原版 MTR 的信号连接器点两个区间节点给中间那段轨道染色，但它不认红绿灯；
 * 本模组需要在“点节点 → 点红绿灯 → 点节点 b”时顺手把这盏灯绑到这段区间上。以前的做法是
 * 旁听 MTR 物品的右键、并往它的物品 NBT 里塞 {@code pos} 标签，等于改了 MTR 的物品行为；
 * 现在改为在本模组里注册一套独立物品，绑定逻辑只认这一套，MTR 自己的连接器不再被触碰。</p>
 *
 * <p><b>为什么不重写一遍：</b>MTR 的物品类本身就是“两下点节点 → 发一个 {@code SignalModification}
 * 给 MTR 服务端数据”，复制一份等于重写染色、区间校验、颜色解析等一大票内部逻辑。
 * 这里直接实例化 MTR 的信号连接器类（MTR 为 MIT 许可，见 README 与 THIRD_PARTY_NOTICES.txt），
 * 物品 id、模型、贴图、名字都是本模组自己的，行为与 MTR 原版逐字一致。</p>
 *
 * <p><b>为什么用反射而不是直接 new：</b>MTR 的包名随版本变（{@code org.mtr.mod.item} 配
 * {@code ItemSettings}、{@code org.mtr.item} 配 {@code Item.Properties}、老版是 {@code mtr.item}
 * 配 {@code DyeColor}）。直接 import 任意一边，玩家装别的版本就会 {@code NoClassDefFoundError}，
 * 而且是在登记那一刻炸、被上层 catch 住后整组物品静默消失。所以这里只按类名探测，谁在就用谁。</p>
 *
 * <p><b>没有 MTR 也一样能用：</b>这 2 件不只是“MTR 区间连接器”。相位 6 的“红绿灯 ↔ 手动按钮”连线
 * （{@code Phase6Server}）、移除器删线、以及手持时画出的连线预览，全部由本模组自己的右键监听
 * （{@code StopBindingClient} / {@code StopBindingServer}）按<b>注册名</b>处理，不碰 MTR 的任何类型；
 * 没装 MTR 时它们仍是完整可用的工具，只有“两下点轨道节点给 MTR 区间染色”做不了
 * （轨道节点本身就是 MTR 的方块）。</p>
 */
public final class CopiedSignalItems {
	/**
	 * 只保留白色一套（区间创建器 / 区间删除器），其余 15 色已删除。
	 * 颜色序号 0 就是原版染料表的白色，MTR 的 {@code ItemSignalModifier.COLORS} 也按这个顺序存 RGB。
	 */
	public static final String[] COLORS = { "white" };

	/** 复制品连接器的注册名前缀（后接颜色名）。 */
	public static final String CONNECTOR_PREFIX = MzycTransit.MOD_ID + ":signal_connector_";
	/** 复制品移除器的注册名前缀（后接颜色名）。 */
	public static final String REMOVER_PREFIX = MzycTransit.MOD_ID + ":signal_remover_";

	/** 橙色在 MTR 的 {@code COLORS} / 染料表里的序号（避让工具用它，轨道区间就是橙色）。 */
	public static final int ORANGE_COLOUR = 1;

	/** MTR 1.20 系：{@code org.mtr.mod.item.ItemSignalModifier(boolean, int, ItemSettings)}。 */
	private static final int FLAVOUR_MTR_MOD = 4;
	/** MTR 1.21 系：{@code org.mtr.item.ItemSignalModifier(boolean, int, Item.Properties)}。 */
	private static final int FLAVOUR_MTR_ITEM = 5;
	/** MTR 3.x：{@code mtr.item.ItemSignalModifier(boolean, DyeColor)}。 */
	private static final int FLAVOUR_MTR_OLD = 3;

	private static final List<Item> CONNECTORS = new ArrayList<>();
	private static final List<Item> REMOVERS = new ArrayList<>();

	private CopiedSignalItems() {
	}

	/** 复制品连接器，按 {@link #COLORS} 顺序。 */
	public static List<Item> connectors() {
		return Collections.unmodifiableList(CONNECTORS);
	}

	/** 复制品移除器，按 {@link #COLORS} 顺序。 */
	public static List<Item> removers() {
		return Collections.unmodifiableList(REMOVERS);
	}

	/** 连接器 + 移除器，注册顺序。 */
	public static List<Item> all() {
		List<Item> items = new ArrayList<>(CONNECTORS.size() + REMOVERS.size());
		items.addAll(CONNECTORS);
		items.addAll(REMOVERS);
		return items;
	}

	/** 本模组的连接器/移除器（按注册名判断，不要求 MTR 在场）。 */
	public static boolean isModifier(ItemStack stack) {
		if (stack.isEmpty()) {
			return false;
		}
		String id = BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
		return id.startsWith(CONNECTOR_PREFIX) || id.startsWith(REMOVER_PREFIX);
	}

	/**
	 * 注册白色一套复制品物品（连接器 + 移除器）。永远注册：有可用的 MTR 物品类就用它，
	 * 否则用本模组自己的工具物品顶上；创建失败也只退化成同 id 的本模组工具，不会让整个模组起不来。
	 */
	public static void register() {
		int flavour = detectFlavour();
		for (int i = 0; i < COLORS.length; i++) {
			Item connector = create(flavour, true, i);
			Item remover = create(flavour, false, i);
			Registry.register(BuiltInRegistries.ITEM, id("signal_connector_" + COLORS[i]), connector);
			Registry.register(BuiltInRegistries.ITEM, id("signal_remover_" + COLORS[i]), remover);
			CONNECTORS.add(connector);
			REMOVERS.add(remover);
		}
		MzycTransit.LOGGER.info("已注册信号连接器/移除器复制品 " + CONNECTORS.size() + " + " + REMOVERS.size()
				+ " 个（" + (flavour == 0 ? "无可用 MTR 物品类，按本模组工具登记（可连手动红绿灯/按钮）" : "MTR 物品类 " + flavour) + "）");
	}

	/** 探测 MTR 用的物品类，返回 0 表示没有可用的。 */
	private static int detectFlavour() {
		if (findClass("org.mtr.mod.item.ItemSignalModifier") != null
				&& findClass("org.mtr.mapping.holder.ItemSettings") != null) {
			return FLAVOUR_MTR_MOD;
		}
		if (findClass("org.mtr.item.ItemSignalModifier") != null) {
			return FLAVOUR_MTR_ITEM;
		}
		if (findClass("mtr.item.ItemSignalModifier") != null) {
			return FLAVOUR_MTR_OLD;
		}
		return 0;
	}

	/** 只探测类是否可加载，不触发静态初始化。 */
	private static Class<?> findClass(String name) {
		try {
			return Class.forName(name, false, CopiedSignalItems.class.getClassLoader());
		} catch (Throwable ignored) {
			return null;
		}
	}

	/**
	 * 造一件指定颜色的复制品（避让区间那两件走这里，颜色取橙色）。
	 *
	 * <p>和白色那一套一样：有可用的 MTR 物品类就用它，点两个轨道节点就能建 / 拆一段 MTR 的
	 * 橙色信号区间，手持时也有 MTR 的节点与轨道叠加层；没有就退化成同 id 的本模组工具。</p>
	 */
	public static Item createModifier(boolean connector, int slot) {
		Item item = null;
		try {
			item = createMtrItem(detectFlavour(), connector, slot);
		} catch (Throwable thrown) {
			MzycTransit.LOGGER.error("创建" + (connector ? "连接器" : "移除器") + "复制品失败（颜色 "
					+ slot + "），改用本模组工具", thrown);
		}
		return item != null ? item : new Item(new Item.Properties().stacksTo(1));
	}

	/** 造一件物品：MTR 版失败就退化成同 id 的本模组工具（右键由本模组自己的监听器处理）。 */
	private static Item create(int flavour, boolean connector, int slot) {
		Item item = null;
		try {
			item = createMtrItem(flavour, connector, slot);
		} catch (Throwable thrown) {
			MzycTransit.LOGGER.error("创建" + (connector ? "连接器" : "移除器") + "复制品失败（" + COLORS[slot]
					+ "），该颜色改用本模组工具", thrown);
		}
		return item != null ? item : new Item(new Item.Properties().stacksTo(1));
	}

	/** 按探测到的 MTR 版本用反射造物品；三个版本都不硬链接。 */
	private static Item createMtrItem(int flavour, boolean connector, int slot) throws Exception {
		if (flavour == FLAVOUR_MTR_MOD) {
			Class<?> type = Class.forName("org.mtr.mod.item.ItemSignalModifier");
			Class<?> settingsType = Class.forName("org.mtr.mapping.holder.ItemSettings");
			Object settings = settingsType.getConstructor().newInstance();
			return (Item) type.getConstructor(boolean.class, int.class, settingsType)
					.newInstance(connector, mtrColor(type, slot), settings);
		}
		if (flavour == FLAVOUR_MTR_ITEM) {
			Class<?> type = Class.forName("org.mtr.item.ItemSignalModifier");
			return (Item) type.getConstructor(boolean.class, int.class, Item.Properties.class)
					.newInstance(connector, mtrColor(type, slot), new Item.Properties());
		}
		if (flavour == FLAVOUR_MTR_OLD) {
			Class<?> type = Class.forName("mtr.item.ItemSignalModifier");
			return (Item) type.getConstructor(boolean.class, DyeColor.class)
					.newInstance(connector, DyeColor.values()[slot]);
		}
		return null;
	}

	/** MTR 新版要的是 int RGB：先读它自己的 {@code COLORS}，读不到就按染料焰火色兜底。 */
	private static int mtrColor(Class<?> type, int slot) {
		try {
			Object value = type.getField("COLORS").get(null);
			if (value instanceof int[] colors && slot < colors.length) {
				return colors[slot];
			}
		} catch (Throwable ignored) {
			// 没有 COLORS 字段：走下面的兜底
		}
		return DyeColor.values()[slot].getFireworkColor();
	}

	private static ResourceLocation id(String name) {
		return ResourceLocation.fromNamespaceAndPath(MzycTransit.MOD_ID, name);
	}

	// ---------------------------------------------------------------- 待选节点（START_POS 组件）

	/**
	 * MTR 4（1.21 系）把“点过的第一个节点”从物品 NBT 的 {@code pos} 标签改成了物品自己的
	 * {@code START_POS} 组件。这里只按类名反射取那个组件类型，任何地方都<b>不能</b>直接写
	 * {@code org.mtr.registry.DataComponentTypes}：不装 MTR 时这 32 件是本模组的普通工具物品，
	 * 硬链接会在点灯/画图标时 {@code NoClassDefFoundError}。
	 */
	private static final Object START_POS_MISSING = new Object();
	/** {@code null} = 还没取到（可能 MTR 的组件还没创建），{@link #START_POS_MISSING} = 确定没有。 */
	private static Object startPosCache;

	/** 物品上 MTR 记的“待选节点”；没有就是 {@code null}。没装 MTR 时恒为 {@code null}。 */
	public static net.minecraft.core.BlockPos startPos(ItemStack stack) {
		net.minecraft.core.component.DataComponentType<?> type = startPosComponent();
		if (type == null || stack.isEmpty()) {
			return null;
		}
		try {
			return stack.get(type) instanceof net.minecraft.core.BlockPos pos ? pos : null;
		} catch (Throwable ignored) {
			return null;
		}
	}

	/** 这件物品上有没有“待选节点”。 */
	public static boolean hasStartPos(ItemStack stack) {
		return startPos(stack) != null;
	}

	/** 摘掉物品上的“待选节点”（只动本模组复制品）。没装 MTR 时什么都不做。 */
	public static void clearStartPos(ItemStack stack) {
		net.minecraft.core.component.DataComponentType<?> type = startPosComponent();
		if (type == null || stack.isEmpty()) {
			return;
		}
		try {
			stack.remove(type);
		} catch (Throwable ignored) {
			// 组件类型对不上：当没有可清的
		}
	}

	/** 反射取 {@code org.mtr.registry.DataComponentTypes.START_POS} 的组件类型。 */
	private static net.minecraft.core.component.DataComponentType<?> startPosComponent() {
		Object cached = startPosCache;
		if (cached == START_POS_MISSING) {
			return null;
		}
		if (cached instanceof net.minecraft.core.component.DataComponentType<?> type) {
			return type;
		}
		try {
			// initialize=false：不替 MTR 触发它的静态初始化；它自己初始化完之前字段是 null，下次再试
			Class<?> types = Class.forName("org.mtr.registry.DataComponentTypes", false,
					CopiedSignalItems.class.getClassLoader());
			Object holder = types.getField("START_POS").get(null);
			if (holder != null) {
				Object value = holder.getClass().getMethod("get").invoke(holder);
				if (value instanceof net.minecraft.core.component.DataComponentType<?> type) {
					startPosCache = type;
					return type;
				}
			}
		} catch (ClassNotFoundException | NoClassDefFoundError ignored) {
			// 没装 MTR：定死为“没有”，之后不再抛
			startPosCache = START_POS_MISSING;
		} catch (Throwable ignored) {
			// 字段/方法对不上、或组件还没创建：先当没有，下次再试
		}
		return null;
	}
}
