package com.mzycab.mzyctransit;

import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;

/**
 * Forge 模组入口。
 *
 * <p><b>构造阶段只做一件事：挂注册清单</b>。1.18.2 的 {@code Block} / {@code Item} 构造器会调
 * {@code Registry.BLOCK#createIntrusiveHolder}，而内置注册表要到 Forge 的 {@code UNFREEZE_DATA}
 * 状态才解冻；在构造函数里 new 方块 / 物品会直接抛
 * {@code IllegalStateException: Registry is already frozen}。</p>
 *
 * <p>所以把“建实例”推迟到第一个 {@code RegistryEvent.Register<Block>}：由
 * {@link MzycRegistries#install(IEventBus)} 挂一个排在 {@code DeferredRegister} 派发器之前的
 * 监听器，在那里才触发 {@link MzycTransit} 的静态初始化并追加注册清单。</p>
 */
@Mod(MzycTransitMod.MOD_ID)
public final class MzycTransitMod {
	/** 与 {@link MzycTransit#MOD_ID} 同值；此处写死，避免构造阶段读到 {@link MzycTransit} 的静态字段。 */
	public static final String MOD_ID = "mzyctransit";

	public MzycTransitMod() {
		IEventBus modBus = FMLJavaModLoadingContext.get().getModEventBus();
		MzycRegistries.install(modBus);
	}
}
