package com.mzycab.mzyctransit.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.QuadInstance;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mzycab.mzyctransit.MzycTransit;
import com.mzycab.mzyctransit.block.SignGlowBlock;
import com.mzycab.mzyctransit.block.entity.RightTurnControlSignBlockEntity;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider.Context;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer.CrumblingOverlay;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/**
 * 右转控制牌（竖牌 / 横牌共用）的自发光文字层。
 *
 * <p>几何取自“文字层索引方块”在资源加载阶段就已烘焙好的薄片模型，光照值固定写 15728880（全亮），
 * 于是无论白天黑夜、灯下还是背光，字都不受环境光影响。</p>
 *
 * <p><b>亮度口径与 1.20.4 / 1.20.1 / 1.18.2 / 1.21.1 完全一致：</b>正常 50%（{@link #BRIGHT}，
 * 正好是红绿灯灯面全亮的一半，牌子不会抢过灯的视觉重心），屏蔽后 12%（{@link #DIM}，
 * 压成一层近黑残影，轮廓还看得见但不发光）。</p>
 *
 * <p>实现上用 {@link SubmitNodeCollector#submitCustomGeometry} 自己出顶点：26.3 的
 * {@code submitBlockModel} 顶点色恒为 255 白（模型 quad 又没写 tintindex，tints 数组灌不进去），
 * 压不了亮度；这里靠 {@link QuadInstance#scaleColor} 把顶点色按 0.5 / 0.12 缩放
 * （{@code scaleRGB} 只动 RGB、alpha 保持 255，cutout 不会因此被裁掉）。</p>
 */
public class RightTurnControlSignRenderer implements BlockEntityRenderer<RightTurnControlSignBlockEntity, RightTurnControlSignRenderer.State> {

	/** 和灯面同一套全亮参数：光照 15728880 = 0xF000F0，叠加 0，无破碎覆盖。 */
	private static final int FULL_BRIGHT = 15728880;
	/** 顶点色起点：纯白不偏色。 */
	private static final int WHITE = 0xFFFFFFFF;
	/** 正常亮度：灯面全亮的一半。 */
	private static final float BRIGHT = 0.5F;
	/** 被石斧封禁后的残影亮度，和其它版本同一个数。 */
	private static final float DIM = 0.12F;

	public RightTurnControlSignRenderer(Context context) {
	}

	public State createRenderState() {
		return new State();
	}

	/** 和灯面一致放宽到 256 格，免得远处只剩空牌面、字先消失。 */
	public int getViewDistance() {
		return 256;
	}

	public void extractRenderState(RightTurnControlSignBlockEntity entity, State state, float partialTick,
			Vec3 cameraPosition, CrumblingOverlay breakProgress) {
		BlockEntityRenderer.super.extractRenderState(entity, state, partialTick, cameraPosition, breakProgress);
		state.parts.clear();
		state.banned = entity.banned();
		BlockState blockState = entity.getBlockState();
		Block block = blockState.getBlock();
		Block glow;
		if (block == MzycTransit.RIGHT_TURN_CONTROL_SIGN) {
			glow = MzycTransit.RIGHT_TURN_CONTROL_GLOW;
		} else if (block == MzycTransit.RIGHT_TURN_CONTROL_WIDE) {
			glow = MzycTransit.RIGHT_TURN_CONTROL_GLOW_WIDE;
		} else {
			return;
		}
		Direction facing = blockState.getValue(HorizontalDirectionalBlock.FACING);
		// 文字层的朝向要和牌子一致，否则字会横在牌面上
		BlockState glowState = glow.defaultBlockState().setValue(SignGlowBlock.FACING, facing);
		addModel(state.parts, glowState);
	}

	public void submit(State state, PoseStack poseStack, SubmitNodeCollector submitNodeCollector, CameraRenderState camera) {
		if (state.parts.isEmpty()) {
			return;
		}
		// 正常 50%（灯面一半）、封禁 12% 残影，和 1.20.4 的 BRIGHT / DIM 同值
		final float bright = state.banned ? DIM : BRIGHT;
		submitNodeCollector.submitCustomGeometry(poseStack, RenderTypes.cutoutMovingBlock(), (pose, buffer) -> {
			QuadInstance instance = new QuadInstance();
			instance.setColor(WHITE);
			instance.scaleColor(bright);
			instance.setLightCoords(FULL_BRIGHT);
			instance.setOverlayCoords(0);
			for (BlockStateModelPart part : state.parts) {
				for (Direction direction : Direction.values()) {
					emit(buffer, pose, instance, part.getQuads(direction));
				}
				// 无朝向的 quad（有的面写不了 cullface 时会落到这里），漏掉就会缺面
				emit(buffer, pose, instance, part.getQuads(null));
			}
		});
	}

	private static void emit(VertexConsumer buffer, PoseStack.Pose pose, QuadInstance instance, List<BakedQuad> quads) {
		for (BakedQuad quad : quads) {
			buffer.putBakedQuad(pose, quad, instance);
		}
	}

	private static void addModel(List<BlockStateModelPart> target, BlockState blockState) {
		BlockStateModel model = Minecraft.getInstance().getModelManager().getBlockStateModelSet().get(blockState);
		model.collectParts(RandomSource.create(0L), target);
	}

	public static final class State extends BlockEntityRenderState {
		final List<BlockStateModelPart> parts = new ObjectArrayList<>();
		boolean banned;
	}
}
