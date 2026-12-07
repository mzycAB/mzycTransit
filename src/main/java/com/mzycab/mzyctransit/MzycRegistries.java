package com.mzycab.mzyctransit;

import net.minecraft.core.particles.ParticleType;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraftforge.event.RegistryEvent;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;

/**
 * 注册清单的宿主。
 *
 * <p><b>为什么单独一个类：</b>1.18.2 的 {@code Block} / {@code Item} 构造器会调用
 * {@code Registry.BLOCK#createIntrusiveHolder}，而 Forge 的加载状态是
 * {@code CONSTRUCT → OBJECT_HOLDERS → INJECT_CAPABILITIES → UNFREEZE_DATA → LOAD_REGISTRIES}：
 * 模组构造阶段内置注册表还是冻结的，这时 new 方块必然抛
 * {@code IllegalStateException: Registry is already frozen}；直到 {@code UNFREEZE_DATA}
 * 之后（也就是 {@link RegistryEvent.Register} 期间）才能写。</p>
 *
 * <p><b>做法：</b>四个 {@code DeferredRegister} 放在这里，构造阶段就能挂上事件总线；
 * 同时先挂一个 {@link RegistryEvent.Register}{@code <Block>} 监听器，在第一个注册事件里
 * 才去触发 {@link MzycTransit} 的类加载（方块 / 物品 / 方块实体类型 / 粒子一次建好），
 * 随后 {@code DeferredRegister} 的派发器按清单登记。监听器加在派发器之前，所以同一事件里
 * 一定先建实例、后登记。</p>
 */
public final class MzycRegistries {
	public static final DeferredRegister<Block> BLOCKS =
			DeferredRegister.create(ForgeRegistries.BLOCKS, "mzyctransit");
	public static final DeferredRegister<Item> ITEMS =
			DeferredRegister.create(ForgeRegistries.ITEMS, "mzyctransit");
	public static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITIES =
			DeferredRegister.create(ForgeRegistries.BLOCK_ENTITIES, "mzyctransit");
	public static final DeferredRegister<ParticleType<?>> PARTICLES =
			DeferredRegister.create(ForgeRegistries.PARTICLE_TYPES, "mzyctransit");

	/** 静态实例只建一次；注册事件每种注册表会各来一次，这里只认第一次。 */
	private static boolean built;

	private MzycRegistries() {
	}

	/** 只在模组构造阶段调用一次。 */
	public static void install(IEventBus modBus) {
		// RegistryEvent 继承自 GenericEvent（1.18.2 的写法），普通 addListener 会直接抛
		// “Cannot register a generic event listener with addListener”，必须用 addGenericListener。
		// 这里按 Block 过滤，所以本监听器一定在方块注册事件里、且排在下面 DeferredRegister 的
		// 派发器之前——建实例先发生，登记随后在同一事件里完成。
		modBus.addGenericListener(Block.class, MzycRegistries::onRegisterBlocks);
		BLOCKS.register(modBus);
		ITEMS.register(modBus);
		BLOCK_ENTITIES.register(modBus);
		PARTICLES.register(modBus);
	}

	/**
	 * 方块注册事件（Forge 在 {@code UNFREEZE_DATA} 之后才开始派发注册事件，此时内置注册表都已解冻）。
	 *
	 * <p>在这里才触发 {@link MzycTransit} 的类加载，把方块 / 物品 / 方块实体类型 / 粒子实例一次建好；
	 * 随后各自的 {@code DeferredRegister} 派发器按清单登记（它们挂在本监听器之后，同一事件里后执行）。</p>
	 */
	private static void onRegisterBlocks(RegistryEvent.Register<Block> event) {
		if (built) {
			return;
		}
		built = true;
		MzycTransit.init(FMLJavaModLoadingContext.get().getModEventBus());
	}
}
