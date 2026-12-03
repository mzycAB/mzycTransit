package com.mzycab.mzyctransit;

import com.mzycab.mzyctransit.block.BdPole1Block;
import com.mzycab.mzyctransit.block.BdPole2Block;
import com.mzycab.mzyctransit.block.BdPole3Block;
import com.mzycab.mzyctransit.block.BdPole5Block;
import com.mzycab.mzyctransit.block.BdPole7Block;
import com.mzycab.mzyctransit.block.BdPole9Block;
import com.mzycab.mzyctransit.block.BdPole20Block;
import com.mzycab.mzyctransit.block.BdPole21Block;
import com.mzycab.mzyctransit.block.WhitePole4cBlock;
import com.mzycab.mzyctransit.block.TrafficLightC3Block;
import com.mzycab.mzyctransit.block.TrafficLightC3StaticBlock;
import com.mzycab.mzyctransit.block.TrafficLightH10Block;
import com.mzycab.mzyctransit.block.TrafficLightOverlayBlock;
import com.mzycab.mzyctransit.block.TrafficLightPlan;
import com.mzycab.mzyctransit.block.TrafficLightPlanBlock;
import com.mzycab.mzyctransit.block.TrafficLightR2Block;
import com.mzycab.mzyctransit.block.entity.TrafficLightDisplayBlockEntity;
import com.mojang.serialization.Codec;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerChunkEvents;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.fabricmc.fabric.api.networking.v1.PacketSender;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.fabricmc.fabric.api.object.builder.v1.block.entity.FabricBlockEntityTypeBuilder;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.itemgroup.v1.FabricItemGroup;
import net.fabricmc.fabric.api.itemgroup.v1.ItemGroupEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Registry;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.phys.Vec3;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.function.Function;

public class MzycTransit implements ModInitializer {
	public static final String MOD_ID = "mzyctransit";

	public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

	/** 杆件与灯头是金属装饰方块，形状非满块，不遮挡相邻方块 */
	private static BlockBehaviour.Properties decor() {
		return BlockBehaviour.Properties.of()
				.mapColor(MapColor.METAL)
				.strength(1.5F, 6.0F)
				.noOcclusion()
				.sound(SoundType.METAL);
	}

	/**
	 * 灯头专用属性：关掉原版地形粒子，避免模型几十个 box 被逐块撒粒子的“爆粒子”。
	 * 碎屑改由 {@code DirectionalModelBlock#playerWillDestroy} 按模型包围盒撒一小把。
	 */
	private static BlockBehaviour.Properties lightDecor() {
		return decor().noTerrainParticles();
	}

	/**
	 * 动态红绿灯专用属性：开机点亮形态（红/黄/绿）提供 15 级亮度，关机为 0。
	 * 灯镜发光贴图配合 cutout 渲染层，在客户端初始化时设置。
	 */
	private static BlockBehaviour.Properties litLightDecor() {
		return lightDecor().lightLevel(state -> state.getValue(TrafficLightC3Block.DISPLAY).isLit() ? 15 : 0);
	}

	/** 粗灰色圆杆（bd_pole_1） */
	public static final Block BD_POLE_1 = new BdPole1Block(decor());
	/** 细灰色杆（bd_pole_2） */
	public static final Block BD_POLE_2 = new BdPole2Block(decor());
	/** 细灰色弯杆（bd_pole_3） */
	public static final Block BD_POLE_3 = new BdPole3Block(decor());
	/** 细灰色横杆（bd_pole_5） */
	public static final Block BD_POLE_5 = new BdPole5Block(decor());
	/** 细灰色横臂（带安装支架）（bd_pole_7） */
	public static final Block BD_POLE_7 = new BdPole7Block(decor());
	/** 粗灰色横臂（带安装支架）（bd_pole_9） */
	public static final Block BD_POLE_9 = new BdPole9Block(decor());
	/** 粗灰色圆杆（带底座）（bd_pole_20） */
	public static final Block BD_POLE_20 = new BdPole20Block(decor());
	/** 粗灰色圆杆（底座下沉）（bd_pole_21） */
	public static final Block BD_POLE_21 = new BdPole21Block(decor());
	/** 白色横杆（white_pole_4c） */
	public static final Block WHITE_POLE_4C = new WhitePole4cBlock(decor());

