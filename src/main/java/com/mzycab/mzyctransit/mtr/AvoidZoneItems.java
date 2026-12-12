package com.mzycab.mzyctransit.mtr;

import com.mzycab.mzyctransit.MzycTransit;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/**
 * 避让区间创建器 / 移除器。
 *
 * <p>外观照 MTR 的橙色信号创建器 / 移除器画（贴图和本模组白色那套共用一张，靠染料层染色）。</p>
 *
 * <p><b>物品本体：</b>和白色那套一样，有可用的 MTR 物品类时就反射造一个
 * {@code ItemSignalModifier} 的复制品（颜色取橙色），于是这两个工具顺手也能
 * “点两个轨道节点 → 建 / 拆一段 MTR 的橙色信号区间”，手持时还有 MTR 的节点与轨道叠加层；
 * 没装 MTR 时退化成同 id 的本模组普通 {@code Item}，避让区间的连线逻辑照旧由本模组自己的
 * 右键监听（{@link #CONNECTOR_ID} / {@link #REMOVER_ID} 按注册名判断）处理，模组照常启动。</p>
 */
public final class AvoidZoneItems {
	public static final String CONNECTOR_ID = "avoid_connector";
	public static final String REMOVER_ID = "avoid_remover";

	public static final Item CONNECTOR = CopiedSignalItems.createModifier(true, CopiedSignalItems.ORANGE_COLOUR);
	public static final Item REMOVER = CopiedSignalItems.createModifier(false, CopiedSignalItems.ORANGE_COLOUR);

	private AvoidZoneItems() {
	}

	public static void register() {
		Registry.register(BuiltInRegistries.ITEM, MzycTransit.id(CONNECTOR_ID), CONNECTOR);
		Registry.register(BuiltInRegistries.ITEM, MzycTransit.id(REMOVER_ID), REMOVER);
	}

	/** 这一叠是不是避让区间创建器 / 移除器（按物品对象判断，不碰 MTR 的任何类型）。 */
	public static boolean isTool(ItemStack stack) {
		return !stack.isEmpty() && (stack.is(CONNECTOR) || stack.is(REMOVER));
	}
}
