package com.mzycab.mzyctransit;

import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;

/**
 * Forge 模组入口。
 *
 * <p><b>为什么单开这一个类：</b>Forge 在构造阶段（{@code CONSTRUCT}）就会实例化 {@code @Mod} 类，
 * 而那时内置注册表还是冻结的。{@link MzycTransit} 的静态字段会在类加载时 {@code new} 出一批
 * 方块 / 物品，{@code Block} / {@code Item} 的构造器必须往 {@code BuiltInRegistries} 写
 * intrusive holder，冻结状态下会抛 {@code IllegalStateException: Registry is already frozen}
 * （就是 1.25.11201 启动崩溃的根因）。因此把 {@code @Mod} 放在这里，构造阶段只挂监听器，
 * 由第一次 {@code RegisterEvent} 去触发 {@link MzycTransit} 的静态初始化。</p>
 *
 * <p>构造阶段只能做“不碰 {@link MzycTransit} 静态成员”的事：这里用方法引用
 * {@link MzycTransit#onRegister} 挂监听——解析方法引用不会初始化类，
 * 真正调用时才初始化，那时注册表已经解冻。</p>
 */
@Mod(MzycTransitMod.MOD_ID)
public final class MzycTransitMod {
	/** 与 {@link MzycTransit#MOD_ID} 同值；此处写死，避免构造阶段读到 {@link MzycTransit} 的静态字段。 */
	public static final String MOD_ID = "mzyctransit";

	public MzycTransitMod() {
		IEventBus modBus = FMLJavaModLoadingContext.get().getModEventBus();
		modBus.addListener(MzycTransit::onRegister);
		// 南昌地铁（原 Crab Mzyc Transit）：并入本体的可选内容，按已安装 MTR 的主版本
		// （3.x / 4.x）二选一，只有被选中的那套类会被加载、注册；没装 MTR 时整块缺席。
		com.mzycab.mzyctransit.mtr.NanchangBridge.init(modBus);
	}
}