	/** 竖向红绿灯-全能：常灭静态版，没有动态循环 */
	public static final Block TRAFFIC_LIGHT_C3_STATIC = new TrafficLightC3StaticBlock(lightDecor());
	/** 横向红绿灯（jinzai_traffic_light_h10） */
	public static final Block TRAFFIC_LIGHT_H10 = new TrafficLightH10Block(lightDecor());
	/** 人行红绿灯（jinzai_traffic_light_r2） */
	public static final Block TRAFFIC_LIGHT_R2 = new TrafficLightR2Block(lightDecor());

	/**
	 * 动态竖向红绿灯的组合轴：相位 1..4 → 南北 / 东西 → 直行 / 左转 / 右转 / 调头。
	 * 注册名与物品名都由这三者拼出，顺序同时就是物品栏里的顺序。
	 */
	private static final TrafficLightPlan.Function[] PLAN_FUNCTIONS = {
			TrafficLightPlan.Function.STRAIGHT, TrafficLightPlan.Function.LEFT,
			TrafficLightPlan.Function.RIGHT, TrafficLightPlan.Function.UTURN };
	private static final TrafficLightPlan.Axis[] PLAN_AXES = {
			TrafficLightPlan.Axis.NS, TrafficLightPlan.Axis.EW };

	/** 全部动态竖向红绿灯的行数：只有相位表里确实安排了绿灯段的组合才注册。 */
	private static int planLightCount() {
		int count = 0;
		for (int preset = 1; preset <= TrafficLightPlan.PRESET_COUNT; preset++) {
			for (TrafficLightPlan.Axis axis : PLAN_AXES) {
				for (TrafficLightPlan.Function function : PLAN_FUNCTIONS) {
					if (TrafficLightPlan.hasPhase(preset, axis, function)) {
						count++;
					}
				}
			}
		}
		return count;
	}

	/** 全部动态竖向红绿灯 */
	public static final Block[] PLAN_LIGHTS = new Block[planLightCount()];
	/** 与 {@link #PLAN_LIGHTS} 一一对应的注册 id */
	public static final String[] PLAN_LIGHT_IDS = new String[PLAN_LIGHTS.length];

	static {
		int index = 0;
		for (int preset = 1; preset <= TrafficLightPlan.PRESET_COUNT; preset++) {
			for (TrafficLightPlan.Axis axis : PLAN_AXES) {
				for (TrafficLightPlan.Function function : PLAN_FUNCTIONS) {
					if (!TrafficLightPlan.hasPhase(preset, axis, function)) {
						continue;
					}
					PLAN_LIGHTS[index] = new TrafficLightPlanBlock(litLightDecor(), function, axis, preset);
					PLAN_LIGHT_IDS[index] = planLightId(preset, function, axis);
					index++;
				}
			}
		}
	}

	/**
	 * 直行灯的箭头版（8 道：相位 1..4 × 南北/东西）。相位、行为与圆形版逐 tick 相同，
	 * 只把灯面的圆镜换成直行箭头；物品栏里排在各自圆形版后面。
	 */
	public static final Block[] STRAIGHT_ARROW_LIGHTS = new Block[TrafficLightPlan.PRESET_COUNT * 2];
	public static final String[] STRAIGHT_ARROW_IDS = new String[STRAIGHT_ARROW_LIGHTS.length];

	static {
		int index = 0;
		for (int preset = 1; preset <= TrafficLightPlan.PRESET_COUNT; preset++) {
			for (TrafficLightPlan.Axis axis : PLAN_AXES) {
				STRAIGHT_ARROW_LIGHTS[index] = new TrafficLightPlanBlock(litLightDecor(),
						TrafficLightPlan.Function.STRAIGHT, axis, preset, true);
				STRAIGHT_ARROW_IDS[index] = arrowLightId(preset, axis);
				index++;
			}
		}
	}

	/**
	 * 按 (相位, 功能, 方向) 直查的方块表：类加载时按与 {@link #PLAN_LIGHTS} 相同的顺序建好，
	 * 查询不再拼注册名、也不再逐个比对字符串（界面悬停提示每帧都要查一次）。
	 */
	private static final Block[][][] PLAN_LIGHT_LOOKUP;
	/** 按 (相位, 方向) 直查的箭头版直行表。 */
	private static final Block[][] STRAIGHT_ARROW_LOOKUP;

