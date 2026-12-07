package com.mzycab.mzyctransit.mtr;

import com.mzycab.mzyctransit.MzycTransit;
import net.minecraft.core.NonNullList;
import net.minecraft.core.Registry;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.ArrayList;
import java.util.List;

/**
 * MTR「信号连接器 / 信号移除器」在本模组内的复制品（16 色 × 连接器 / 移除器 = 32 个物品）。
 *
 * <p><b>为什么是复制品：</b>原版 MTR 的信号连接器点两个区间节点给中间那段轨道染色，但它不认红绿灯；
 * 本模组需要在“点节点 → 点红绿灯 → 点节点 b”时顺手把这盏灯绑到这段区间上。以前的做法是
 * 旁听 MTR 物品的右键、并往它的物品 NBT 里塞 {@code pos} 标签，等于改了 MTR 的物品行为；
 * 现在改为在本模组里注册一套独立物品，绑定逻辑只认这一套，MTR 自己的连接器不再被触碰。</p>
 *
 * <p><b>为什么不重写一遍：</b>MTR 的物品类本身就是“两下点节点 → 发一个 {@code SignalModification}
 * 给 MTR 服务端数据”，复制一份等于重写染色、区间校验、颜色解析等一大票内部逻辑。
 * 这里直接实例化 MTR 的信号连接器类（MTR 为 MIT 许可，见 README 与 THIRD_PARTY_NOTICES.txt），
 * 物品 id、模型、贴图、名字都是本模组自己的，行为与 MTR 原版一致：染料颜色、两次点节点成区间、
 * 失败提示、待选形态全都沿用。</p>
 *
 * <p><b>为什么用反射而不是直接 new：</b>MTR 换了包名。3.2.2 是
 * {@code mtr.item.ItemSignalModifier(boolean, DyeColor)}；4.0.5 是
 * {@code org.mtr.mod.item.ItemSignalModifier(boolean, int, ItemSettings)}。
 * 直接 import 任意一边，另一边在运行期就会 {@code NoClassDefFoundError} —— 而且是在
 * {@code DeferredRegister} 交 lambda 的那一刻炸，被上层 catch 住后整组 32 个物品
 * <b>静默消失</b>（之前的“看不到”就是这么来的）。所以这里只按类名探测，谁在就用谁的构造器。</p>
 *
 * <p><b>为什么实例要“抓在手里”：</b>1.18.2 的自定义标签页只有 {@code fillItemList} 一条路，
 * 而且在玩家<b>点到这个标签页时</b>才执行；靠注册名回查 {@code Registry.ITEM} 一旦落空就是整组不见。
 * 实例创建后立刻按颜色记进固定顺序的表，标签页直接用这批引用；即使 MTR 缺席或某个颜色构造失败，
 * 也用同 id / 同模型 / 同名字的本模组工具顶上，保证 32 个位置都能显示。</p>
 *
 * <p><b>没有 MTR 也照常能用：</b>这 32 件不只是“MTR 区间连接器”。相位 6 的“红绿灯 ↔ 手动按钮”
 * 连线（{@code Phase6Server}）、移除器的删线、以及手持时画出的连线预览，全部由本模组自己的
 * 右键监听（{@link com.mzycab.mzyctransit.client.StopBindingClient}）与
 * {@link com.mzycab.mzyctransit.mtr.StopBindingServer} 按<b>注册名</b>处理，不碰 MTR 的任何类型；
 * 所以没装 MTR 时它们仍是完整可用的工具，只有“点两个轨道节点给 MTR 区间染色”这一项做不了
 * （轨道节点本身就是 MTR 的方块）。</p>
 */
public final class CopiedSignalItems {
	/** 与原版染料同序：MTR 的 {@code ItemSignalModifier.COLORS} 就是按这个顺序存的 RGB。 */
	public static final String[] COLORS = {
			"white", "orange", "magenta", "light_blue", "yellow", "lime", "pink", "gray",
			"light_gray", "cyan", "purple", "blue", "brown", "green", "red", "black" };

	/** 与原版染料同序的 DyeColor，给 3.2.2 的 ItemSignalModifier 用。 */
	private static final DyeColor[] DYE_COLORS = {
			DyeColor.WHITE, DyeColor.ORANGE, DyeColor.MAGENTA, DyeColor.LIGHT_BLUE, DyeColor.YELLOW, DyeColor.LIME, DyeColor.PINK, DyeColor.GRAY,
			DyeColor.LIGHT_GRAY, DyeColor.CYAN, DyeColor.PURPLE, DyeColor.BLUE, DyeColor.BROWN, DyeColor.GREEN, DyeColor.RED, DyeColor.BLACK };

