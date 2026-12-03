package com.mzycab.mzyctransit.client;

import com.mzycab.mzyctransit.MzycTransit;
import com.mzycab.mzyctransit.block.TrafficLightC3Block;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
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
		// 全能红绿灯的界面打开器：方块类在主源码集里，不能直接引用客户端类，
		// 这里把实现注入进去，专用服务端上该字段为空、右键不做任何反馈。
		MzycTransit.UNIVERSAL_SCREEN_OPENER = MzycTransitClient::openUniversalScreen;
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

		// 全部动态竖向红绿灯（圆形版与箭头版）的灯腔都是透明开孔，外壳贴图带透明像素，
		// 需要 cutout 渲染层；其余贴图都不透明，走 cutout 与走 solid 视觉完全一致。
		for (Block light : MzycTransit.PLAN_LIGHTS) {
			BlockRenderLayerMap.INSTANCE.putBlock(light, RenderType.cutout());
		}
		for (Block light : MzycTransit.STRAIGHT_ARROW_LIGHTS) {
			BlockRenderLayerMap.INSTANCE.putBlock(light, RenderType.cutout());
		}
		// 显示部件索引方块：薄片模型也是 cutout（灯镜与箭头贴图含透明像素）。
		BlockRenderLayerMap.INSTANCE.putBlock(MzycTransit.TRAFFIC_LIGHT_DISPLAY, RenderType.cutout());

		// 替换请求通道在客户端登记一下，确保发送前通道已被双方识别；
		// 界面操作成功与失败均不再向聊天栏输出任何内容。
		ClientPlayNetworking.registerGlobalReceiver(MzycTransit.REPLACE_LIGHT_CHANNEL,
				(client, handler, buf, sender) -> {
				});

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
			Screen screen = new UniversalLightScreen(pos, facing);
			minecraft.setScreen(screen);
			return minecraft.screen == screen;
		} catch (RuntimeException exception) {
			MzycTransit.LOGGER.warn("打开全能红绿灯界面失败", exception);
			return false;
		}
	}
}