	static {
		TrafficLightPlan.Function[] functions = TrafficLightPlan.Function.values();
		TrafficLightPlan.Axis[] axes = PLAN_AXES;
		Block[][][] planLookup = new Block[TrafficLightPlan.PRESET_COUNT][functions.length][axes.length];
		int index = 0;
		for (int preset = 1; preset <= TrafficLightPlan.PRESET_COUNT; preset++) {
			for (TrafficLightPlan.Axis axis : axes) {
				for (TrafficLightPlan.Function function : functions) {
					if (TrafficLightPlan.hasPhase(preset, axis, function)) {
						planLookup[preset - 1][function.ordinal()][axis.ordinal()] = PLAN_LIGHTS[index];
					}
					index++;
				}
			}
		}
		PLAN_LIGHT_LOOKUP = planLookup;

		Block[][] arrowLookup = new Block[TrafficLightPlan.PRESET_COUNT][axes.length];
		for (int preset = 1; preset <= TrafficLightPlan.PRESET_COUNT; preset++) {
			for (TrafficLightPlan.Axis axis : axes) {
				arrowLookup[preset - 1][axis.ordinal()] = STRAIGHT_ARROW_LIGHTS[(preset - 1) * axes.length + axis.ordinal()];
			}
		}
		STRAIGHT_ARROW_LOOKUP = arrowLookup;
	}

	/**
	 * 按 (相位, 功能, 方向) 取动态灯方块；该组合没有注册时返回 {@code null}。
	 * 界面点击选项后由服务端据此把全能红绿灯替换成对应灯。
	 */
	public static Block planLight(int preset, TrafficLightPlan.Function function, TrafficLightPlan.Axis axis) {
		if (preset < 1 || preset > TrafficLightPlan.PRESET_COUNT) {
			return null;
		}
		return PLAN_LIGHT_LOOKUP[preset - 1][function.ordinal()][axis.ordinal()];
	}

	/** 同 {@link #planLight(int, TrafficLightPlan.Function, TrafficLightPlan.Axis)}，但直行可分圆圈版/箭头版。 */
	public static Block planLight(int preset, TrafficLightPlan.Function function, TrafficLightPlan.Axis axis,
			boolean arrowStraight) {
		if (function != TrafficLightPlan.Function.STRAIGHT || !arrowStraight) {
			return planLight(preset, function, axis);
		}
		return STRAIGHT_ARROW_LOOKUP[preset - 1][axis.ordinal()];
	}

	/** 注册 id 与物品名同序：相位 → 功能 → 方向。 */
	private static String planLightId(int preset, TrafficLightPlan.Function function, TrafficLightPlan.Axis axis) {
		return "traffic_light_p" + preset + "_" + function.id() + "_" + axis.id();
	}

	/** 箭头版直行的注册 id：紧跟在同名圆形版后面加 _arrow。 */
	private static String arrowLightId(int preset, TrafficLightPlan.Axis axis) {
		return "traffic_light_p" + preset + "_straight_" + axis.id() + "_arrow";
	}

	/** 所有需要挂显示承载实体的灯：圆形版 32 道 + 箭头版 8 道。 */
	private static Block[] allPlanLights() {
		Block[] all = new Block[PLAN_LIGHTS.length + STRAIGHT_ARROW_LIGHTS.length];
		System.arraycopy(PLAN_LIGHTS, 0, all, 0, PLAN_LIGHTS.length);
		System.arraycopy(STRAIGHT_ARROW_LIGHTS, 0, all, PLAN_LIGHTS.length, STRAIGHT_ARROW_LIGHTS.length);
		return all;
	}

	/**
	 * 显示部件索引方块：不放进创造栏、也不会被放置，只让 灯镜 / 左转箭头 / 右转箭头 / 数码管
	 * 的薄片模型在资源加载阶段被烘焙出来，供方块实体渲染器按 (种类, 朝向, 显示状态) 取用。
	 * 这样红绿灯本体的方块模型只剩外壳，每秒跳数字不再改状态、也不再重建区块网格。
	 */
	public static final Block TRAFFIC_LIGHT_DISPLAY = new TrafficLightOverlayBlock(BlockBehaviour.Properties.of()
			.mapColor(MapColor.METAL)
			.strength(1.5F, 6.0F)
			.noOcclusion()
			.noTerrainParticles()
			.sound(SoundType.METAL));

	/** 全部动态红绿灯共用的一种显示承载实体类型（无数据、无刻更新）。 */
	public static final BlockEntityType<TrafficLightDisplayBlockEntity> TRAFFIC_LIGHT_DISPLAY_BE =
			FabricBlockEntityTypeBuilder.create(TrafficLightDisplayBlockEntity::new, allPlanLights()).build();

