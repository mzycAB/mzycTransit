package com.mzycab.mzyctransit.mtr;

import com.mzycab.mzyctransit.MzycTransit;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.Collections;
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
 * 这里直接以 {@code org.mtr.mod.item.ItemSignalModifier} 为父类实例化（MTR 为 MIT 许可，
 * 见 README 与 THIRD_PARTY_NOTICES.txt），物品 id、模型、贴图、名字都是本模组自己的，
 * 行为与 MTR 原版逐字一致：染料颜色、两次点节点成区间、失败提示、待选形态全都沿用。</p>
 *
 * <p><b>缺失 MTR 时：</b>MTR 只是 {@code suggests} 依赖，没装 MTR 时这一套物品整体不注册
 * （红绿灯绑定本来也依赖 MTR 的区间节点，没有它就没有意义），其它功能不受影响。</p>
 */
public final class CopiedSignalItems {
	/** 与原版染料同序：MTR 的 {@code ItemSignalModifier.COLORS} 就是按这个顺序存的 RGB。 */
	public static final String[] COLORS = {
			"white", "orange", "magenta", "light_blue", "yellow", "lime", "pink", "gray",
			"light_gray", "cyan", "purple", "blue", "brown", "green", "red", "black" };

	/** 复制品连接器的注册名前缀（后接颜色名）。 */
	public static final String CONNECTOR_PREFIX = MzycTransit.MOD_ID + ":signal_connector_";
	/** 复制品移除器的注册名前缀（后接颜色名）。 */
	public static final String REMOVER_PREFIX = MzycTransit.MOD_ID + ":signal_remover_";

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
	 * 注册 32 个复制品物品。没装 MTR 就整组跳过；注册失败也不让整个模组起不来
	 * （只影响这一套物品，红绿灯绑定功能会跟着一起缺席）。
	 */
	public static void register() {
		if (!FabricLoader.getInstance().isModLoaded("mtr")) {
			MzycTransit.LOGGER.info("未安装 MTR：跳过信号连接器/移除器复制品的注册");
			return;
		}
		try {
			MtrFactory.register();
			MzycTransit.LOGGER.info("已注册 MTR 信号连接器/移除器复制品 " + CONNECTORS.size() + " + "
					+ REMOVERS.size() + " 个");
		} catch (Throwable thrown) {
			CONNECTORS.clear();
			REMOVERS.clear();
			MzycTransit.LOGGER.warn("注册信号连接器/移除器复制品失败，这一套物品将不可用", thrown);
		}
	}

	/**
	 * 真正碰 MTR 类型的那一层：单独放一个内部类，只有确认装了 MTR 才会被加载，
	 * 没装 MTR 时不会触发 {@code NoClassDefFoundError}。
	 */
	private static final class MtrFactory {
		private MtrFactory() {
		}

		private static void register() {
			for (int i = 0; i < COLORS.length; i++) {
				String color = COLORS[i];
				int rgb = org.mtr.mod.item.ItemSignalModifier.COLORS[i];
				// 第一个参数就是 MTR 的 isConnector：true = 连接器（两下成区间），false = 移除器。
				Item connector = new org.mtr.mod.item.ItemSignalModifier(true, rgb,
						new org.mtr.mapping.holder.ItemSettings());
				Registry.register(BuiltInRegistries.ITEM, id("signal_connector_" + color), connector);
				CONNECTORS.add(connector);

				Item remover = new org.mtr.mod.item.ItemSignalModifier(false, rgb,
						new org.mtr.mapping.holder.ItemSettings());
				Registry.register(BuiltInRegistries.ITEM, id("signal_remover_" + color), remover);
				REMOVERS.add(remover);
			}
		}

		private static ResourceLocation id(String name) {
			return new ResourceLocation(MzycTransit.MOD_ID, name);
		}
	}
}