	/** 复制品连接器的注册名前缀（后接颜色名）。 */
	public static final String CONNECTOR_PREFIX = MzycTransit.MOD_ID + ":signal_connector_";
	/** 复制品移除器的注册名前缀（后接颜色名）。 */
	public static final String REMOVER_PREFIX = MzycTransit.MOD_ID + ":signal_remover_";

	/** MTR 4.x：{@code org.mtr.mod.item.ItemSignalModifier(boolean, int, ItemSettings)}。 */
	private static final int FLAVOUR_MTR4 = 4;
	/** MTR 3.x：{@code mtr.item.ItemSignalModifier(boolean, DyeColor)}。 */
	private static final int FLAVOUR_MTR3 = 3;

	/** 已创建出来的连接器实例，下标与 {@link #COLORS} 对齐；创造栏直接用它们排序显示。 */
	private static final Item[] CONNECTORS = new Item[COLORS.length];
	/** 已创建出来的移除器实例，下标与 {@link #COLORS} 对齐。 */
	private static final Item[] REMOVERS = new Item[COLORS.length];

	private CopiedSignalItems() {
	}

	/** 复制品连接器，按 {@link #COLORS} 顺序（已创建的那些）。 */
	public static List<Item> connectors() {
		return collect(CONNECTORS, "signal_connector_");
	}

	/** 复制品移除器，按 {@link #COLORS} 顺序（已创建的那些）。 */
	public static List<Item> removers() {
		return collect(REMOVERS, "signal_remover_");
	}

	/** 连接器 + 移除器。 */
	public static List<Item> all() {
		List<Item> items = new ArrayList<>(COLORS.length * 2);
		items.addAll(connectors());
		items.addAll(removers());
		return items;
	}

	/** 本模组的连接器/移除器（按注册名判断，不要求 MTR 在场）。 */
	public static boolean isModifier(ItemStack stack) {
		if (stack.isEmpty()) {
			return false;
		}
		String id = Registry.ITEM.getKey(stack.getItem()).toString();
		return id.startsWith(CONNECTOR_PREFIX) || id.startsWith(REMOVER_PREFIX);
	}

	/**
	 * 登记 32 个复制品物品的注册清单（实例在物品注册事件里才创建）。
	 *
	 * <p>装了 MTR 就按它的版本挑类名用；没有可用的 MTR 物品类则用本模组自己的工具物品顶上 ——
	 * 相位 6 的“红绿灯 ↔ 手动按钮”连线、移除器删线都只认注册名，不依赖 MTR，所以照样能用。</p>
	 */
	public static void register() {
		final int flavour = detectFlavour();
		if (flavour == 0) {
			MzycTransit.LOGGER.info("没有可用的 MTR 信号连接器物品类：按本模组自己的工具登记"
					+ "（可连手动红绿灯/按钮，不给 MTR 区间染色）");
			registerOwnTools();
			return;
		}
		for (int i = 0; i < COLORS.length; i++) {
			final int slot = i;
			MzycTransit.registerItemSupplier("signal_connector_" + COLORS[slot],
					() -> modifier(true, flavour, CONNECTORS, slot));
			MzycTransit.registerItemSupplier("signal_remover_" + COLORS[slot],
					() -> modifier(false, flavour, REMOVERS, slot));
		}
		MzycTransit.LOGGER.info("已登记 MTR 信号连接器/移除器复制品 " + COLORS.length + " + " + COLORS.length
				+ " 个（MTR " + flavour + ".x 物品类，实例在注册事件里创建）");
	}

	/**
	 * 往创造栏里铺这一套物品：16 色连接器在前、16 色移除器在后。
	 *
	 * <p>直接用创建时抓住的实例引用，不查注册表，所以只要物品建出来了就一定会显示。</p>
	 */
	public static void addToTab(NonNullList<ItemStack> items) {
		for (Item item : connectors()) {
			items.add(new ItemStack(item));
		}
		for (Item item : removers()) {
			items.add(new ItemStack(item));
		}
	}

	/** 按颜色顺序收集某一类（连接器 / 移除器）：优先用抓到的实例，没有才回查注册表。 */
	private static List<Item> collect(Item[] slots, String prefix) {
		List<Item> items = new ArrayList<>(COLORS.length);
		for (int i = 0; i < COLORS.length; i++) {
			Item item = slots[i] != null ? slots[i] : lookup(prefix + COLORS[i]);
			if (item != null) {
				items.add(item);
			}
		}
		return items;
	}