	/** 仅用于创造模式标签图标的标志物，不放入任何标签 */
	public static final Item LOGO = new Item(new Item.Properties());

	/**
	 * 全能红绿灯界面的打开器，由客户端初始化时注入（{@code MzycTransitClient}）。
	 * 方块类在主源码集里，不能直接引用客户端类，因此用这个钩子转一手；
	 * 专用服务端上该字段为 null，右键不做任何反馈。
	 */
	public static java.util.function.Function<BlockPos, Boolean> UNIVERSAL_SCREEN_OPENER;

	/**
	 * 全能红绿灯界面点选后“把方块换掉”的通道：客户端发 (位置, 相位, 功能, 方向, 朝向)，
	 * 服务端校验目标确实是全能红绿灯、玩家在附近，再替换成对应动态灯（点亮态）。
	 */
	public static final ResourceLocation REPLACE_LIGHT_CHANNEL = id("replace_light");

	/**
	 * 灯头破坏碎屑粒子：携带方块状态的 BLOCK 类粒子。
	 *
	 * <p>不能直接用 {@code minecraft:block}——客户端的 TerrainParticle$Provider 会再查
	 * 方块状态上的 noTerrainParticles 标记并拒收，而灯头恰恰关闭了这个标记（否则原版
	 * 按碰撞箱逐 box 撒粒子会爆几百个）。自定义类型配合客户端工厂（MzycTransitClient）
	 * 直接 new TerrainParticle，绕开这道闸门。</p>
	 */
	public static final ParticleType<BlockParticleOption> BLOCK_BREAK = Registry.register(
			BuiltInRegistries.PARTICLE_TYPE, id("block_break"),
			new ParticleType<>(false, BlockParticleOption.DESERIALIZER) {
				@Override
				public Codec<BlockParticleOption> codec() {
					return BlockParticleOption.codec(this);
				}
			});

	public static final ResourceKey<CreativeModeTab> TAB_KEY =
			ResourceKey.create(Registries.CREATIVE_MODE_TAB, id("main"));

	@Override
	public void onInitialize() {
		register("bd_pole_1", BD_POLE_1);
		register("bd_pole_2", BD_POLE_2);
		register("bd_pole_3", BD_POLE_3);
		register("bd_pole_5", BD_POLE_5);
		register("bd_pole_7", BD_POLE_7);
		register("bd_pole_9", BD_POLE_9);
		register("bd_pole_20", BD_POLE_20);
		register("bd_pole_21", BD_POLE_21);
		register("white_pole_4c", WHITE_POLE_4C);
		register("traffic_light_c3_all", TRAFFIC_LIGHT_C3_STATIC);
		register("traffic_light_h10", TRAFFIC_LIGHT_H10);
		register("traffic_light_r2", TRAFFIC_LIGHT_R2);
		for (int i = 0; i < PLAN_LIGHTS.length; i++) {
			register(PLAN_LIGHT_IDS[i], PLAN_LIGHTS[i]);
		}
		for (int i = 0; i < STRAIGHT_ARROW_LIGHTS.length; i++) {
			register(STRAIGHT_ARROW_IDS[i], STRAIGHT_ARROW_LIGHTS[i]);
		}

		// 显示部件索引方块与全部动态灯的显示承载实体（无物品、不进创造栏）
		Registry.register(BuiltInRegistries.BLOCK, id("traffic_light_display"), TRAFFIC_LIGHT_DISPLAY);
		Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, id("traffic_light_display"), TRAFFIC_LIGHT_DISPLAY_BE);

		// 老存档兼容：升级前放下的红绿灯没有方块实体（灯镜与数字过去由方块模型画），
		// 区块加载时补建，随后随区块数据正常同步到客户端（只筛真正含红绿灯的分段，可重复执行）。
		ServerChunkEvents.CHUNK_LOAD.register(TrafficLightDisplayBlockEntity::ensureDisplayEntities);
		ServerPlayNetworking.registerGlobalReceiver(REPLACE_LIGHT_CHANNEL, MzycTransit::onReplaceLight);
		Registry.register(BuiltInRegistries.ITEM, id("logo"), LOGO);

		CreativeModeTab tab = FabricItemGroup.builder()
				.icon(() -> new ItemStack(LOGO))
				.title(Component.translatable("itemGroup.mzyctransit"))
				.build();
		Registry.register(BuiltInRegistries.CREATIVE_MODE_TAB, TAB_KEY, tab);

