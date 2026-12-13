package com.mzycab.mzyctransit.client;

import com.mzycab.mzyctransit.MzycTransit;
import com.mzycab.mzyctransit.block.TrafficLightC3Block;
import com.mzycab.mzyctransit.mtr.CopiedSignalItems;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.particle.v1.ParticleFactoryRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.BlockEntityRendererRegistry;
import net.fabricmc.fabric.api.blockrenderlayer.v1.BlockRenderLayerMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.client.particle.TerrainParticle;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

public class MzycTransitClient implements ClientModInitializer {
	@Override
	public void onInitializeClient() {
		// 南昌地铁客户端：界面、渲染事件、PSD 线路配色等，MTR 缺席时不加载
		if (com.nanchangmetro.NanchangMetro.available()) {
			com.nanchangmetro.client.NanchangMetroClient.init();
		}
		// 全能红绿灯的界面打开器：方块类在主源码集里，不能直接引用客户端类，
		// 这里把实现注入进去，专用服务端上该字段为空、右键不做任何反馈。
		MzycTransit.UNIVERSAL_SCREEN_OPENER = MzycTransitClient::openUniversalScreen;
		// 自定义相位板：右键打开路口/相位编辑界面；同步通道在这里登记。
		MzycTransit.CUSTOM_PHASE_SCREEN_OPENER = MzycTransitClient::openCustomPhaseScreen;
		// 红绿灯刷子：右键相位 6 的灯打开人行绿灯时长界面
		MzycTransit.PHASE6_SCREEN_OPENER = MzycTransitClient::openPhase6Screen;
		// 石斧右键运作中的红绿灯 / 右转控制牌：打开封灯界面（纯客户端）
		MzycTransit.BAN_LIGHT_SCREEN_OPENER = MzycTransitClient::openBanScreen;
		CustomPhaseClientData.init();
		AvoidClient.init();
		com.mzycab.mzyctransit.client.phase6.Phase6ClientData.init();
		// 灯头破坏碎屑：客户端工厂直接 new TerrainParticle，绕开原版
		// TerrainParticle$Provider 里对 noTerrainParticles 标记的拒收检查。
		// 粒子贴图仍取自方块状态的 particle 贴图，颜色就是红/黄/绿/灰。
		ParticleFactoryRegistry.getInstance().register(MzycTransit.BLOCK_BREAK,
				(BlockParticleOption options, ClientLevel level, double x, double y, double z,
						double vx, double vy, double vz) ->
						new TerrainParticle(level, x, y, z, vx, vy, vz, options.getState()));

		// 灯镜 / 箭头 / 数码管 改为按相位实时绘制的薄片：
		// 相位在客户端用世界时钟现算，方块状态只区分亮/灭，因此每秒跳数字不会重建区块网格。
		BlockEntityRendererRegistry.register(MzycTransit.TRAFFIC_LIGHT_DISPLAY_BE, TrafficLightDisplayRenderer::new);
		// 右转控制牌的文字自发光层：同一套 beaconBeam 管线，按朝向取文字薄片画在牌面上
		BlockEntityRendererRegistry.register(MzycTransit.RIGHT_TURN_CONTROL_SIGN_BE,
				RightTurnControlSignRenderer::new);

		// 全部动态竖向红绿灯（圆形版与箭头版）的灯腔都是透明开孔，外壳贴图带透明像素，
		// 需要 cutout 渲染层；其余贴图都不透明，走 cutout 与走 solid 视觉完全一致。
		for (Block light : MzycTransit.PLAN_LIGHTS) {
			BlockRenderLayerMap.INSTANCE.putBlock(light, RenderType.cutout());
		}
		for (Block light : MzycTransit.STRAIGHT_ARROW_LIGHTS) {
			BlockRenderLayerMap.INSTANCE.putBlock(light, RenderType.cutout());
		}
		// 黄色红绿灯的相位灯与竖向红绿灯同构，灯腔同样是透明开孔。
		for (Block light : MzycTransit.YELLOW_PLAN_LIGHTS) {
			BlockRenderLayerMap.INSTANCE.putBlock(light, RenderType.cutout());
		}
		for (Block light : MzycTransit.YELLOW_ARROW_LIGHTS) {
			BlockRenderLayerMap.INSTANCE.putBlock(light, RenderType.cutout());
		}
		// 横向红绿灯同样有透明灯腔。
		for (Block light : MzycTransit.H10_PLAN_LIGHTS) {
			BlockRenderLayerMap.INSTANCE.putBlock(light, RenderType.cutout());
		}
		for (Block light : MzycTransit.H10_ARROW_LIGHTS) {
			BlockRenderLayerMap.INSTANCE.putBlock(light, RenderType.cutout());
		}
		// 电车直行灯：三个家族各 10 道，外壳与其它相位灯相同。
		for (Block light : MzycTransit.TRAM_LIGHTS) {
			BlockRenderLayerMap.INSTANCE.putBlock(light, RenderType.cutout());
		}
		for (Block light : MzycTransit.C5_TRAM_LIGHTS) {
			BlockRenderLayerMap.INSTANCE.putBlock(light, RenderType.cutout());
		}
		for (Block light : MzycTransit.H10_TRAM_LIGHTS) {
			BlockRenderLayerMap.INSTANCE.putBlock(light, RenderType.cutout());
		}
		// 相位 6（按钮触发）的三个家族：外壳与相位 1..5 同一套模型，同样需要 cutout
		for (Block light : MzycTransit.PHASE6_LIGHTS) {
			BlockRenderLayerMap.INSTANCE.putBlock(light, RenderType.cutout());
		}
		for (Block light : MzycTransit.C5_PHASE6_LIGHTS) {
			BlockRenderLayerMap.INSTANCE.putBlock(light, RenderType.cutout());
		}
		for (Block light : MzycTransit.H10_PHASE6_LIGHTS) {
			BlockRenderLayerMap.INSTANCE.putBlock(light, RenderType.cutout());
		}
		// 显示部件索引方块：薄片模型也是 cutout（灯镜与箭头贴图含透明像素）。
		BlockRenderLayerMap.INSTANCE.putBlock(MzycTransit.TRAFFIC_LIGHT_DISPLAY, RenderType.cutout());

		// 替换请求通道是 C2S：类型在公共初始化里已登记，客户端不需要再挂接收器
		// （1.21 起通道是强类型的 CustomPacketPayload，不再需要“登记一下让大家认识”）。

		// 红绿灯阻塞区间：旁听本模组复制的信号连接器/移除器的右键，以及服务端推下来的绑定同步与绘制。
		// （MTR 原版的连接器/移除器不再被旁听，点红绿灯没有任何反应。）
		StopBindingClient.init();

		// 复制品的“已选中”模型：MTR 基类点第一个节点时会把该点写进物品自己的 START_POS 组件，
		// 模型据此切到 _selected 版本，这里补上同一个谓词。
		// 组件类型由 CopiedSignalItems 反射取（客户端 / 服务端共用那一份），
		// 不装 MTR 时它们只是普通工具物品，谓词恒为 0，画图标也不会崩。
		for (net.minecraft.world.item.Item item : CopiedSignalItems.all()) {
			net.minecraft.client.renderer.item.ItemProperties.register(item,
					net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("mtr", "selected"),
					(stack, level, entity, seed) -> CopiedSignalItems.hasStartPos(stack) ? 1.0F : 0.0F);
		}

		// 其余方块模型均通过 JSON 渲染，无需客户端逻辑。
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
	 * 打开封灯界面（石斧右键运作中的红绿灯 / 右转控制牌）。
	 *
	 * @param pos 被右键的方块位置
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
			MzycTransit.LOGGER.warn("打开封灯界面失败", exception);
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
			MzycTransit.LOGGER.warn("打开自定义相位界面失败（需要安装 MTR）", exception);
			return false;
		}
	}
}
