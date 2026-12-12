package com.mzycab.mzyctransit.mtr;

import com.mzycab.mzyctransit.MzycTransit;
import net.minecraft.core.Registry;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/**
 * 避让区间创建器 / 移除器（橙色）。
 *
 * <p>外观照 MTR 的橙色信号创建器 / 移除器画；物品本体和白色那套一样，装了 MTR 就反射造一个
 * {@code ItemSignalModifier} 的复制品（颜色 = 橙），于是这两件工具顺手也能“点两个轨道节点 →
 * 建 / 拆一段 MTR 的橙色信号区间”；没装 MTR 时退化成同 id 的本模组普通工具，
 * 避让区间的连线逻辑只按注册名判断，照常可用。</p>
 *
 * <p><b>1.18.2 差异：</b>物品必须走 {@code DeferredRegister}，所以这里只登记“名字 + 工厂”，
 * 实例在注册事件里才建；{@link #connector()} / {@link #remover()} 供创造栏与点击判定回查。</p>
 */
public final class AvoidZoneItems {
	public static final String CONNECTOR_ID = "avoid_connector";
	public static final String REMOVER_ID = "avoid_remover";

	private AvoidZoneItems() {
	}

	public static void register() {
		MzycTransit.registerItemSupplier(CONNECTOR_ID,
				() -> CopiedSignalItems.createModifier(true, CopiedSignalItems.ORANGE_COLOUR));
		MzycTransit.registerItemSupplier(REMOVER_ID,
				() -> CopiedSignalItems.createModifier(false, CopiedSignalItems.ORANGE_COLOUR));
	}

	public static Item connector() {
		return lookup(CONNECTOR_ID);
	}

	public static Item remover() {
		return lookup(REMOVER_ID);
	}

	/** 这一叠是不是避让区间创建器 / 移除器（按注册名判断，创造栏里还没拿到实例时也成立）。 */
	public static boolean isTool(ItemStack stack) {
		if (stack.isEmpty()) {
			return false;
		}
		ResourceLocation key = Registry.ITEM.getKey(stack.getItem());
		if (key == null || !MzycTransit.MOD_ID.equals(key.getNamespace())) {
			return false;
		}
		String path = key.getPath();
		return CONNECTOR_ID.equals(path) || REMOVER_ID.equals(path);
	}

	private static Item lookup(String path) {
		ResourceLocation id = new ResourceLocation(MzycTransit.MOD_ID, path);
		return Registry.ITEM.containsKey(id) ? Registry.ITEM.get(id) : null;
	}
}