		ItemGroupEvents.modifyEntriesEvent(TAB_KEY)
				.register(entries -> {
					entries.accept(BD_POLE_1.asItem());
					entries.accept(BD_POLE_2.asItem());
					entries.accept(BD_POLE_3.asItem());
					entries.accept(BD_POLE_5.asItem());
					entries.accept(BD_POLE_7.asItem());
					entries.accept(BD_POLE_9.asItem());
					entries.accept(BD_POLE_20.asItem());
					entries.accept(BD_POLE_21.asItem());
					entries.accept(WHITE_POLE_4C.asItem());
					entries.accept(TRAFFIC_LIGHT_H10.asItem());
					entries.accept(TRAFFIC_LIGHT_R2.asItem());
					// 竖向红绿灯组：全能打头，后面按 相位 → 方向 → 功能 排；直行的圆形版后面紧跟箭头版
					entries.accept(TRAFFIC_LIGHT_C3_STATIC.asItem());
					for (int preset = 1; preset <= TrafficLightPlan.PRESET_COUNT; preset++) {
						for (TrafficLightPlan.Axis axis : PLAN_AXES) {
							for (TrafficLightPlan.Function function : PLAN_FUNCTIONS) {
								Block light = planLight(preset, function, axis);
								if (light != null) {
									entries.accept(light.asItem());
								}
								if (function == TrafficLightPlan.Function.STRAIGHT) {
									Block arrow = planLight(preset, function, axis, true);
									if (arrow != null) {
										entries.accept(arrow.asItem());
									}
								}
							}
						}
					}
				});

		LOGGER.info("mzycTransit initialized");
	}

	private static void register(String name, Block block) {
		Registry.register(BuiltInRegistries.BLOCK, id(name), block);
		Registry.register(BuiltInRegistries.ITEM, id(name), new BlockItem(block, new Item.Properties()));
	}

	/** 网络线程收到的点选请求，转到主线程执行（方块操作必须在主线程）。 */
	private static void onReplaceLight(MinecraftServer server, ServerPlayer player,
			ServerGamePacketListenerImpl handler, FriendlyByteBuf buf, PacketSender responseSender) {
		BlockPos pos = buf.readBlockPos();
		int preset = buf.readVarInt();
		int functionId = buf.readVarInt();
		int axisId = buf.readVarInt();
		boolean arrowStraight = buf.readBoolean();
		server.execute(() -> replaceLight(player, pos, preset, functionId, axisId, arrowStraight));
	}

	/**
	 * 把目标位置的全能红绿灯替换成所选动态灯，朝向沿用原方块，玩家视角不变。
	 *
	 * <p>校验三件事：目标仍是全能红绿灯、玩家在 64 格内、参数在合法范围。
	 * 通过则替换为点亮态；成功与失败都不向聊天栏输出任何提示。</p>
	 */
	private static void replaceLight(ServerPlayer player, BlockPos pos, int preset, int functionId, int axisId,
			boolean arrowStraight) {
		Level level = player.level();
		TrafficLightPlan.Function[] functions = TrafficLightPlan.Function.values();
		TrafficLightPlan.Axis[] axes = TrafficLightPlan.Axis.values();
		Block target = preset >= 1 && preset <= TrafficLightPlan.PRESET_COUNT
				&& functionId >= 0 && functionId < functions.length
				&& axisId >= 0 && axisId < axes.length
						? planLight(preset, functions[functionId], axes[axisId], arrowStraight)
						: null;
		BlockState old = level.getBlockState(pos);
		boolean ok = target != null
				&& old.is(TRAFFIC_LIGHT_C3_STATIC)
				&& player.distanceToSqr(Vec3.atCenterOf(pos)) <= 64.0D * 64.0D;
		if (ok) {
			Direction facing = old.getValue(HorizontalDirectionalBlock.FACING);
			BlockState state = target.defaultBlockState()
					.setValue(HorizontalDirectionalBlock.FACING, facing)
					.setValue(TrafficLightC3Block.DISPLAY, ((TrafficLightC3Block) target).phaseOf(level.getGameTime()));
			level.setBlock(pos, state, Block.UPDATE_ALL);
		}
	}

	public static ResourceLocation id(String path) {
		return new ResourceLocation(MOD_ID, path);
	}
}
