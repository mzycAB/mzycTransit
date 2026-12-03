package com.mzycab.mzyctransit.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mzycab.mzyctransit.MzycTransit;
import com.mzycab.mzyctransit.block.Display;
import com.mzycab.mzyctransit.block.OverlayKind;
import com.mzycab.mzyctransit.block.TrafficLightC3Block;
import com.mzycab.mzyctransit.block.TrafficLightOverlayBlock;
import com.mzycab.mzyctransit.block.entity.TrafficLightDisplayBlockEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

/**
 * 红绿灯显示部件渲染器：按 (种类, 朝向, 当前相位) 从“显示部件索引方块”取一张
 * 已经烘焙好的薄片模型，画在灯腔里。
 *
 * <p>几何直接用原版烘焙管线出来的同一份数据（灯镜 / 箭头 / 数码管 都还是原来的
 * 位置、UV 与旋转），所以画面与“每个显示状态一套方块模型”的旧做法逐像素一致；
 * 区别只是它不再挂在方块状态上，因此每秒跳数字不会让所在区块段重建网格。</p>
 *
 * <p>相位由世界时钟现算，服务端不需要每秒同步 display 属性（该属性只区分亮/灭）。</p>
 */
public class TrafficLightDisplayRenderer implements BlockEntityRenderer<TrafficLightDisplayBlockEntity> {
	public TrafficLightDisplayRenderer(BlockEntityRendererProvider.Context context) {
	}

	/**
	 * 薄片过去是区块网格的一部分，几百格外也看得见灯色；改用方块实体渲染后受视距裁剪，
	 * 默认 64 格会让远处的灯只剩外壳，所以放宽到 256 格（仍受区块加载与雾效限制）。
	 */
	@Override
	public int getViewDistance() {
		return 256;
	}

	@Override
	public void render(TrafficLightDisplayBlockEntity entity, float partialTick, PoseStack poseStack,
			MultiBufferSource bufferSource, int packedLight, int packedOverlay) {
		BlockState state = entity.getBlockState();
		if (!(state.getBlock() instanceof TrafficLightC3Block lightBlock)) {
			return;
		}
		if (state.getValue(TrafficLightC3Block.DISPLAY) == Display.OFF) {
			return;
		}
		Level level = entity.getLevel();
		if (level == null) {
			return;
		}
		OverlayKind kind = lightBlock.overlayKind();
		if (kind == OverlayKind.NONE) {
			return;
		}
		BlockState overlayState = MzycTransit.TRAFFIC_LIGHT_DISPLAY.defaultBlockState()
				.setValue(TrafficLightOverlayBlock.KIND, kind)
				.setValue(TrafficLightOverlayBlock.DISPLAY, lightBlock.phaseOf(level.getGameTime()))
				.setValue(TrafficLightOverlayBlock.FACING, state.getValue(TrafficLightOverlayBlock.FACING));
		// 灯镜 / 箭头 / 数码管 是自发光部件，统一给全亮：方块实体渲染拿到的是“方块所在格”的
		// 光照（灯座本身是实心方块，亮度为 0），若沿用会把灯面画成普通方块的样子；
		// 过去这些面在区块网格里取的是面外侧空气格的光照（被自身发光照到 15），故看起来是亮的。
		Minecraft.getInstance().getBlockRenderer()
				.renderSingleBlock(overlayState, poseStack, bufferSource, LightTexture.FULL_BRIGHT, packedOverlay);
	}
}
