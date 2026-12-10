package com.mzycab.mzyctransit.block;

import com.mzycab.mzyctransit.MzycTransit;
import java.util.IdentityHashMap;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.client.particle.ParticleEngine;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.server.level.ServerLevel;
import net.minecraftforge.client.IBlockRenderProperties;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * 通用四向朝向方块：模型是 bbmodel 直接导出的 JSON，碰撞箱由建模里每个 cube 元素
 * （含 element rotation 的 8 角包围盒）生成，并按 {@code FACING} 做 90° 旋转。
 *
 * <p>包围盒数据由 {@link ModelShapes} 提供（像素坐标，north 朝向），与建模严格一致、
 * <b>不裁剪到 0..16</b>：模型伸到方块格外的那部分（灯头前沿、红绿灯上下出格、弯杆下摆、
 * 横臂支架）同样参与碰撞与选中轮廓。这样形状与画面一一对应，不会出现“看得见、碰不到”
 * 或“只有一格轮廓内才有碰撞”的情况。</p>
 *
 * <p>碰撞箱由 {@link CollisionShapes} 一次性光栅化生成，不再用 {@code Shapes.or} 逐个合并：
 * 后者每次合并都会按“已合并形状的坐标平面 + 新盒子的坐标平面”重建离散网格，格子数随平面数
 * 三次增长，140 个盒子累加要接近 20 秒/朝向，7 个共用 c3 外壳的方块 × 4 朝向加起来就把启动
 * 拖到了两分多钟。光栅化版本是“分配一次网格 + 每个盒子填自己的格子”，实测同形状从 4.9 秒
 * 降到几毫秒，且覆盖范围与逐个合并完全一致。</p>
 */
public abstract class DirectionalModelBlock extends HorizontalDirectionalBlock {

	/** 破坏碎屑数量：和普通方块一个量级，不随模型面数增加 */
	private static final int BREAK_PARTICLE_COUNT = 16;

	/**
	 * 同一套包围盒只构建一次碰撞箱。红绿灯的 c3 外壳被多个方块（南北 / 东西 / 循环版 /
	 * 左转 / 右转）共用同一份 {@link ModelShapes} 数组，按数组实例缓存后这些方块共享结果。
	 */
	private static final Map<double[][], VoxelShape[]> SHAPES_BY_BOXES = new IdentityHashMap<>();

	/** 索引：Direction.Plane.HORIZONTAL 的 get2DDataValue()（SOUTH=0, WEST=1, NORTH=2, EAST=3） */
	private final VoxelShape[] shapes;

	/** 客户端渲染属性（只用来接管破坏碎屑），懒建一次；服务端从来不问这个口子。 */
	private Object renderProperties;

	protected DirectionalModelBlock(Properties properties, double[][] boxes) {
		super(properties);
		this.registerDefaultState(this.stateDefinition.any().setValue(FACING, Direction.NORTH));
		this.shapes = shapesFor(boxes);
	}

	/**
	 * 关掉原版的破坏碎屑，碎屑统一由 {@link #onRemove} 撒的那一小把（{@link #BREAK_PARTICLE_COUNT} 个）负责。
	 *
	 * <p><b>为什么 1.18.2 要单独处理：</b>1.20.x 有 {@code Properties#noTerrainParticles()} 这个开关，
	 * 1.18.2 的 {@code BlockBehaviour.Properties} 里没有（那是 1.19.3 才加的）。但 Forge 在
	 * {@code ParticleEngine#destroy} 一开始就插了个口子：先问 {@code IBlockRenderProperties#addDestroyEffects}，
	 * 返回 {@code true} 就整段跳过。原版那段是「按碰撞箱的每个 box 撒，每轴至少 2 个」，
	 * 灯头这类模型有几十个 box，一次破坏会喷出几百个粒子——正是玩家看到的“大量破坏粒子”。
	 * 返回 {@code true} 之后只剩我们自己那 16 个，与其余版本表现一致。</p>
	 *
	 * <p>默认实现（{@code IBlockRenderProperties.DUMMY}）的另外两个方法（{@code addHitEffects}、
	 * {@code getFogColor}）都是接口默认行为，这里不覆盖就等于原版，不影响别的渲染。</p>
	 */
	@Override
	public Object getRenderPropertiesInternal() {
		if (this.renderProperties == null) {
			this.renderProperties = new IBlockRenderProperties() {
				@Override
				public boolean addDestroyEffects(BlockState state, Level level, BlockPos pos, ParticleEngine engine) {
					return true;
				}
			};
		}
		return this.renderProperties;
	}

