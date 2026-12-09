package com.mzycab.mzyctransit.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mzycab.mzyctransit.MzycTransit;
import com.mzycab.mzyctransit.block.SignGlowBlock;
import com.mzycab.mzyctransit.block.entity.RightTurnControlSignBlockEntity;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.block.BlockModelRenderState;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider.Context;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer.CrumblingOverlay;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/**
 * 右转控制牌（竖牌 / 横牌共用）的自发光文字层。
 *
 * <p>做法与红绿灯灯面完全一致：几何取自“文字层索引方块”在资源加载阶段就已烘焙好的薄片模型，
 * 交给 {@link SubmitNodeCollector#submitBlockModel} 时把光照值写成 15728880（全亮），
 * 于是无论白天黑夜、灯下还是背光，字都不受环境光影响——和 1.20.4 那条 beaconBeam 管线同一个效果。</p>
 *
 * <p><b>屏蔽：</b>石斧右键这块牌子后，方块实体的 {@code banned} 为真，文字层整层不提交，
 * 牌面上只剩黑底白框，看上去就是“字熄了”。（1.20.4 是压到 12% 亮度留个残影；
 * 26.3 的提交管线按整层出图，改为直接不画，语义一致、也不会因为顶点色被光照再次拾取而发灰。）</p>
 */
public class RightTurnControlSignRenderer implements BlockEntityRenderer<RightTurnControlSignBlockEntity, RightTurnControlSignRenderer.State> {

	/** 和灯面同一套全亮参数：光照 15728880 = 0xF000F0，叠加 0，无破碎覆盖。 */
	private static final int FULL_BRIGHT = 15728880;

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
		// 被封的牌子整层不画：字熄掉，只剩牌体
		if (state.banned || state.parts.isEmpty()) {
			return;
		}
		submitNodeCollector.submitBlockModel(poseStack, RenderTypes.cutoutMovingBlock(), state.parts,
				BlockModelRenderState.EMPTY_TINTS, FULL_BRIGHT, 0, 0);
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
