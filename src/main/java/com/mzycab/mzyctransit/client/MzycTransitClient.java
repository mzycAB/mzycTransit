package com.mzycab.mzyctransit.client;

import com.mzycab.mzyctransit.MzycTransit;
import com.mzycab.mzyctransit.block.TrafficLightC3Block;
import com.mzycab.mzyctransit.mtr.CopiedSignalItems;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.particle.TerrainParticle;
import net.minecraft.client.particle.ParticleProvider;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.item.ItemProperties;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.client.event.ParticleFactoryRegisterEvent;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;

/**
 * 客户端初始化：渲染层 / 粒子 / 方块实体渲染器 / 界面打开器 / 通道接收端。
 *
 * <p>Forge 的客户端专属事件分两种：需要注册到模组事件总线的（渲染器、粒子工厂）在构造阶段挂上，
 * 需要世界已经准备好的（渲染层、物品属性）放到 {@link FMLClientSetupEvent}。</p>
 */
public class MzycTransitClient {
	private MzycTransitClient() {
	}

	public static void init(IEventBus modBus) {
		// 全能红绿灯的界面打开器：方块类在主源码集里，不能直接引用客户端类，
		// 这里把实现注入进去，专用服务端上该字段为空、右键不做任何反馈。
		MzycTransit.UNIVERSAL_SCREEN_OPENER = MzycTransitClient::openUniversalScreen;
		// 自定义相位板：右键打开路口/相位编辑界面；同步通道在这里登记。
		MzycTransit.CUSTOM_PHASE_SCREEN_OPENER = MzycTransitClient::openCustomPhaseScreen;
		// 红绿灯刷子：右键相位 6 的灯打开人行绿灯时长界面
		MzycTransit.PHASE6_SCREEN_OPENER = MzycTransitClient::openPhase6Screen;
		// 屏蔽红绿灯界面：石斧右键运作中的红绿灯打开
		MzycTransit.BAN_LIGHT_SCREEN_OPENER = MzycTransitClient::openBanScreen;
		CustomPhaseClientData.init();
		com.mzycab.mzyctransit.client.phase6.Phase6ClientData.init();
		// 红绿灯阻塞区间：旁听本模组复制的信号连接器/移除器的右键，以及服务端推下来的绑定同步与绘制。
		// （MTR 原版的连接器/移除器不再被旁听，点红绿灯没有任何反应。）
		StopBindingClient.init();
		AvoidClient.init();

		modBus.addListener(MzycTransitClient::onRegisterParticleProviders);
		modBus.addListener(MzycTransitClient::onRegisterRenderers);
		modBus.addListener(MzycTransitClient::onClientSetup);

		// 替换请求通道在客户端登记一下，确保发送前通道已被双方识别；
		// 界面操作成功与失败均不再向聊天栏输出任何内容。
		com.mzycab.mzyctransit.net.MzycNetwork.registerClient(MzycTransit.REPLACE_LIGHT_CHANNEL, buf -> {
		});
		// 屏蔽掩码也是客户端 → 服务端，登记一下让通道在发送前就被双方识别
		com.mzycab.mzyctransit.net.MzycNetwork.registerClient(MzycTransit.BAN_LIGHT_CHANNEL, buf -> {
		});
	}

	/** 灯头破坏碎屑：客户端工厂直接 new TerrainParticle，绕开原版 TerrainParticle$Provider 对 noTerrainParticles 的拒收检查。 */
	private static void onRegisterParticleProviders(ParticleFactoryRegisterEvent event) {
		Minecraft.getInstance().particleEngine.register(MzycTransit.BLOCK_BREAK, (ParticleProvider<BlockParticleOption>) (options, level, x, y, z, vx, vy, vz) -> new TerrainParticle(level, x, y, z, vx, vy, vz, options.getState()));
	}

	/** 灯镜 / 箭头 / 数码管 改为按相位实时绘制的薄片，挂在显示承载实体上；右转控制牌的文字层同理。 */
	private static void onRegisterRenderers(EntityRenderersEvent.RegisterRenderers event) {
		event.registerBlockEntityRenderer(MzycTransit.TRAFFIC_LIGHT_DISPLAY_BE, TrafficLightDisplayRenderer::new);
		event.registerBlockEntityRenderer(MzycTransit.RIGHT_TURN_CONTROL_SIGN_BE, RightTurnControlSignRenderer::new);
	}