	/**
	 * 按 4 个朝向生成碰撞箱，同一份包围盒只算一次（{@link #SHAPES_BY_BOXES} 按数组实例缓存）。
	 * 供子类为“第二个状态”（例如按钮的按下态）复用同一套旋转与光栅化逻辑。
	 */
	static VoxelShape[] shapesFor(double[][] boxes) {
		VoxelShape[] cached = SHAPES_BY_BOXES.get(boxes);
		if (cached != null) {
			return cached;
		}
		VoxelShape[] built = new VoxelShape[4];
		for (Direction direction : Direction.Plane.HORIZONTAL) {
			double[][] rotated = new double[boxes.length][];
			for (int i = 0; i < boxes.length; i++) {
				rotated[i] = rotate(direction, boxes[i]);
			}
			built[direction.get2DDataValue()] = CollisionShapes.of(rotated);
		}
		SHAPES_BY_BOXES.put(boxes, built);
		return built;
	}

	/**
	 * 把 north 朝向下的一个长方体按方块模型的 y 轴旋转量转过去，
	 * 与 blockstate 的 "y": 90 / 180 / 270 保持一致：(x, z) → (16 - z, x)。
	 */
	static double[] rotate(Direction direction, double[] box) {
		double x0 = box[0];
		double y0 = box[1];
		double z0 = box[2];
		double x1 = box[3];
		double y1 = box[4];
		double z1 = box[5];
		return switch (direction) {
			case EAST -> new double[] {16 - z1, y0, x0, 16 - z0, y1, x1};
			case SOUTH -> new double[] {16 - x1, y0, 16 - z1, 16 - x0, y1, 16 - z0};
			case WEST -> new double[] {z0, y0, 16 - x1, z1, y1, 16 - x0};
			default -> new double[] {x0, y0, z0, x1, y1, z1};
		};
	}

	/**
	 * 破坏碎屑。
	 *
	 * <p>原版的破坏粒子是按碰撞箱里的每个 box 撒的（每个 box 至少 2×2×2 个），
	 * 灯头这类模型有七八十个 box，实测一次破坏会喷出几百个彩色粒子。所以这类方块在
	 * 属性里标了 {@code noParticlesOnBreak()}，改为在这里按模型包围盒撒一小把 BLOCK
	 * 粒子——粒子的贴图仍取自模型，颜色还是红绿灯自己的。</p>
	 *
	 * <p>注意 1.20.1 的原版不读取这个标记：{@code Level#destroyBlock} 无条件发 2001
	 * 破坏事件，{@code shouldSpawnParticlesOnBreak()} 在 1.20.1 里没有任何调用点。
	 * 因此原版碎屑仍会照常出现，这里的自定义碎屑只是叠加在上面的一小把，不会造成
	 * “创造模式里一碎什么都没有”的情况。</p>
	 *
	 * <p>挂在 {@code onRemove} 而不是 {@code playerWillDestroy}：后者只在生存模式
	 * 破坏流程里被调用，创造模式（以及爆炸、指令清空）走的是 {@code Level#destroyBlock}，
	 * 不会经过它。方块状态被移除为空气时必然触发 {@code onRemove}，所有破坏路径都能覆盖。</p>
	 */
	@Override
	public void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean moved) {
		if (newState.isAir() && level instanceof ServerLevel serverLevel) {
			AABB bounds = state.getShape(level, pos).bounds();
			double centerX = pos.getX() + (bounds.minX + bounds.maxX) * 0.5D;
			double centerY = pos.getY() + (bounds.minY + bounds.maxY) * 0.5D;
			double centerZ = pos.getZ() + (bounds.minZ + bounds.maxZ) * 0.5D;
			double spreadX = Math.max(0.1D, (bounds.maxX - bounds.minX) * 0.5D);
			double spreadY = Math.max(0.1D, (bounds.maxY - bounds.minY) * 0.5D);
			double spreadZ = Math.max(0.1D, (bounds.maxZ - bounds.minZ) * 0.5D);
			serverLevel.sendParticles(new BlockParticleOption(MzycTransit.BLOCK_BREAK, state),
					centerX, centerY, centerZ, BREAK_PARTICLE_COUNT, spreadX, spreadY, spreadZ, 0.02D);
		}
		super.onRemove(state, level, pos, newState, moved);
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		builder.add(FACING);
	}

	@Override
	public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
		return this.shapes[state.getValue(FACING).get2DDataValue()];
	}

	@Override
	public BlockState getStateForPlacement(BlockPlaceContext context) {
		return this.defaultBlockState().setValue(FACING, context.getHorizontalDirection().getOpposite());
	}
}