	/** 按注册名取本模组的物品；没注册过返回 {@code null}。 */
	private static Item lookup(String path) {
		Item item = Registry.ITEM.get(new ResourceLocation(MzycTransit.MOD_ID, path));
		return item == null || item == Items.AIR ? null : item;
	}

	/** 探测 MTR 用的物品类：4.x 优先，其次 3.x；都没有返回 0。 */
	private static int detectFlavour() {
		if (findClass("org.mtr.mod.item.ItemSignalModifier") != null
				&& findClass("org.mtr.mapping.holder.ItemSettings") != null) {
			return FLAVOUR_MTR4;
		}
		if (findClass("mtr.item.ItemSignalModifier") != null) {
			return FLAVOUR_MTR3;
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
	 * 没有可用的 MTR 物品类时的本体：一件普通物品，右键行为全部由本模组自己的监听器完成
	 * （按注册名认物品 → {@code StopBindingClient} 报点击、{@code Phase6Server} 连灯与按钮、
	 * {@code StopBindingServer} 管删线），所以它不继承 MTR、也不需要 MTR 在场。
	 */
	private static Item ownTool() {
		return new Item(new Item.Properties().stacksTo(1));
	}

	/** 没有可用的 MTR 物品类：登记 32 个本模组自己的工具物品，仍然按颜色抓住实例给创造栏用。 */
	private static void registerOwnTools() {
		for (int i = 0; i < COLORS.length; i++) {
			final int slot = i;
			MzycTransit.registerItemSupplier("signal_connector_" + COLORS[slot], () -> hold(CONNECTORS, slot));
			MzycTransit.registerItemSupplier("signal_remover_" + COLORS[slot], () -> hold(REMOVERS, slot));
		}
	}

	/** 造一件本模组工具物品并记进对应的颜色格。 */
	private static Item hold(Item[] slots, int slot) {
		Item item = ownTool();
		slots[slot] = item;
		return item;
	}

	/**
	 * 造一个 MTR 复制品并记进对应的颜色格。
	 *
	 * <p>单个颜色失败（MTR 版本对不上、创造栏拿不到等）只让这一格退化成同 id 的本模组工具，
	 * 不再连带整组物品一起消失，也不让物品注册事件整个崩掉。</p>
	 */
	private static Item modifier(boolean connector, int flavour, Item[] slots, int slot) {
		Item item = null;
		try {
			item = createMtrItem(flavour, connector, slot);
		} catch (Throwable thrown) {
			MzycTransit.LOGGER.error("创建 " + (connector ? "连接器" : "移除器") + " 复制品失败（"
					+ COLORS[slot] + "），该颜色改用本模组工具", thrown);
		}
		if (item == null) {
			item = ownTool();
		}
		slots[slot] = item;
		return item;
	}

	/** 按探测到的 MTR 版本用反射造物品；两边都不硬链接，装哪个版本都不会 NoClassDefFoundError。 */
	private static Item createMtrItem(int flavour, boolean connector, int slot) throws Exception {
		if (flavour == FLAVOUR_MTR4) {
			Class<?> itemClass = Class.forName("org.mtr.mod.item.ItemSignalModifier");
			Class<?> settingsClass = Class.forName("org.mtr.mapping.holder.ItemSettings");
			Object settings = settingsClass.getConstructor().newInstance();
			try {
				settingsClass.getMethod("maxCount", int.class).invoke(settings, 1);
			} catch (Throwable ignored) {
				// 老一点的 ItemSettings 没有 maxCount：保持默认
			}
			return (Item) itemClass.getConstructor(boolean.class, int.class, settingsClass)
					.newInstance(connector, mtrColor(itemClass, slot), settings);
		}
		Class<?> itemClass = Class.forName("mtr.item.ItemSignalModifier");
		return (Item) itemClass.getConstructor(boolean.class, DyeColor.class).newInstance(connector, DYE_COLORS[slot]);
	}

	/** MTR 4.x 要的是 int RGB：先读它自己的 {@code COLORS}，读不到就按染料自己的焰火色退一个。 */
	private static int mtrColor(Class<?> itemClass, int slot) {
		try {
			Object value = itemClass.getField("COLORS").get(null);
			if (value instanceof int[] colors && slot < colors.length) {
				return colors[slot];
			}
		} catch (Throwable ignored) {
			// 没有 COLORS 字段：走下面的兜底
		}
		return DYE_COLORS[slot].getFireworkColor();
	}
}
