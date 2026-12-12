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
 * 红绿灯区间创建器 / 区间删除器（白色一套，共 2 个物品）。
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
 * （{@code Phase6Server}）、删除器删线、以及手持时画出的连线预览，全部由本模组自己的右键监听
 * （{@code StopBindingClient} / {@code StopBindingServer}）按<b>注册名</b>处理，不碰 MTR 的任何类型；
 * 没装 MTR 时它们仍是完整可用的工具，只有“两下点轨道节点给 MTR 区间染色”做不了
 * （轨道节点本身就是 MTR 的方块）。</p>
 */
public final class CopiedSignalItems {
	/**
	 * 只保留白色一套（区间创建器 / 区间删除器），其余 15 色已删除。
	 * 颜色序号 0 就是原版染料表的白色，MTR 的 {@code ItemSignalModifier.COLORS} 也按这个顺序存 RGB。
	 */
	public static final int WHITE = 0;
	/** 白色在注册名里的后缀。 */
	public static final String WHITE_ID = "white";

	/** 区间创建器的注册名前缀。 */
	public static final String CONNECTOR_PREFIX = MzycTransit.MOD_ID + ":signal_connector_";
	/** 区间删除器的注册名前缀。 */
	public static final String REMOVER_PREFIX = MzycTransit.MOD_ID + ":signal_remover_";

	/** 白色在 MTR 的 {@code COLORS} / 染料表里的序号（就是 {@link #WHITE}）。 */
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
	/** MTR 物品类的探测结果，-1 表示还没探过。 */
	private static int flavour = -1;

	private CopiedSignalItems() {
	}

	/** 区间创建器（白色）。 */
	public static List<Item> connectors() {
		return Collections.unmodifiableList(CONNECTORS);
	}

	/** 区间删除器（白色）。 */
	public static List<Item> removers() {
		return Collections.unmodifiableList(REMOVERS);
	}

	/** 创建器 + 删除器，注册顺序。 */
	public static List<Item> all() {
		List<Item> items = new ArrayList<>(CONNECTORS.size() + REMOVERS.size());
		items.addAll(CONNECTORS);
		items.addAll(REMOVERS);
		return items;
	}

	/** 本模组的区间创建器/删除器（按注册名判断，不要求 MTR 在场）。 */
	public static boolean isModifier(ItemStack stack) {
		if (stack.isEmpty()) {
			return false;
		}
		String id = BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
		return id.startsWith(CONNECTOR_PREFIX) || id.startsWith(REMOVER_PREFIX);
	}

	/**
	 * 注册白色一套：区间创建器 + 区间删除器。永远注册：有可用的 MTR 物品类就用它，
	 * 否则用本模组自己的工具物品顶上；创建失败也只退化成同 id 的本模组工具，不会让模组起不来。
	 */
	public static void register() {
		Item connector = createModifier(true, WHITE);
		Item remover = createModifier(false, WHITE);
		Registry.register(BuiltInRegistries.ITEM, id("signal_connector_" + WHITE_ID), connector);
		Registry.register(BuiltInRegistries.ITEM, id("signal_remover_" + WHITE_ID), remover);
		CONNECTORS.add(connector);
		REMOVERS.add(remover);
		MzycTransit.LOGGER.info("已注册红绿灯区间创建器/删除器 " + CONNECTORS.size() + " + " + REMOVERS.size()
				+ " 个（" + (flavour() == 0 ? "无可用 MTR 物品类，按本模组工具登记（可连手动红绿灯/按钮）" : "MTR 物品类 " + flavour()) + "）");
	}

	/**
	 * 造一件“MTR 信号连接器/删除器”的复制品：有可用的 MTR 物品类就用它（颜色按 {@code slot}），
	 * 否则退化成同 id 的本模组工具（右键由本模组自己的监听器处理）。
	 *
	 * <p>避让区间那两件也走这里，只是颜色取橙色：这样它们和白色那套一样，
	 * 点两个轨道节点就能建 / 拆一段 MTR 的橙色信号区间，手持时也有 MTR 的节点与轨道叠加层。</p>
	 */
	public static Item createModifier(boolean connector, int slot) {
		Item item = null;
		try {
			item = createMtrItem(flavour(), connector, slot);
		} catch (Throwable thrown) {
			MzycTransit.LOGGER.error("创建" + (connector ? "信号连接器" : "信号删除器")
					+ "失败（颜色 " + slot + "），改用本模组工具", thrown);
		}
		return item != null ? item : new Item(new Item.Properties().stacksTo(1));
	}

	/** MTR 物品类的探测结果：只探一次，0 表示没有可用的。 */
	private static int flavour() {
		if (flavour < 0) {
			flavour = detectFlavour();
		}
		return flavour;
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

	/** 造一件物品：MTR 版失败就退化成同 id 的本模组工具（右键由本模组自己的监听器处理）。 */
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
		return new ResourceLocation(MzycTransit.MOD_ID, name);
	}
}
