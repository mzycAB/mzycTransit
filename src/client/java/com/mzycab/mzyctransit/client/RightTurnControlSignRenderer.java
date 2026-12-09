package com.mzycab.mzyctransit.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mzycab.mzyctransit.MzycTransit;
import com.mzycab.mzyctransit.block.SignGlowBlock;
import com.mzycab.mzyctransit.block.entity.RightTurnControlSignBlockEntity;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.BlockRenderDispatcher;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;

/**
 * 右转控制牌（竖牌 / 横牌共用）的自发光文字层。
 *
 * <p>做法与红绿灯灯面完全一致：几何取自“文字层索引方块”在资源加载阶段就已烘焙好的薄片模型，
 * 顶点用 {@link LightTexture#FULL_BRIGHT} 逐条 {@code putBulkData} 出去，
 * 着色器换成 {@link #GLOW_LAYER}（信标光柱：只做「贴图 × 顶点色」，不采样光照贴图、不做方向光）。
 * 于是无论白天黑夜、灯下还是背光，字都不受环境光影响。</p>
 *
 * <p>亮度按用户要求压到一半：顶点色取 {@link #BRIGHT} = 0.5，白色字面乘成中性灰，
 * 既保留“自发光”的平铺质感，又不会在夜里亮得和灯镜抢眼。</p>
 *
 * <p><b>屏蔽：</b>石斧右键这块牌子后，方块实体的 {@code banned} 为真，同一份薄片改用
 * {@link #DIM} = 0.12 的近黑顶点色画——字还留在牌面上，但看上去就是熄掉的，不再发光。</p>
 */
public class RightTurnControlSignRenderer implements BlockEntityRenderer<RightTurnControlSignBlockEntity> {

	/** 与红绿灯灯面同一套：{@code beacon_beam}，半透明、只写颜色不写深度。 */
	private static final RenderType GLOW_LAYER = RenderType.beaconBeam(TextureAtlas.LOCATION_BLOCKS, true);

	/** 字的亮度系数（原亮度的一半）。 */
	private static final float BRIGHT = 0.5F;

	/** 被屏蔽后字的亮度：接近熄灭，字还看得见，但明显不发光。 */
	private static final float DIM = 0.12F;

	/** 显示部件方块的状态：每种牌一张「朝向 → 状态」表，静态拼一次。 */
	private static final Map<Block, Map<Direction, BlockState>> GLOW_STATES = new HashMap<>();

	/** 已烘焙 quad 表缓存；模型在资源重载后会换实例，用 model 身份校验。 */
	private static final Map<BlockState, CachedQuads> CACHE = new HashMap<>();

	static {
		for (Block glow : new Block[] {MzycTransit.RIGHT_TURN_CONTROL_GLOW, MzycTransit.RIGHT_TURN_CONTROL_GLOW_WIDE}) {
			Map<Direction, BlockState> states = new EnumMap<>(Direction.class);
			for (Direction direction : Direction.Plane.HORIZONTAL) {
				states.put(direction, glow.defaultBlockState().setValue(SignGlowBlock.FACING, direction));
			}
			GLOW_STATES.put(glow, states);
		}
	}

	public RightTurnControlSignRenderer(BlockEntityRendererProvider.Context context) {
	}

	/** 和灯面一致放宽到 256 格，免得远处只剩空牌面、字先消失。 */
	@Override
	public int getViewDistance() {
		return 256;
	}

	@Override
	public void render(RightTurnControlSignBlockEntity blockEntity, float partialTick, PoseStack poseStack,
			MultiBufferSource bufferSource, int packedLight, int packedOverlay) {
		BlockState state = blockEntity.getBlockState();
		Block block = state.getBlock();
		Block glow;
		if (block == MzycTransit.RIGHT_TURN_CONTROL_SIGN) {
			glow = MzycTransit.RIGHT_TURN_CONTROL_GLOW;
		} else if (block == MzycTransit.RIGHT_TURN_CONTROL_WIDE) {
			glow = MzycTransit.RIGHT_TURN_CONTROL_GLOW_WIDE;
		} else {
			return;
		}
		Direction facing = state.getValue(HorizontalDirectionalBlock.FACING);
		BlockState glowState = GLOW_STATES.get(glow).get(facing);
		if (glowState == null) {
			return;
		}
		// 每次现取：模型表与资源重载相关，缓存下来会用到旧的那份。
		BlockRenderDispatcher renderer = Minecraft.getInstance().getBlockRenderer();
		BakedModel model = renderer.getBlockModel(glowState);
		VertexConsumer consumer = bufferSource.getBuffer(GLOW_LAYER);
		PoseStack.Pose pose = poseStack.last();
		// 屏蔽后整块牌子的字一起熄掉：同一份薄片，亮度压到近黑
		float bright = blockEntity.banned() ? DIM : BRIGHT;
		for (BakedQuad quad : quadsFor(glowState, model)) {
			consumer.putBulkData(pose, quad, bright, bright, bright, 1.0F, LightTexture.FULL_BRIGHT, packedOverlay);
		}
	}

	/**
	 * 取该状态（朝向）的薄片 quad 表（6 个方向 + null，顺序与原版一致）。
	 * 随机种子固定为原版用的 42 且逐个方向重置，缓存结果与原版每帧现算逐条相同。
	 */
	private static List<BakedQuad> quadsFor(BlockState state, BakedModel model) {
		CachedQuads cached = CACHE.get(state);
		if (cached != null && cached.model == model) {
			return cached.quads;
		}
		List<BakedQuad> quads = new ArrayList<>();
		RandomSource random = RandomSource.create(42L);
		for (Direction direction : Direction.values()) {
			random.setSeed(42L);
			quads.addAll(model.getQuads(state, direction, random));
		}
		random.setSeed(42L);
		quads.addAll(model.getQuads(state, null, random));
		List<BakedQuad> result = List.copyOf(quads);
		CACHE.put(state, new CachedQuads(model, result));
		return result;
	}

	private record CachedQuads(BakedModel model, List<BakedQuad> quads) {
	}
}
