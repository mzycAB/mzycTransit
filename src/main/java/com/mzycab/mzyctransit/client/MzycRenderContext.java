package com.mzycab.mzyctransit.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraftforge.client.event.RenderLevelStageEvent;

/**
 * 把 Forge 的 {@link RenderLevelStageEvent} 包成 Fabric {@code WorldRenderContext} 的那几个取值方式，
 * 让两边的绘制代码逐行一致。
 *
 * <p>Fabric 版在 {@code AFTER_TRANSLUCENT} 里拿到的是“世界位姿”（相机旋转、无平移），
 * 顶点按“世界坐标 − 相机位置”写；真正提交时模型视图矩阵已经是单位阵。
 * Forge 的 {@link RenderLevelStageEvent} 提供同一个世界位姿（{@link #matrixStack()}），
 * 但提交时机由我们自己决定，所以 {@link #flush()} 里先把模型视图矩阵压成单位阵再 endBatch，
 * 保证旋转只由顶点自带的位姿承担，不会出现“线粘在屏幕上”或“旋转两次”。</p>
 */
public final class MzycRenderContext {
	private final RenderLevelStageEvent event;
	private final MultiBufferSource.BufferSource consumers;

	public MzycRenderContext(RenderLevelStageEvent event) {
		this.event = event;
		this.consumers = Minecraft.getInstance().renderBuffers().bufferSource();
	}

	/** 世界位姿：只有相机旋转，没有平移。 */
	public PoseStack matrixStack() {
		return event.getPoseStack();
	}

	public Camera camera() {
		return event.getCamera();
	}

	public float tickDelta() {
		return event.getPartialTick();
	}

	public MultiBufferSource consumers() {
		return consumers;
	}

	/** 提交本帧画好的线。 */
	public void flush() {
		PoseStack modelView = RenderSystem.getModelViewStack();
		modelView.pushPose();
		modelView.setIdentity();
		RenderSystem.applyModelViewMatrix();
		consumers.endBatch(RenderType.lines());
		modelView.popPose();
		RenderSystem.applyModelViewMatrix();
	}
}