	private static void onClientSetup(FMLClientSetupEvent event) {
		event.enqueueWork(() -> {
			// 全部动态红绿灯（圆形版与箭头版）的灯腔都是透明开孔，外壳贴图带透明像素，
			// 需要 cutout 渲染层；其余贴图都不透明，走 cutout 与走 solid 视觉完全一致。
			for (Block light : MzycTransit.PLAN_LIGHTS) {
				cutout(light);
			}
			for (Block light : MzycTransit.STRAIGHT_ARROW_LIGHTS) {
				cutout(light);
			}
			// 黄色红绿灯的相位灯与竖向红绿灯同构，灯腔同样是透明开孔。
			for (Block light : MzycTransit.YELLOW_PLAN_LIGHTS) {
				cutout(light);
			}
			for (Block light : MzycTransit.YELLOW_ARROW_LIGHTS) {
				cutout(light);
			}
			// 横向红绿灯同样有透明灯腔。
			for (Block light : MzycTransit.H10_PLAN_LIGHTS) {
				cutout(light);
			}
			for (Block light : MzycTransit.H10_ARROW_LIGHTS) {
				cutout(light);
			}
			// 电车直行灯：三个家族各 10 道，外壳与其它相位灯相同。
			for (Block light : MzycTransit.TRAM_LIGHTS) {
				cutout(light);
			}
			for (Block light : MzycTransit.C5_TRAM_LIGHTS) {
				cutout(light);
			}
			for (Block light : MzycTransit.H10_TRAM_LIGHTS) {
				cutout(light);
			}
			// 相位 6（按钮触发）的三个家族：外壳与相位 1..5 同一套模型，同样需要 cutout
			for (Block light : MzycTransit.PHASE6_LIGHTS) {
				cutout(light);
			}
			for (Block light : MzycTransit.C5_PHASE6_LIGHTS) {
				cutout(light);
			}
			for (Block light : MzycTransit.H10_PHASE6_LIGHTS) {
				cutout(light);
			}
			// 显示部件索引方块：薄片模型也是 cutout（灯镜与箭头贴图含透明像素）。
			cutout(MzycTransit.TRAFFIC_LIGHT_DISPLAY);

			// 复制品的“已选中”模型：MTR 基类点第一个节点时会把该点写进物品自己的 pos 标签，
			// 模型据此切到 _selected 版本，这里补上同一个谓词（没装 MTR 时物品列表为空，直接跳过）。
			for (net.minecraft.world.item.Item item : CopiedSignalItems.all()) {
				ItemProperties.register(item, new ResourceLocation("mtr", "selected"),
						(stack, level, entity, seed) -> {
							var tag = stack.getTag();
							return tag != null && tag.contains("pos") && tag.getLong("pos") != 0L ? 1.0F : 0.0F;
						});
			}
		});
	}

	private static void cutout(Block block) {
		net.minecraft.client.renderer.ItemBlockRenderTypes.setRenderLayer(block, RenderType.cutout());
	}

	/**
	 * 打开全能红绿灯的配置界面。
	 *
	 * @param pos 被点击的全能红绿灯位置，点选选项后据此发请求
	 * @return 界面是否成功打开
	 */
	public static boolean openUniversalScreen(BlockPos pos) {
		try {
			Minecraft minecraft = Minecraft.getInstance();
			if (minecraft == null || minecraft.player == null || minecraft.level == null) {
				return false;
			}
			BlockState state = minecraft.level.getBlockState(pos);
			Direction facing = state.hasProperty(TrafficLightC3Block.FACING)
					? state.getValue(TrafficLightC3Block.FACING)
					: Direction.NORTH;
			// 悬停提示按原方块的外型家族取对应方块名：竖向灯提示竖向灯，黄色/横向灯各提示自己的
			Block origin = state.getBlock();
			Screen screen = new UniversalLightScreen(pos, facing, origin);
			minecraft.setScreen(screen);
			return minecraft.screen == screen;
		} catch (RuntimeException exception) {
			MzycTransit.LOGGER.warn("打开全能红绿灯界面失败", exception);
			return false;
		}
	}

	/**
	 * 打开红绿灯刷子界面（相位 6 的人行绿灯时长）。
	 *
	 * @param pos 被右键的相位 6 灯位置
	 * @return 界面是否成功打开
	 */
	public static boolean openPhase6Screen(BlockPos pos) {
		try {
			Minecraft minecraft = Minecraft.getInstance();
			if (minecraft == null || minecraft.player == null || minecraft.level == null) {
				return false;
			}
			Screen screen = new com.mzycab.mzyctransit.client.phase6.Phase6TimeScreen(pos);
			minecraft.setScreen(screen);
			return minecraft.screen == screen;
		} catch (RuntimeException exception) {
			MzycTransit.LOGGER.warn("打开红绿灯刷子界面失败", exception);
			return false;
		}
	}

	/**
	 * 打开屏蔽红绿灯界面（石斧右键运作中的红绿灯 / 右转控制牌）。
	 *
	 * @param pos 被右键的红绿灯或牌位置
	 * @return 界面是否成功打开
	 */
	public static boolean openBanScreen(BlockPos pos) {
		try {
			Minecraft minecraft = Minecraft.getInstance();
			if (minecraft == null || minecraft.player == null || minecraft.level == null) {
				return false;
			}
			Screen screen = new BanLightScreen(pos);
			minecraft.setScreen(screen);
			return minecraft.screen == screen;
		} catch (RuntimeException exception) {
			MzycTransit.LOGGER.warn("打开屏蔽红绿灯界面失败", exception);
			return false;
		}
	}

	/**
	 * 打开自定义相位板界面。
	 *
	 * @param pos 被右键的相位板位置，地图以它为中心
	 * @return 界面是否成功打开
	 */
	public static boolean openCustomPhaseScreen(BlockPos pos) {
		try {
			Minecraft minecraft = Minecraft.getInstance();
			if (minecraft == null || minecraft.player == null || minecraft.level == null) {
				return false;
			}
			Screen screen = new CustomPhaseDashboardScreen(pos);
			minecraft.setScreen(screen);
			return minecraft.screen == screen;
		} catch (RuntimeException | LinkageError exception) {
			MzycTransit.LOGGER.warn("打开自定义相位界面失败", exception);
			return false;
		}
	}
}
