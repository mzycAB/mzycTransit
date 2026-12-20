package com.mzycab.mzyctransit;

import com.mzycab.mzyctransit.block.BdPole1Block;
import com.mzycab.mzyctransit.block.BdPole2Block;
import com.mzycab.mzyctransit.block.BdPole3Block;
import com.mzycab.mzyctransit.block.BdPole5Block;
import com.mzycab.mzyctransit.block.BdPole7Block;
import com.mzycab.mzyctransit.block.BdPole9Block;
import com.mzycab.mzyctransit.block.BdPole2BaseBlock;
import com.mzycab.mzyctransit.block.BdPole2SlabBlock;
import com.mzycab.mzyctransit.block.ConcreteFrameBlock;
import com.mzycab.mzyctransit.block.ConcreteSheetBlock;
import com.mzycab.mzyctransit.block.ConcreteThickFrameBlock;
import com.mzycab.mzyctransit.block.BdPole20Block;
import com.mzycab.mzyctransit.block.BdPole21Block;
import com.mzycab.mzyctransit.block.WhitePole4cBlock;
import com.mzycab.mzyctransit.item.ConcreteFrameGeneratorItem;
import com.mzycab.mzyctransit.item.CustomPhaseBoardItem;
import com.mzycab.mzyctransit.item.TrafficLightBrushItem;
import com.mzycab.mzyctransit.block.Display;
import com.mzycab.mzyctransit.block.ManualButtonBlock;
import com.mzycab.mzyctransit.block.ModelShapes;
import com.mzycab.mzyctransit.block.RightTurnControlSignBlock;
import com.mzycab.mzyctransit.block.RightTurnControlWideSignBlock;
import com.mzycab.mzyctransit.block.SignGlowBlock;
import com.mzycab.mzyctransit.block.entity.RightTurnControlSignBlockEntity;
import com.mzycab.mzyctransit.block.TrafficLightC3Block;
import com.mzycab.mzyctransit.block.TrafficLightC3StaticBlock;
import com.mzycab.mzyctransit.block.TrafficLightC5Block;
import com.mzycab.mzyctransit.block.TrafficLightC5PlanBlock;
import com.mzycab.mzyctransit.block.TrafficLightH10Block;
import com.mzycab.mzyctransit.block.TrafficLightH10Phase6Block;
import com.mzycab.mzyctransit.block.TrafficLightH10PlanBlock;
import com.mzycab.mzyctransit.block.TrafficLightH10StaticBlock;
import com.mzycab.mzyctransit.block.TrafficLightOverlayBlock;
import com.mzycab.mzyctransit.block.TrafficLightPhase6Block;
import com.mzycab.mzyctransit.block.TrafficLightPlan;
import com.mzycab.mzyctransit.block.TrafficLightPlanBlock;
import com.mzycab.mzyctransit.block.TrafficLightR2Block;
import com.mzycab.mzyctransit.block.TrafficLightR2DisplayBlock;
import com.mzycab.mzyctransit.block.TrafficLightR2Phase6Block;
import com.mzycab.mzyctransit.block.TrafficLightR2PlanBlock;
import com.mzycab.mzyctransit.block.TrafficLightR2StaticBlock;
import com.mzycab.mzyctransit.block.TrafficLightStaticBlock;
import com.mzycab.mzyctransit.block.entity.TrafficLightDisplayBlockEntity;
import com.mojang.serialization.Codec;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerChunkEvents;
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
import net.minecraft.world.level.block.entity.BlockEntity;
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
	 * 动态红绿灯专用属性：<b>不再给方块 15 级光照</b>。
	 * <p>
	 * 灯镜 / 箭头 / 数码管 / 人形已改为 PIDS 同款「屏幕背光」管线
	 * （{@code RenderType.beaconBeam}，见 {@code TrafficLightDisplayRenderer}），
	 * 亮度完全由贴图原色给出，不再依赖方块光照；壳子本身也不照亮世界。
	 * 顺带省掉每次红绿切换时 15 级光源触发的区块重算。
	 * <p>
	 * 方法名保持不变：动态灯 / 常亮灯 / 相位 6 / 人行灯的注册都走这一处。
	 */
	private static BlockBehaviour.Properties litLightDecor() {
		return lightDecor();
	}

	/**
	 * 手动按钮专用属性：模型盒子接近 20 个，关掉原版逐盒地形粒子；
	 * 硬度低一些，装错位置能顺手撸掉。
	 */
	private static BlockBehaviour.Properties buttonDecor() {
		return decor().noTerrainParticles().strength(0.6F, 6.0F);
	}

	/** 混凝土片专用属性：和混凝土一样偏硬、石头音效；薄片不遮挡相邻方块。 */
	private static BlockBehaviour.Properties concreteSheetDecor() {
		return BlockBehaviour.Properties.of()
				.mapColor(MapColor.STONE)
				.strength(1.8F, 6.0F)
				.noOcclusion()
				.sound(SoundType.STONE);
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
	/** 细灰色圆杆（带底座）（bd_pole_2_base）：底座板按细/粗粗度比 0.5 缩到 3.9 格 */
	public static final Block BD_POLE_2_BASE = new BdPole2BaseBlock(decor());
	/** 细灰色圆杆（底座下沉）（bd_pole_2_slab） */
	public static final Block BD_POLE_2_SLAB = new BdPole2SlabBlock(decor());
	/** 白色横杆（white_pole_4c） */
	public static final Block WHITE_POLE_4C = new WhitePole4cBlock(decor());

	/** 手动红绿灯按钮-贴墙：背面平贴，当普通完整方块随便放（装侧面时朝向贴着那一面） */
	public static final Block MANUAL_BUTTON = new ManualButtonBlock(buttonDecor(), true,
			ModelShapes.MANUAL_BUTTON, ModelShapes.MANUAL_BUTTON_PRESSED);
	/** 手动红绿灯按钮-粗杆：替换杆列中的一格（内含整段 bd_pole_1） */
	public static final Block MANUAL_BUTTON_POLE_THICK = new ManualButtonBlock(buttonDecor(), false,
			ModelShapes.MANUAL_BUTTON_POLE_THICK, ModelShapes.MANUAL_BUTTON_POLE_THICK_PRESSED);
	/** 手动红绿灯按钮-细杆：替换杆列中的一格（内含整段 bd_pole_2） */
	public static final Block MANUAL_BUTTON_POLE_THIN = new ManualButtonBlock(buttonDecor(), false,
			ModelShapes.MANUAL_BUTTON_POLE_THIN, ModelShapes.MANUAL_BUTTON_POLE_THIN_PRESSED);

	/** 竖向红绿灯-全能：常灭静态版，没有动态循环 */
	public static final Block TRAFFIC_LIGHT_C3_STATIC = new TrafficLightC3StaticBlock(lightDecor());
	/** 黄色红绿灯-全能：常灭静态版，配置界面与竖向红绿灯同一个 */
	public static final Block TRAFFIC_LIGHT_C5 = new TrafficLightC5Block(lightDecor());
	/** 横向红绿灯-全能：常灭静态版，配置界面与竖向红绿灯同一个 */
	public static final Block TRAFFIC_LIGHT_H10 = new TrafficLightH10Block(lightDecor());
	/** 人行红绿灯（jinzai_traffic_light_r2） */
	public static final Block TRAFFIC_LIGHT_R2 = new TrafficLightR2Block(lightDecor());
	/** 自定义相位板：和 MTR 铁路仪表板一样是纯物品，右键打开路口与相位编辑界面 */
	public static final Item CUSTOM_PHASE_BOARD = new CustomPhaseBoardItem(new Item.Properties().stacksTo(1));
	/** 红绿灯刷子：MTR 刷子的复制品，右键手动按钮打开人行绿灯时长界面（不会按下按钮） */
	public static final Item TRAFFIC_LIGHT_BRUSH = new TrafficLightBrushItem(new Item.Properties().stacksTo(1));
	/** 混凝土片边框生成器：右键混凝土片，在连通的片墙外围放一圈 2px 同色边框 */
	public static final Item CONCRETE_FRAME_GENERATOR =
			new ConcreteFrameGeneratorItem(new Item.Properties().stacksTo(1));
	/** 混凝土片粗边框生成器（8px 粗边框） */
	public static final Item CONCRETE_FRAME_THICK_GENERATOR =
			new ConcreteFrameGeneratorItem(new Item.Properties().stacksTo(1), true);
	/** 图片黏贴器（刷子外观）：右键混凝土片墙，把选中的内置图片 / 视频贴到整面墙上 */
	public static final Item PICTURE_PASTER =
			new com.mzycab.mzyctransit.item.PicturePasterItem(new Item.Properties().stacksTo(1));
	/** 图片黏贴删除器（刷子外观）：右键贴过图片 / 视频的混凝土片墙，删掉该媒体 */
	public static final Item PICTURE_ERASER =
			new com.mzycab.mzyctransit.item.PictureEraserItem(new Item.Properties().stacksTo(1));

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
	 * 黄色红绿灯（c5）的相位灯：与 {@link #PLAN_LIGHTS} 一一对应——相位表、灯面样式、
	 * 自定义相位板与区间联动全部共用，只是外壳换成 c5 的模型与碰撞箱。
	 */
	public static final Block[] YELLOW_PLAN_LIGHTS = new Block[PLAN_LIGHTS.length];
	/** 与 {@link #YELLOW_PLAN_LIGHTS} 一一对应的注册 id */
	public static final String[] YELLOW_PLAN_LIGHT_IDS = new String[YELLOW_PLAN_LIGHTS.length];
	/** 黄色直行箭头版（8 道） */
	public static final Block[] YELLOW_ARROW_LIGHTS = new Block[STRAIGHT_ARROW_LIGHTS.length];
	public static final String[] YELLOW_ARROW_IDS = new String[YELLOW_ARROW_LIGHTS.length];

	static {
		int index = 0;
		for (int preset = 1; preset <= TrafficLightPlan.PRESET_COUNT; preset++) {
			for (TrafficLightPlan.Axis axis : PLAN_AXES) {
				for (TrafficLightPlan.Function function : PLAN_FUNCTIONS) {
					if (!TrafficLightPlan.hasPhase(preset, axis, function)) {
						continue;
					}
					YELLOW_PLAN_LIGHTS[index] = new TrafficLightC5PlanBlock(litLightDecor(), function, axis, preset);
					YELLOW_PLAN_LIGHT_IDS[index] = yellowPlanLightId(preset, function, axis);
					index++;
				}
			}
		}
		int arrowIndex = 0;
		for (int preset = 1; preset <= TrafficLightPlan.PRESET_COUNT; preset++) {
			for (TrafficLightPlan.Axis axis : PLAN_AXES) {
				YELLOW_ARROW_LIGHTS[arrowIndex] = new TrafficLightC5PlanBlock(litLightDecor(),
						TrafficLightPlan.Function.STRAIGHT, axis, preset, true);
				YELLOW_ARROW_IDS[arrowIndex] = yellowArrowLightId(preset, axis);
				arrowIndex++;
			}
		}
	}

	/**
	 * 横向红绿灯（h10）的相位灯：与 {@link #PLAN_LIGHTS} 一一对应，行为完全共用，
	 * 外壳换成 h10；灯镜在渲染时按灯位平移。
	 */
	public static final Block[] H10_PLAN_LIGHTS = new Block[PLAN_LIGHTS.length];
	public static final String[] H10_PLAN_LIGHT_IDS = new String[H10_PLAN_LIGHTS.length];
	public static final Block[] H10_ARROW_LIGHTS = new Block[STRAIGHT_ARROW_LIGHTS.length];
	public static final String[] H10_ARROW_IDS = new String[H10_ARROW_LIGHTS.length];

	static {
		int index = 0;
		for (int preset = 1; preset <= TrafficLightPlan.PRESET_COUNT; preset++) {
			for (TrafficLightPlan.Axis axis : PLAN_AXES) {
				for (TrafficLightPlan.Function function : PLAN_FUNCTIONS) {
					if (!TrafficLightPlan.hasPhase(preset, axis, function)) {
						continue;
					}
					H10_PLAN_LIGHTS[index] = new TrafficLightH10PlanBlock(litLightDecor(), function, axis, preset);
					H10_PLAN_LIGHT_IDS[index] = h10PlanLightId(preset, function, axis);
					index++;
				}
			}
		}
		int arrowIndex = 0;
		for (int preset = 1; preset <= TrafficLightPlan.PRESET_COUNT; preset++) {
			for (TrafficLightPlan.Axis axis : PLAN_AXES) {
				H10_ARROW_LIGHTS[arrowIndex] = new TrafficLightH10PlanBlock(litLightDecor(),
						TrafficLightPlan.Function.STRAIGHT, axis, preset, true);
				H10_ARROW_IDS[arrowIndex] = h10ArrowLightId(preset, axis);
				arrowIndex++;
			}
		}
	}

	/**
	 * 电车直行灯：三个家族各 10 道（相位 1..5 × 南北/东西）。
	 *
	 * <p>灯面按有轨电车专用信号画：允许通行白色竖条、禁止通行蓝色横条、过渡黄色圆灯，
	 * 与圆圈版、箭头版共用同一张相位表，只是 overlayKind 为
	 * {@link com.mzycab.mzyctransit.block.OverlayKind#TRAM}。</p>
	 */
	public static final Block[] TRAM_LIGHTS = new Block[TrafficLightPlan.PRESET_COUNT * 2];
	public static final String[] TRAM_LIGHT_IDS = new String[TRAM_LIGHTS.length];
	public static final Block[] C5_TRAM_LIGHTS = new Block[TRAM_LIGHTS.length];
	public static final String[] C5_TRAM_IDS = new String[C5_TRAM_LIGHTS.length];
	public static final Block[] H10_TRAM_LIGHTS = new Block[TRAM_LIGHTS.length];
	public static final String[] H10_TRAM_IDS = new String[H10_TRAM_LIGHTS.length];

	static {
		int index = 0;
		for (int preset = 1; preset <= TrafficLightPlan.PRESET_COUNT; preset++) {
			for (TrafficLightPlan.Axis axis : PLAN_AXES) {
				TRAM_LIGHTS[index] = new TrafficLightPlanBlock(litLightDecor(), TrafficLightPlan.Function.STRAIGHT,
						axis, preset, TrafficLightPlan.StraightStyle.TRAM);
				TRAM_LIGHT_IDS[index] = tramLightId(preset, axis);
				C5_TRAM_LIGHTS[index] = new TrafficLightC5PlanBlock(litLightDecor(),
						TrafficLightPlan.Function.STRAIGHT, axis, preset, TrafficLightPlan.StraightStyle.TRAM);
				C5_TRAM_IDS[index] = "traffic_light_c5_" + TRAM_LIGHT_IDS[index].substring("traffic_light_".length());
				H10_TRAM_LIGHTS[index] = new TrafficLightH10PlanBlock(litLightDecor(),
						TrafficLightPlan.Function.STRAIGHT, axis, preset, TrafficLightPlan.StraightStyle.TRAM);
				H10_TRAM_IDS[index] = "traffic_light_h10_" + TRAM_LIGHT_IDS[index].substring("traffic_light_".length());
				index++;
			}
		}
	}

	/**
	 * 人行红绿灯的相位灯：相位 1..5 × 南北/东西，共 10 道。
	 *
	 * <p>功能固定为“直行”——人行相位就是同向直行段的绿灯：直行绿则人行绿（最后 15 秒黄色读秒），
	 * 直行一进黄灯人行立刻转红，红灯 = 直行黄灯 + 直行红灯，且不读秒。</p>
	 */
	public static final Block[] R2_PLAN_LIGHTS = new Block[TrafficLightPlan.PRESET_COUNT * 2];
	public static final String[] R2_PLAN_LIGHT_IDS = new String[R2_PLAN_LIGHTS.length];

	static {
		int index = 0;
		for (int preset = 1; preset <= TrafficLightPlan.PRESET_COUNT; preset++) {
			for (TrafficLightPlan.Axis axis : PLAN_AXES) {
				R2_PLAN_LIGHTS[index] = new TrafficLightR2PlanBlock(litLightDecor(), axis, preset);
				R2_PLAN_LIGHT_IDS[index] = r2PlanLightId(preset, axis);
				index++;
			}
		}
	}

	/**
	 * 人行红绿灯的相位 7（常亮）：人形固定红 / 绿，共 2 道。
	 *
	 * <p>行人灯没有黄灯，所以第 7 页只有“上红 / 下绿”两行。</p>
	 */
	public static final Block R2_STATIC_RED = new TrafficLightR2StaticBlock(litLightDecor(), Display.RED);
	public static final Block R2_STATIC_GREEN = new TrafficLightR2StaticBlock(litLightDecor(), Display.GREEN);

	/** 人行常亮灯：0 红 / 1 绿；其它值返回 {@code null}。 */
	public static Block r2StaticLight(int color) {
		return switch (color) {
			case 0 -> R2_STATIC_RED;
			case 1 -> R2_STATIC_GREEN;
			default -> null;
		};
	}

	// ------------------------------------------------------------ 相位 6：按钮触发相位
	//
	// 车道灯默认常绿、人行灯默认常红；用本模组复制的信号连接器把灯接到原版按钮上，
	// 按下按钮才走一轮时间线（见 Phase6Sequence）。三个外形家族各 12 道灯 + 人行 2 道。

	/** 相位 6 每个外形家族的车道灯数量：4 功能 × 2 方向 + 直行箭头 2 + 直行电车 2。 */
	private static final int PHASE6_FAMILY_COUNT = PLAN_FUNCTIONS.length * PLAN_AXES.length + PLAN_AXES.length * 2;

	public static final Block[] PHASE6_LIGHTS = new Block[PHASE6_FAMILY_COUNT];
	public static final String[] PHASE6_IDS = new String[PHASE6_FAMILY_COUNT];
	public static final Block[] C5_PHASE6_LIGHTS = new Block[PHASE6_FAMILY_COUNT];
	public static final String[] C5_PHASE6_IDS = new String[PHASE6_FAMILY_COUNT];
	public static final Block[] H10_PHASE6_LIGHTS = new Block[PHASE6_FAMILY_COUNT];
	public static final String[] H10_PHASE6_IDS = new String[PHASE6_FAMILY_COUNT];
	public static final Block[] R2_PHASE6_LIGHTS = new Block[PLAN_AXES.length];
	public static final String[] R2_PHASE6_IDS = new String[R2_PHASE6_LIGHTS.length];

	/** 相位 6 车道灯在家族数组里的下标：方向 → 功能，之后是箭头 2 道、电车 2 道。 */
	private static int phase6Index(TrafficLightPlan.Function function, TrafficLightPlan.Axis axis) {
		return axis.ordinal() * PLAN_FUNCTIONS.length + function.ordinal();
	}

	private static int phase6ArrowIndex(TrafficLightPlan.Axis axis) {
		return PLAN_FUNCTIONS.length * PLAN_AXES.length + axis.ordinal();
	}

	private static int phase6TramIndex(TrafficLightPlan.Axis axis) {
		return PLAN_FUNCTIONS.length * PLAN_AXES.length + PLAN_AXES.length + axis.ordinal();
	}

	static {
		for (TrafficLightPlan.Axis axis : PLAN_AXES) {
			for (TrafficLightPlan.Function function : PLAN_FUNCTIONS) {
				int slot = phase6Index(function, axis);
				PHASE6_LIGHTS[slot] = new TrafficLightPhase6Block(litLightDecor(), function, axis,
						TrafficLightPlan.StraightStyle.CIRCLE);
				PHASE6_IDS[slot] = planLightId(6, function, axis);
				C5_PHASE6_LIGHTS[slot] = new TrafficLightPhase6Block(litLightDecor(), function, axis,
						TrafficLightPlan.StraightStyle.CIRCLE, ModelShapes.TRAFFIC_LIGHT_C5);
				C5_PHASE6_IDS[slot] = yellowPlanLightId(6, function, axis);
				H10_PHASE6_LIGHTS[slot] = new TrafficLightH10Phase6Block(litLightDecor(), function, axis,
						TrafficLightPlan.StraightStyle.CIRCLE);
				H10_PHASE6_IDS[slot] = h10PlanLightId(6, function, axis);
			}
			int arrow = phase6ArrowIndex(axis);
			PHASE6_LIGHTS[arrow] = new TrafficLightPhase6Block(litLightDecor(), TrafficLightPlan.Function.STRAIGHT,
					axis, TrafficLightPlan.StraightStyle.ARROW);
			PHASE6_IDS[arrow] = arrowLightId(6, axis);
			C5_PHASE6_LIGHTS[arrow] = new TrafficLightPhase6Block(litLightDecor(),
					TrafficLightPlan.Function.STRAIGHT, axis, TrafficLightPlan.StraightStyle.ARROW,
					ModelShapes.TRAFFIC_LIGHT_C5);
			C5_PHASE6_IDS[arrow] = yellowArrowLightId(6, axis);
			H10_PHASE6_LIGHTS[arrow] = new TrafficLightH10Phase6Block(litLightDecor(),
					TrafficLightPlan.Function.STRAIGHT, axis, TrafficLightPlan.StraightStyle.ARROW);
			H10_PHASE6_IDS[arrow] = h10ArrowLightId(6, axis);

			int tram = phase6TramIndex(axis);
			PHASE6_LIGHTS[tram] = new TrafficLightPhase6Block(litLightDecor(), TrafficLightPlan.Function.STRAIGHT,
					axis, TrafficLightPlan.StraightStyle.TRAM);
			PHASE6_IDS[tram] = tramLightId(6, axis);
			C5_PHASE6_LIGHTS[tram] = new TrafficLightPhase6Block(litLightDecor(),
					TrafficLightPlan.Function.STRAIGHT, axis, TrafficLightPlan.StraightStyle.TRAM,
					ModelShapes.TRAFFIC_LIGHT_C5);
			C5_PHASE6_IDS[tram] = "traffic_light_c5_" + tramLightId(6, axis).substring("traffic_light_".length());
			H10_PHASE6_LIGHTS[tram] = new TrafficLightH10Phase6Block(litLightDecor(),
					TrafficLightPlan.Function.STRAIGHT, axis, TrafficLightPlan.StraightStyle.TRAM);
			H10_PHASE6_IDS[tram] = "traffic_light_h10_" + tramLightId(6, axis).substring("traffic_light_".length());

			R2_PHASE6_LIGHTS[axis.ordinal()] = new TrafficLightR2Phase6Block(litLightDecor(), axis);
			R2_PHASE6_IDS[axis.ordinal()] = r2PlanLightId(6, axis);
		}
	}

	/** 相位 6 的车道灯；没有该组合时返回 {@code null}。 */
	public static Block phase6Light(TrafficLightPlan.Function function, TrafficLightPlan.Axis axis,
			TrafficLightPlan.StraightStyle style, int family) {
		int slot = function == TrafficLightPlan.Function.STRAIGHT && style == TrafficLightPlan.StraightStyle.ARROW
				? phase6ArrowIndex(axis)
				: function == TrafficLightPlan.Function.STRAIGHT && style == TrafficLightPlan.StraightStyle.TRAM
						? phase6TramIndex(axis)
						: phase6Index(function, axis);
		return switch (family) {
			case 1 -> C5_PHASE6_LIGHTS[slot];
			case 2 -> H10_PHASE6_LIGHTS[slot];
			default -> PHASE6_LIGHTS[slot];
		};
	}

	/** 相位 6 的人行红绿灯。 */
	public static Block r2Phase6Light(TrafficLightPlan.Axis axis) {
		return R2_PHASE6_LIGHTS[axis.ordinal()];
	}

	// ------------------------------------------------------------ 16 色混凝土片
	//
	// 薄片造型来自 片.json（x=15..16 整面竖片），16 种颜色一一对应原版混凝土：
	// 模型直接引用原版 <颜色>_concrete 贴图，颜色不可能有偏差；顺序也照原版混凝土来。

	/** 混凝土片颜色表：顺序与原版混凝土一致（白、橙、品红、淡蓝、黄、黄绿、粉红、灰、淡灰、青、紫、蓝、棕、绿、红、黑）。 */
	private static final String[] CONCRETE_SHEET_COLORS = {
			"white", "orange", "magenta", "light_blue", "yellow", "lime", "pink",
			"gray", "light_gray", "cyan", "purple", "blue", "brown", "green", "red", "black" };

	/** 16 色混凝土片。 */
	public static final Block[] CONCRETE_SHEETS = new Block[CONCRETE_SHEET_COLORS.length];
	/** 与 {@link #CONCRETE_SHEETS} 一一对应的注册 id：{@code <颜色>_concrete_sheet}。 */
	public static final String[] CONCRETE_SHEET_IDS = new String[CONCRETE_SHEET_COLORS.length];
	/** 16 色 × 8 种位置的混凝土片边框（隐藏，不进创造标签页；注册物品以便中键选取）。 */
	public static final Block[][] CONCRETE_FRAMES =
			new Block[CONCRETE_SHEET_COLORS.length][ConcreteFrameBlock.Part.values().length];
	/** 与 {@link #CONCRETE_FRAMES} 一一对应的注册 id：{@code <颜色>_concrete_frame_<位置>}。 */
	public static final String[][] CONCRETE_FRAME_IDS =
			new String[CONCRETE_SHEET_COLORS.length][ConcreteFrameBlock.Part.values().length];
	/** 16 色 × 8 种位置的混凝土片粗边框（8px，隐藏，不进创造标签页；注册物品以便中键选取）。 */
	public static final Block[][] CONCRETE_THICK_FRAMES =
			new Block[CONCRETE_SHEET_COLORS.length][ConcreteThickFrameBlock.Part.values().length];
	/** 与 {@link #CONCRETE_THICK_FRAMES} 一一对应的注册 id：{@code <颜色>_concrete_frame_thick_<位置>}。 */
	public static final String[][] CONCRETE_THICK_FRAME_IDS =
			new String[CONCRETE_SHEET_COLORS.length][ConcreteThickFrameBlock.Part.values().length];

	static {
		for (int i = 0; i < CONCRETE_SHEET_COLORS.length; i++) {
			CONCRETE_SHEETS[i] = new ConcreteSheetBlock(concreteSheetDecor(), CONCRETE_SHEET_COLORS[i]);
			CONCRETE_SHEET_IDS[i] = CONCRETE_SHEET_COLORS[i] + "_concrete_sheet";
			for (ConcreteFrameBlock.Part part : ConcreteFrameBlock.Part.values()) {
				CONCRETE_FRAMES[i][part.ordinal()] = new ConcreteFrameBlock(concreteSheetDecor(), part);
				CONCRETE_FRAME_IDS[i][part.ordinal()] =
						CONCRETE_SHEET_COLORS[i] + "_concrete_frame_" + part.id();
			}
			for (ConcreteThickFrameBlock.Part part : ConcreteThickFrameBlock.Part.values()) {
				CONCRETE_THICK_FRAMES[i][part.ordinal()] =
						new ConcreteThickFrameBlock(concreteSheetDecor(), part);
				CONCRETE_THICK_FRAME_IDS[i][part.ordinal()] =
						CONCRETE_SHEET_COLORS[i] + "_concrete_frame_thick_" + part.id();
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
	/** 人行红绿灯的直查表（相位 × 方向）。 */
	private static final Block[][] R2_PLAN_LOOKUP;
	/** 黄色红绿灯的同构直查表。 */
	private static final Block[][][] YELLOW_PLAN_LOOKUP;
	private static final Block[][] YELLOW_ARROW_LOOKUP;
	/** 横向红绿灯的同构直查表。 */
	private static final Block[][][] H10_PLAN_LOOKUP;
	private static final Block[][] H10_ARROW_LOOKUP;
	/** 电车直行灯的同构直查表（三个家族各一张）。 */
	private static final Block[][] TRAM_LOOKUP;
	private static final Block[][] C5_TRAM_LOOKUP;
	private static final Block[][] H10_TRAM_LOOKUP;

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

		// 黄色红绿灯：与竖向红绿灯同一套索引规则，只是方块换成 c5 家族
		Block[][][] yellowLookup = new Block[TrafficLightPlan.PRESET_COUNT][functions.length][axes.length];
		int yellowIndex = 0;
		for (int preset = 1; preset <= TrafficLightPlan.PRESET_COUNT; preset++) {
			for (TrafficLightPlan.Axis axis : axes) {
				for (TrafficLightPlan.Function function : functions) {
					if (TrafficLightPlan.hasPhase(preset, axis, function)) {
						yellowLookup[preset - 1][function.ordinal()][axis.ordinal()] = YELLOW_PLAN_LIGHTS[yellowIndex];
					}
					yellowIndex++;
				}
			}
		}
		YELLOW_PLAN_LOOKUP = yellowLookup;

		Block[][] yellowArrowLookup = new Block[TrafficLightPlan.PRESET_COUNT][axes.length];
		for (int preset = 1; preset <= TrafficLightPlan.PRESET_COUNT; preset++) {
			for (TrafficLightPlan.Axis axis : axes) {
				yellowArrowLookup[preset - 1][axis.ordinal()] =
						YELLOW_ARROW_LIGHTS[(preset - 1) * axes.length + axis.ordinal()];
			}
		}
		YELLOW_ARROW_LOOKUP = yellowArrowLookup;

		// 横向红绿灯：同一套索引规则，方块换成 h10 家族
		Block[][][] h10Lookup = new Block[TrafficLightPlan.PRESET_COUNT][functions.length][axes.length];
		int h10Index = 0;
		for (int preset = 1; preset <= TrafficLightPlan.PRESET_COUNT; preset++) {
			for (TrafficLightPlan.Axis axis : axes) {
				for (TrafficLightPlan.Function function : functions) {
					if (TrafficLightPlan.hasPhase(preset, axis, function)) {
						h10Lookup[preset - 1][function.ordinal()][axis.ordinal()] = H10_PLAN_LIGHTS[h10Index];
					}
					h10Index++;
				}
			}
		}
		H10_PLAN_LOOKUP = h10Lookup;

		Block[][] h10ArrowLookup = new Block[TrafficLightPlan.PRESET_COUNT][axes.length];
		for (int preset = 1; preset <= TrafficLightPlan.PRESET_COUNT; preset++) {
			for (TrafficLightPlan.Axis axis : axes) {
				h10ArrowLookup[preset - 1][axis.ordinal()] =
						H10_ARROW_LIGHTS[(preset - 1) * axes.length + axis.ordinal()];
			}
		}
		H10_ARROW_LOOKUP = h10ArrowLookup;

		Block[][] tramLookup = new Block[TrafficLightPlan.PRESET_COUNT][axes.length];
		Block[][] c5TramLookup = new Block[TrafficLightPlan.PRESET_COUNT][axes.length];
		Block[][] h10TramLookup = new Block[TrafficLightPlan.PRESET_COUNT][axes.length];
		for (int preset = 1; preset <= TrafficLightPlan.PRESET_COUNT; preset++) {
			for (TrafficLightPlan.Axis axis : axes) {
				int slot = (preset - 1) * axes.length + axis.ordinal();
				tramLookup[preset - 1][axis.ordinal()] = TRAM_LIGHTS[slot];
				c5TramLookup[preset - 1][axis.ordinal()] = C5_TRAM_LIGHTS[slot];
				h10TramLookup[preset - 1][axis.ordinal()] = H10_TRAM_LIGHTS[slot];
			}
		}
		TRAM_LOOKUP = tramLookup;
		C5_TRAM_LOOKUP = c5TramLookup;
		H10_TRAM_LOOKUP = h10TramLookup;

		// 人行红绿灯：只有 (相位, 方向) 两轴
		Block[][] r2Lookup = new Block[TrafficLightPlan.PRESET_COUNT][axes.length];
		for (int preset = 1; preset <= TrafficLightPlan.PRESET_COUNT; preset++) {
			for (TrafficLightPlan.Axis axis : axes) {
				r2Lookup[preset - 1][axis.ordinal()] = R2_PLAN_LIGHTS[(preset - 1) * axes.length + axis.ordinal()];
			}
		}
		R2_PLAN_LOOKUP = r2Lookup;
	}

	// ------------------------------------------------------------ 常亮红绿灯
	//
	// 界面第 7 页的选项：灯面固定的红 / 黄 / 绿，不循环、不读秒、不闪。	// 6 种灯型 × 3 种颜色，三个外形家族（竖向 / 黄色 / 横向）各一套，共 54 个方块，
	// 只能由配置界面替换得到，没有物品。

	/** 界面第 6 页：按钮触发相位（相位 6）。 */
	public static final int PAGE_BUTTON = 6;
	/** 界面第 7 页：常亮红绿灯。 */
	public static final int PAGE_STATIC = 7;

	/** 常亮灯型数量：左转、圆圈直行、箭头直行、电车直行、右转、掉头。 */
	public static final int STATIC_VARIANT_COUNT = 6;	/** 常亮颜色数量：0 红 / 1 黄 / 2 绿（与界面第 7 页的上 / 中 / 下三排一一对应）。 */
	public static final int STATIC_COLOR_COUNT = 3;

	private static final TrafficLightPlan.Function[] STATIC_FUNCTIONS = {
			TrafficLightPlan.Function.LEFT,
			TrafficLightPlan.Function.STRAIGHT,
			TrafficLightPlan.Function.STRAIGHT,
			TrafficLightPlan.Function.STRAIGHT,
			TrafficLightPlan.Function.RIGHT,
			TrafficLightPlan.Function.UTURN };

	private static final TrafficLightPlan.StraightStyle[] STATIC_STYLES = {
			TrafficLightPlan.StraightStyle.CIRCLE,
			TrafficLightPlan.StraightStyle.ARROW,
			TrafficLightPlan.StraightStyle.CIRCLE,
			TrafficLightPlan.StraightStyle.TRAM,
			TrafficLightPlan.StraightStyle.CIRCLE,
			TrafficLightPlan.StraightStyle.CIRCLE };

	private static final String[] STATIC_VARIANT_IDS = {
			"left", "straight_arrow", "straight", "straight_tram", "right", "uturn" };

	private static final String[] STATIC_COLOR_IDS = { "red", "yellow", "green" };

	private static final Display[] STATIC_COLORS = { Display.RED, Display.YELLOW, Display.GREEN };

	public static final Block[][] STATIC_LIGHTS = new Block[STATIC_VARIANT_COUNT][STATIC_COLOR_COUNT];
	public static final Block[][] C5_STATIC_LIGHTS = new Block[STATIC_VARIANT_COUNT][STATIC_COLOR_COUNT];
	public static final Block[][] H10_STATIC_LIGHTS = new Block[STATIC_VARIANT_COUNT][STATIC_COLOR_COUNT];
	public static final String[][] STATIC_LIGHT_IDS = new String[STATIC_VARIANT_COUNT][STATIC_COLOR_COUNT];
	public static final String[][] C5_STATIC_LIGHT_IDS = new String[STATIC_VARIANT_COUNT][STATIC_COLOR_COUNT];
	public static final String[][] H10_STATIC_LIGHT_IDS = new String[STATIC_VARIANT_COUNT][STATIC_COLOR_COUNT];

	static {
		for (int variant = 0; variant < STATIC_VARIANT_COUNT; variant++) {
			for (int color = 0; color < STATIC_COLOR_COUNT; color++) {
				TrafficLightPlan.Function function = STATIC_FUNCTIONS[variant];
				TrafficLightPlan.StraightStyle style = STATIC_STYLES[variant];
				Display fixed = STATIC_COLORS[color];
				String suffix = STATIC_VARIANT_IDS[variant] + "_" + STATIC_COLOR_IDS[color];
				STATIC_LIGHTS[variant][color] = new TrafficLightStaticBlock(litLightDecor(), function, style, fixed);
				STATIC_LIGHT_IDS[variant][color] = "traffic_light_static_" + suffix;
				C5_STATIC_LIGHTS[variant][color] = new TrafficLightStaticBlock(litLightDecor(), function, style, fixed,
						ModelShapes.TRAFFIC_LIGHT_C5);
				C5_STATIC_LIGHT_IDS[variant][color] = "traffic_light_c5_static_" + suffix;
				H10_STATIC_LIGHTS[variant][color] = new TrafficLightH10StaticBlock(litLightDecor(), function, style,
						fixed);
				H10_STATIC_LIGHT_IDS[variant][color] = "traffic_light_h10_static_" + suffix;
			}
		}
	}

	/** 竖向（c3）常亮灯；越界返回 {@code null}。 */
	public static Block staticLight(int variant, int color) {
		return validStatic(variant, color) ? STATIC_LIGHTS[variant][color] : null;
	}

	/** 黄色（c5）常亮灯；越界返回 {@code null}。 */
	public static Block c5StaticLight(int variant, int color) {
		return validStatic(variant, color) ? C5_STATIC_LIGHTS[variant][color] : null;
	}

	/** 横向（h10）常亮灯；越界返回 {@code null}。 */
	public static Block h10StaticLight(int variant, int color) {
		return validStatic(variant, color) ? H10_STATIC_LIGHTS[variant][color] : null;
	}

	private static boolean validStatic(int variant, int color) {
		return variant >= 0 && variant < STATIC_VARIANT_COUNT && color >= 0 && color < STATIC_COLOR_COUNT;
	}

	/**
	 * 界面第 7 页的“直行”一列跟着右上角的样式按钮走（圆圈 / 箭头 / 电车），
	 * 这里按 (功能, 样式) 找回对应的灯型序号；查不到返回 -1。
	 */
	public static int staticVariant(TrafficLightPlan.Function function, TrafficLightPlan.StraightStyle style) {
		for (int variant = 0; variant < STATIC_VARIANT_COUNT; variant++) {
			if (STATIC_FUNCTIONS[variant] == function && STATIC_STYLES[variant] == style) {
				return variant;
			}
		}
		return -1;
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

	/** 同 {@link #planLight}，但取黄色红绿灯（c5）家族；该组合没有注册时返回 {@code null}。 */
	public static Block yellowPlanLight(int preset, TrafficLightPlan.Function function, TrafficLightPlan.Axis axis,
			boolean arrowStraight) {
		if (preset < 1 || preset > TrafficLightPlan.PRESET_COUNT) {
			return null;
		}
		if (function == TrafficLightPlan.Function.STRAIGHT && arrowStraight) {
			return YELLOW_ARROW_LOOKUP[preset - 1][axis.ordinal()];
		}
		return YELLOW_PLAN_LOOKUP[preset - 1][function.ordinal()][axis.ordinal()];
	}

	/** 同 {@link #planLight}，但取横向红绿灯（h10）家族；该组合没有注册时返回 {@code null}。 */
	public static Block h10PlanLight(int preset, TrafficLightPlan.Function function, TrafficLightPlan.Axis axis,
			boolean arrowStraight) {
		if (preset < 1 || preset > TrafficLightPlan.PRESET_COUNT) {
			return null;
		}
		if (function == TrafficLightPlan.Function.STRAIGHT && arrowStraight) {
			return H10_ARROW_LOOKUP[preset - 1][axis.ordinal()];
		}
		return H10_PLAN_LOOKUP[preset - 1][function.ordinal()][axis.ordinal()];
	}

	/** 同 {@link #planLight}，但直行按三态样式取（圆圈 / 箭头 / 电车竖条）。 */
	public static Block planLight(int preset, TrafficLightPlan.Function function, TrafficLightPlan.Axis axis,
			TrafficLightPlan.StraightStyle style) {
		if (preset < 1 || preset > TrafficLightPlan.PRESET_COUNT) {
			return null;
		}
		if (function == TrafficLightPlan.Function.STRAIGHT && style == TrafficLightPlan.StraightStyle.TRAM) {
			return TRAM_LOOKUP[preset - 1][axis.ordinal()];
		}
		return planLight(preset, function, axis, style == TrafficLightPlan.StraightStyle.ARROW);
	}

	/** 黄色红绿灯家族的同构版本。 */
	public static Block yellowPlanLight(int preset, TrafficLightPlan.Function function, TrafficLightPlan.Axis axis,
			TrafficLightPlan.StraightStyle style) {
		if (preset < 1 || preset > TrafficLightPlan.PRESET_COUNT) {
			return null;
		}
		if (function == TrafficLightPlan.Function.STRAIGHT && style == TrafficLightPlan.StraightStyle.TRAM) {
			return C5_TRAM_LOOKUP[preset - 1][axis.ordinal()];
		}
		return yellowPlanLight(preset, function, axis, style == TrafficLightPlan.StraightStyle.ARROW);
	}

	/** 横向红绿灯家族的同构版本。 */
	public static Block h10PlanLight(int preset, TrafficLightPlan.Function function, TrafficLightPlan.Axis axis,
			TrafficLightPlan.StraightStyle style) {
		if (preset < 1 || preset > TrafficLightPlan.PRESET_COUNT) {
			return null;
		}
		if (function == TrafficLightPlan.Function.STRAIGHT && style == TrafficLightPlan.StraightStyle.TRAM) {
			return H10_TRAM_LOOKUP[preset - 1][axis.ordinal()];
		}
		return h10PlanLight(preset, function, axis, style == TrafficLightPlan.StraightStyle.ARROW);
	}

	/**
	 * 人行红绿灯：只有 (相位, 方向)，功能固定直行；越界返回 {@code null}。
	 *
	 * <p>界面里人行灯只显示「直行」一个按钮，服务端替换时也走这里，忽略功能参数。</p>
	 */
	public static Block r2PlanLight(int preset, TrafficLightPlan.Axis axis) {
		if (preset < 1 || preset > TrafficLightPlan.PRESET_COUNT) {
			return null;
		}
		return R2_PLAN_LOOKUP[preset - 1][axis.ordinal()];
	}

	/** 注册 id 与物品名同序：相位 → 功能 → 方向。 */
	private static String planLightId(int preset, TrafficLightPlan.Function function, TrafficLightPlan.Axis axis) {
		return "traffic_light_p" + preset + "_" + function.id() + "_" + axis.id();
	}

	/** 箭头版直行的注册 id：紧跟在同名圆形版后面加 _arrow。 */
	private static String arrowLightId(int preset, TrafficLightPlan.Axis axis) {
		return "traffic_light_p" + preset + "_straight_" + axis.id() + "_arrow";
	}

	/** 黄色红绿灯的注册 id：与竖向红绿灯同序，前缀换成 c5（资源文件按这个规则生成）。 */
	private static String yellowPlanLightId(int preset, TrafficLightPlan.Function function,
			TrafficLightPlan.Axis axis) {
		return "traffic_light_c5_p" + preset + "_" + function.id() + "_" + axis.id();
	}

	private static String yellowArrowLightId(int preset, TrafficLightPlan.Axis axis) {
		return "traffic_light_c5_p" + preset + "_straight_" + axis.id() + "_arrow";
	}

	/** 横向红绿灯的注册 id：与竖向红绿灯同序，前缀换成 h10（资源文件按这个规则生成）。 */
	private static String h10PlanLightId(int preset, TrafficLightPlan.Function function,
			TrafficLightPlan.Axis axis) {
		return "traffic_light_h10_p" + preset + "_" + function.id() + "_" + axis.id();
	}

	private static String h10ArrowLightId(int preset, TrafficLightPlan.Axis axis) {
		return "traffic_light_h10_p" + preset + "_straight_" + axis.id() + "_arrow";
	}

	/** 人行红绿灯的注册 id：相位 × 方向，功能固定直行。 */
	private static String r2PlanLightId(int preset, TrafficLightPlan.Axis axis) {
		return "traffic_light_r2_p" + preset + "_" + axis.id();
	}

	/** 电车直行灯的注册 id：紧跟在同名圆形版后面加 _tram（资源文件按这个规则生成）。 */
	private static String tramLightId(int preset, TrafficLightPlan.Axis axis) {
		return "traffic_light_p" + preset + "_straight_" + axis.id() + "_tram";
	}

	/** 所有需要挂显示承载实体的灯：相位 1..6 的动态灯 + 相位 7 的常亮灯。 */
	private static Block[] allPlanLights() {
		int staticCount = STATIC_VARIANT_COUNT * STATIC_COLOR_COUNT;
		Block[] all = new Block[PLAN_LIGHTS.length + STRAIGHT_ARROW_LIGHTS.length + TRAM_LIGHTS.length
				+ YELLOW_PLAN_LIGHTS.length + YELLOW_ARROW_LIGHTS.length + C5_TRAM_LIGHTS.length
				+ H10_PLAN_LIGHTS.length + H10_ARROW_LIGHTS.length + H10_TRAM_LIGHTS.length
				+ R2_PLAN_LIGHTS.length + staticCount * 3 + 2
				+ PHASE6_LIGHTS.length * 3 + R2_PHASE6_LIGHTS.length];
		int at = 0;
		System.arraycopy(PLAN_LIGHTS, 0, all, at, PLAN_LIGHTS.length);
		at += PLAN_LIGHTS.length;
		System.arraycopy(STRAIGHT_ARROW_LIGHTS, 0, all, at, STRAIGHT_ARROW_LIGHTS.length);
		at += STRAIGHT_ARROW_LIGHTS.length;
		System.arraycopy(TRAM_LIGHTS, 0, all, at, TRAM_LIGHTS.length);
		at += TRAM_LIGHTS.length;
		System.arraycopy(YELLOW_PLAN_LIGHTS, 0, all, at, YELLOW_PLAN_LIGHTS.length);
		at += YELLOW_PLAN_LIGHTS.length;
		System.arraycopy(YELLOW_ARROW_LIGHTS, 0, all, at, YELLOW_ARROW_LIGHTS.length);
		at += YELLOW_ARROW_LIGHTS.length;
		System.arraycopy(C5_TRAM_LIGHTS, 0, all, at, C5_TRAM_LIGHTS.length);
		at += C5_TRAM_LIGHTS.length;
		System.arraycopy(H10_PLAN_LIGHTS, 0, all, at, H10_PLAN_LIGHTS.length);
		at += H10_PLAN_LIGHTS.length;
		System.arraycopy(H10_ARROW_LIGHTS, 0, all, at, H10_ARROW_LIGHTS.length);
		at += H10_ARROW_LIGHTS.length;
		System.arraycopy(H10_TRAM_LIGHTS, 0, all, at, H10_TRAM_LIGHTS.length);
		at += H10_TRAM_LIGHTS.length;
		System.arraycopy(R2_PLAN_LIGHTS, 0, all, at, R2_PLAN_LIGHTS.length);
		at += R2_PLAN_LIGHTS.length;
		// 相位 6：同样是“实时换 overlay”的灯，必须有显示承载实体
		System.arraycopy(PHASE6_LIGHTS, 0, all, at, PHASE6_LIGHTS.length);
		at += PHASE6_LIGHTS.length;
		System.arraycopy(C5_PHASE6_LIGHTS, 0, all, at, C5_PHASE6_LIGHTS.length);
		at += C5_PHASE6_LIGHTS.length;
		System.arraycopy(H10_PHASE6_LIGHTS, 0, all, at, H10_PHASE6_LIGHTS.length);
		at += H10_PHASE6_LIGHTS.length;
		System.arraycopy(R2_PHASE6_LIGHTS, 0, all, at, R2_PHASE6_LIGHTS.length);
		at += R2_PHASE6_LIGHTS.length;
		// 相位 7 的常亮灯同样要有显示承载实体，否则只画外壳、灯镜与箭头全都不出现
		for (int variant = 0; variant < STATIC_VARIANT_COUNT; variant++) {
			for (int color = 0; color < STATIC_COLOR_COUNT; color++) {
				all[at++] = STATIC_LIGHTS[variant][color];
				all[at++] = C5_STATIC_LIGHTS[variant][color];
				all[at++] = H10_STATIC_LIGHTS[variant][color];
			}
		}
		all[at++] = R2_STATIC_RED;
		all[at] = R2_STATIC_GREEN;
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

	/**
	 * 人行红绿灯的显示层索引方块：同样不放置，只让 红灯人形 / 绿灯人形 / 黄色读秒
	 * 的薄片模型在资源加载阶段被烘焙出来。
	 */
	public static final Block TRAFFIC_LIGHT_R2_DISPLAY = new TrafficLightR2DisplayBlock(BlockBehaviour.Properties.of()
			.mapColor(MapColor.METAL)
			.strength(1.5F, 6.0F)
			.noOcclusion()
			.noTerrainParticles()
			.sound(SoundType.METAL));

	/** 全部动态红绿灯共用的一种显示承载实体类型（无数据、无刻更新）。 */
	public static final BlockEntityType<TrafficLightDisplayBlockEntity> TRAFFIC_LIGHT_DISPLAY_BE =
			FabricBlockEntityTypeBuilder.create(TrafficLightDisplayBlockEntity::new, allPlanLights()).build();

	/**
	 * 上海式「右转控制」牌：单独一件物品。放在竖直红绿灯右侧那一格，牌面贴着灯头左外缘拼成一体，
	 * 模型坐标已 +16，所以画面和“并进灯头模型”时完全一致。
	 */
	public static final Block RIGHT_TURN_CONTROL_SIGN = new RightTurnControlSignBlock(lightDecor());

	/**
	 * 右转控制牌文字层的索引方块：不放置、不进创造栏，只让白字薄片模型在资源加载阶段被烘焙出来，
	 * 供 {@code RightTurnControlSignRenderer} 按朝向取用（与红绿灯灯面同一套自发光管线）。
	 */
	public static final Block RIGHT_TURN_CONTROL_GLOW = new SignGlowBlock(BlockBehaviour.Properties.of()
			.mapColor(MapColor.METAL)
			.strength(1.5F, 6.0F)
			.noOcclusion()
			.noTerrainParticles()
			.sound(SoundType.METAL));

	/**
	 * 横向「右转控制」牌：挂在横向红绿灯（h10）下方那一格，牌面宽 28（与灯头同宽）、高 6.4、
	 * 顶端贴住灯头底边，模型坐标已 y +16，所以画面和“并进灯头模型”完全一致。
	 */
	public static final Block RIGHT_TURN_CONTROL_WIDE = new RightTurnControlWideSignBlock(lightDecor());

	/** 横向牌的文字层索引方块，做法与竖牌完全相同。 */
	public static final Block RIGHT_TURN_CONTROL_GLOW_WIDE = new SignGlowBlock(BlockBehaviour.Properties.of()
			.mapColor(MapColor.METAL)
			.strength(1.5F, 6.0F)
			.noOcclusion()
			.noTerrainParticles()
			.sound(SoundType.METAL));

	/** 竖牌与横牌共用一个承载实体类型（无数据、无刻更新，只挂渲染器）。 */
	public static final BlockEntityType<RightTurnControlSignBlockEntity> RIGHT_TURN_CONTROL_SIGN_BE =
			FabricBlockEntityTypeBuilder.create(RightTurnControlSignBlockEntity::new,
					RIGHT_TURN_CONTROL_SIGN, RIGHT_TURN_CONTROL_WIDE).build();

	/**
	 * 早期的标签图标标志物：标签图标已改用竖直红绿灯，这里只保留物品注册，
	 * 避免已经存在的注册名消失；它不进入任何标签，正常玩法里拿不到。
	 */
	public static final Item LOGO = new Item(new Item.Properties());

	/**
	 * 全能红绿灯界面的打开器，由客户端初始化时注入（{@code MzycTransitClient}）。
	 * 方块类在主源码集里，不能直接引用客户端类，因此用这个钩子转一手；
	 * 专用服务端上该字段为 null，右键不做任何反馈。
	 */
	public static java.util.function.Function<BlockPos, Boolean> UNIVERSAL_SCREEN_OPENER;

	/**
	 * 自定义相位板界面的打开器，同样由客户端初始化注入；专用服务端上为 null。
	 */
	public static java.util.function.Function<BlockPos, Boolean> CUSTOM_PHASE_SCREEN_OPENER;

	/**
	 * 人行绿灯时长界面的打开器（红绿灯刷子右键手动按钮），同样由客户端初始化注入；专用服务端上为 null。
	 */
	public static java.util.function.Function<BlockPos, Boolean> PHASE6_SCREEN_OPENER;

	/**
	 * 屏蔽红绿灯界面的打开器（石斧右键运作中的红绿灯），由客户端初始化注入；专用服务端上为 null。
	 */
	public static java.util.function.Function<BlockPos, Boolean> BAN_LIGHT_SCREEN_OPENER;

	/**
	 * 图片 / 视频功能的客户端钩子（主源码集不能直接引用客户端类，由 MzycTransitClient 注入）：
	 * 右键混凝土片时的贴图 / 删除动作、打开内置选图界面、读取当前选中的媒体 id。专用服务端上为 null。
	 */
	public static java.util.function.Function<BlockPos, Boolean> PICTURE_PASTE_ACTION;
	public static java.util.function.Function<BlockPos, Boolean> PICTURE_ERASE_ACTION;
	public static Runnable PICTURE_LIBRARY_OPENER;
	public static java.util.function.Supplier<String> PICTURE_SELECTED_GETTER;

	/**
	 * 屏蔽通道：客户端发 (位置, 屏蔽掩码)，服务端校验目标确实是运作中的红绿灯、玩家在附近，
	 * 再把掩码写进方块实体。掩码是绝对值，不是切换位，重复发包也不会翻来覆去。
	 */
	public static final ResourceLocation BAN_LIGHT_CHANNEL = id("ban_light");

	/**
	 * 初始时间偏移通道：客户端发 (位置, 偏移秒数)，服务端校验目标确实是运作中的红绿灯、玩家在附近，
	 * 再把偏移写进方块实体。秒数是绝对值，重复发包也不会累加。
	 */
	public static final ResourceLocation LIGHT_OFFSET_CHANNEL = id("light_offset");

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
		com.mzycab.mzyctransit.mtr.StopBindingServer.init();
		// 避让区间：节点 1 → 灯 a…z → 节点 2 的链、时序与同步
		com.mzycab.mzyctransit.mtr.AvoidServer.init();
		// 相位 6：按钮分组、按下触发、人行绿灯时长与同步
		com.mzycab.mzyctransit.phase6.Phase6Server.init();
		com.mzycab.mzyctransit.traffic.CustomPhaseNetworking.init();
		// 图片 / 视频粘贴：内置图库 + 墙面记录同步（只传媒体 id，不传文件）
		com.mzycab.mzyctransit.picture.PictureNetworking.init();
		register("bd_pole_1", BD_POLE_1);
		register("bd_pole_2", BD_POLE_2);
		register("bd_pole_3", BD_POLE_3);
		register("bd_pole_5", BD_POLE_5);
		register("bd_pole_7", BD_POLE_7);
		register("bd_pole_9", BD_POLE_9);
		register("bd_pole_20", BD_POLE_20);
		register("bd_pole_21", BD_POLE_21);
		register("bd_pole_2_base", BD_POLE_2_BASE);
		register("bd_pole_2_slab", BD_POLE_2_SLAB);
		register("white_pole_4c", WHITE_POLE_4C);
		register("manual_button", MANUAL_BUTTON);
		register("manual_button_pole_thick", MANUAL_BUTTON_POLE_THICK);
		register("manual_button_pole_thin", MANUAL_BUTTON_POLE_THIN);
		register("traffic_light_c3_all", TRAFFIC_LIGHT_C3_STATIC);
		register("traffic_light_c5", TRAFFIC_LIGHT_C5);
		register("traffic_light_h10", TRAFFIC_LIGHT_H10);
		register("traffic_light_r2", TRAFFIC_LIGHT_R2);
		Registry.register(BuiltInRegistries.ITEM, id("custom_phase_board"), CUSTOM_PHASE_BOARD);
		// 红绿灯区间创建器 / 删除器（白色一套）：负责「节点 ↔ 红绿灯」的绑定
		com.mzycab.mzyctransit.mtr.CopiedSignalItems.register();
		// 避让区间创建器 / 移除器：独立物品，不吃 MTR 的类
		com.mzycab.mzyctransit.mtr.AvoidZoneItems.register();
		for (int i = 0; i < PLAN_LIGHTS.length; i++) {
			register(PLAN_LIGHT_IDS[i], PLAN_LIGHTS[i]);
		}
		for (int i = 0; i < STRAIGHT_ARROW_LIGHTS.length; i++) {
			register(STRAIGHT_ARROW_IDS[i], STRAIGHT_ARROW_LIGHTS[i]);
		}
		for (int i = 0; i < YELLOW_PLAN_LIGHTS.length; i++) {
			register(YELLOW_PLAN_LIGHT_IDS[i], YELLOW_PLAN_LIGHTS[i]);
		}
		for (int i = 0; i < YELLOW_ARROW_LIGHTS.length; i++) {
			register(YELLOW_ARROW_IDS[i], YELLOW_ARROW_LIGHTS[i]);
		}
		for (int i = 0; i < H10_PLAN_LIGHTS.length; i++) {
			register(H10_PLAN_LIGHT_IDS[i], H10_PLAN_LIGHTS[i]);
		}
		for (int i = 0; i < H10_ARROW_LIGHTS.length; i++) {
			register(H10_ARROW_IDS[i], H10_ARROW_LIGHTS[i]);
		}
		for (int i = 0; i < TRAM_LIGHTS.length; i++) {
			register(TRAM_LIGHT_IDS[i], TRAM_LIGHTS[i]);
			register(C5_TRAM_IDS[i], C5_TRAM_LIGHTS[i]);
			register(H10_TRAM_IDS[i], H10_TRAM_LIGHTS[i]);
		}
		for (int i = 0; i < R2_PLAN_LIGHTS.length; i++) {
			register(R2_PLAN_LIGHT_IDS[i], R2_PLAN_LIGHTS[i]);
		}
		// 相位 6（按钮触发）：三个外形家族各 12 道车道灯 + 人行 2 道
		for (int i = 0; i < PHASE6_LIGHTS.length; i++) {
			register(PHASE6_IDS[i], PHASE6_LIGHTS[i]);
			register(C5_PHASE6_IDS[i], C5_PHASE6_LIGHTS[i]);
			register(H10_PHASE6_IDS[i], H10_PHASE6_LIGHTS[i]);
		}
		for (int i = 0; i < R2_PHASE6_LIGHTS.length; i++) {
			register(R2_PHASE6_IDS[i], R2_PHASE6_LIGHTS[i]);
		}
		Registry.register(BuiltInRegistries.ITEM, id("traffic_light_brush"), TRAFFIC_LIGHT_BRUSH);
		// 16 色混凝土片与它们的边框：模型引用原版对应颜色的混凝土贴图，注册顺序即原版混凝土顺序。
		// 边框方块只注册（供生成器放置与中键选取），不加入创造标签页。
		Registry.register(BuiltInRegistries.ITEM, id("concrete_frame_generator"), CONCRETE_FRAME_GENERATOR);
		Registry.register(BuiltInRegistries.ITEM, id("concrete_frame_thick_generator"), CONCRETE_FRAME_THICK_GENERATOR);
		Registry.register(BuiltInRegistries.ITEM, id("picture_paster"), PICTURE_PASTER);
		Registry.register(BuiltInRegistries.ITEM, id("picture_eraser"), PICTURE_ERASER);
		for (int i = 0; i < CONCRETE_SHEETS.length; i++) {
			register(CONCRETE_SHEET_IDS[i], CONCRETE_SHEETS[i]);
			for (int part = 0; part < CONCRETE_FRAMES[i].length; part++) {
				register(CONCRETE_FRAME_IDS[i][part], CONCRETE_FRAMES[i][part]);
				register(CONCRETE_THICK_FRAME_IDS[i][part], CONCRETE_THICK_FRAMES[i][part]);
			}
		}
		// 常亮红绿灯（相位 7）：方块与物品一起注册，物品栏里与相位 1..5 排在一起
		register("traffic_light_r2_static_red", R2_STATIC_RED);
		register("traffic_light_r2_static_green", R2_STATIC_GREEN);
		for (int variant = 0; variant < STATIC_VARIANT_COUNT; variant++) {
			for (int color = 0; color < STATIC_COLOR_COUNT; color++) {
				register(STATIC_LIGHT_IDS[variant][color], STATIC_LIGHTS[variant][color]);
				register(C5_STATIC_LIGHT_IDS[variant][color], C5_STATIC_LIGHTS[variant][color]);
				register(H10_STATIC_LIGHT_IDS[variant][color], H10_STATIC_LIGHTS[variant][color]);
			}
		}

		// 显示部件索引方块与全部动态灯的显示承载实体（无物品、不进创造栏）
		Registry.register(BuiltInRegistries.BLOCK, id("traffic_light_display"), TRAFFIC_LIGHT_DISPLAY);
		Registry.register(BuiltInRegistries.BLOCK, id("traffic_light_r2_display"), TRAFFIC_LIGHT_R2_DISPLAY);
		Registry.register(BuiltInRegistries.BLOCK, id("right_turn_control_glow"), RIGHT_TURN_CONTROL_GLOW);
		Registry.register(BuiltInRegistries.BLOCK, id("right_turn_control_wide_glow"), RIGHT_TURN_CONTROL_GLOW_WIDE);
		register("right_turn_control_sign", RIGHT_TURN_CONTROL_SIGN);
		register("right_turn_control_wide_sign", RIGHT_TURN_CONTROL_WIDE);
		Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, id("right_turn_control_sign"), RIGHT_TURN_CONTROL_SIGN_BE);
		Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, id("traffic_light_display"), TRAFFIC_LIGHT_DISPLAY_BE);

		// 老存档兼容：升级前放下的红绿灯没有方块实体（灯镜与数字过去由方块模型画），
		// 区块加载时补建，随后随区块数据正常同步到客户端（只筛真正含红绿灯的分段，可重复执行）。
		ServerChunkEvents.CHUNK_LOAD.register(TrafficLightDisplayBlockEntity::ensureDisplayEntities);
		ServerPlayNetworking.registerGlobalReceiver(REPLACE_LIGHT_CHANNEL, MzycTransit::onReplaceLight);
		ServerPlayNetworking.registerGlobalReceiver(BAN_LIGHT_CHANNEL, MzycTransit::onBanLight);
		ServerPlayNetworking.registerGlobalReceiver(LIGHT_OFFSET_CHANNEL, MzycTransit::onLightOffset);
		Registry.register(BuiltInRegistries.ITEM, id("logo"), LOGO);

		CreativeModeTab tab = FabricItemGroup.builder()
				.icon(() -> new ItemStack(TRAFFIC_LIGHT_C3_STATIC.asItem()))
				.title(Component.translatable("itemGroup.mzyctransit"))
				.build();
		Registry.register(BuiltInRegistries.CREATIVE_MODE_TAB, TAB_KEY, tab);

		ItemGroupEvents.modifyEntriesEvent(TAB_KEY)
				.register(entries -> {
					// 竖向红绿灯第一、黄色红绿灯第二、横线红绿灯第三、人行红绿灯第四
					entries.accept(TRAFFIC_LIGHT_C3_STATIC.asItem());
					entries.accept(TRAFFIC_LIGHT_C5.asItem());
					entries.accept(TRAFFIC_LIGHT_H10.asItem());
					entries.accept(TRAFFIC_LIGHT_R2.asItem());
					entries.accept(RIGHT_TURN_CONTROL_SIGN.asItem());
					entries.accept(RIGHT_TURN_CONTROL_WIDE.asItem());
					entries.accept(CUSTOM_PHASE_BOARD);
					entries.accept(TRAFFIC_LIGHT_BRUSH);
					// 杆件区顺序：细竖杆 / 粗竖杆 / 细横杆 / 粗横杆 / 细竖杆底座 / 细竖杆半砖底座 /
					// 粗竖杆底座 / 粗竖杆半砖底座 / 细横杆连接处 / 粗横杆连接处，弯杆放这一组最后
					entries.accept(BD_POLE_2.asItem());
					entries.accept(BD_POLE_1.asItem());
					entries.accept(BD_POLE_5.asItem());
					entries.accept(WHITE_POLE_4C.asItem());
					entries.accept(BD_POLE_2_BASE.asItem());
					entries.accept(BD_POLE_2_SLAB.asItem());
					entries.accept(BD_POLE_20.asItem());
					entries.accept(BD_POLE_21.asItem());
					entries.accept(BD_POLE_7.asItem());
					entries.accept(BD_POLE_9.asItem());
					entries.accept(BD_POLE_3.asItem());
					// 相位 6 的手动按钮：贴墙 → 粗杆 → 细杆
					entries.accept(MANUAL_BUTTON.asItem());
					entries.accept(MANUAL_BUTTON_POLE_THICK.asItem());
					entries.accept(MANUAL_BUTTON_POLE_THIN.asItem());
					// 红绿灯区间创建器 / 删除器（白色一套）：杆子之后
					for (Item connector : com.mzycab.mzyctransit.mtr.CopiedSignalItems.connectors()) {
						entries.accept(connector);
					}
					for (Item remover : com.mzycab.mzyctransit.mtr.CopiedSignalItems.removers()) {
						entries.accept(remover);
					}
					// 避让区间创建器 / 移除器：橙色外观，紧跟白色那套
					entries.accept(com.mzycab.mzyctransit.mtr.AvoidZoneItems.CONNECTOR);
					entries.accept(com.mzycab.mzyctransit.mtr.AvoidZoneItems.REMOVER);
					// 16 色混凝土片：颜色和顺序照原版混凝土，依次排在标签页最后（前面放它们的边框生成器）
					entries.accept(CONCRETE_FRAME_GENERATOR);
					entries.accept(CONCRETE_FRAME_THICK_GENERATOR);
					// 图片黏贴器 / 删除器：紧挨边框生成器，混凝土片仍保持在最后
					entries.accept(PICTURE_PASTER);
					entries.accept(PICTURE_ERASER);
					for (Block sheet : CONCRETE_SHEETS) {
						entries.accept(sheet.asItem());
					}
					// 混凝土片边框方块（16 色 × 8 种位置）不进创造栏：鼠标中键仍可选取
					// 成品灯（相位 1–7 全部）不再进创造栏：鼠标中键仍可选取，见 移植.md §18
				});

		// 原 Crab Mzyc Transit 的全部内容（屏蔽门 / 屏蔽玻璃 / 司机门 / PIDS / 站名牌 / 香港站台）。
		// 这些方块与方块实体直接继承 MTR 4 的类型，未安装 MTR 时整块跳过：
		// mzycTransit 本体仍然不依赖 MTR，装不装都能启动。
		if (com.nanchangmetro.NanchangMetro.available()) {
			com.nanchangmetro.NanchangMetro.init();
		}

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
		int styleOrdinal = buf.readVarInt();
		int variantId = buf.readVarInt();
		int colorId = buf.readVarInt();
		// 老客户端（没有这一项）按 0 处理：buf 读完会抛，所以只在还有字节时读
		int offsetSeconds = buf.isReadable() ? buf.readVarInt() : 0;
		server.execute(() -> replaceLight(player, pos, preset, functionId, axisId,
				TrafficLightPlan.StraightStyle.byOrdinal(styleOrdinal), variantId, colorId, offsetSeconds));
	}

	/** 网络线程收到的屏蔽请求，转到主线程执行。 */
	private static void onBanLight(MinecraftServer server, ServerPlayer player,
			ServerGamePacketListenerImpl handler, FriendlyByteBuf buf, PacketSender responseSender) {
		BlockPos pos = buf.readBlockPos();
		int mask = buf.readVarInt();
		server.execute(() -> applyBanMask(player, pos, mask));
	}

	/** 网络线程收到的“初始时间偏移”请求，转到主线程执行。 */
	private static void onLightOffset(MinecraftServer server, ServerPlayer player,
			ServerGamePacketListenerImpl handler, FriendlyByteBuf buf, PacketSender responseSender) {
		BlockPos pos = buf.readBlockPos();
		int seconds = buf.readVarInt();
		server.execute(() -> applyLightOffset(player, pos, seconds));
	}

	/**
	 * 把“初始时间偏移（秒）”写进目标红绿灯的方块实体。
	 *
	 * <p>校验与屏蔽同一套：目标仍是红绿灯、仍处于运作状态、玩家在 64 格内、秒数在
	 * 0..{@link com.mzycab.mzyctransit.block.entity.TrafficLightDisplayBlockEntity#MAX_OFFSET_SECONDS}。
	 * 越界不拒收，直接夹到范围内——输入框的边界值不该让整次修改作废。右转控制牌不是灯，静默丢弃。</p>
	 */
	private static void applyLightOffset(ServerPlayer player, BlockPos pos, int seconds) {
		Level level = player.level();
		BlockState state = level.getBlockState(pos);
		if (!(state.getBlock() instanceof TrafficLightC3Block)) {
			return;
		}
		if (state.getValue(TrafficLightC3Block.DISPLAY) == Display.OFF) {
			return;
		}
		if (player.distanceToSqr(Vec3.atCenterOf(pos)) > 64.0D * 64.0D) {
			return;
		}
		if (level.getBlockEntity(pos) instanceof com.mzycab.mzyctransit.block.entity.TrafficLightDisplayBlockEntity display) {
			display.setOffsetSeconds(Math.min(com.mzycab.mzyctransit.block.entity.TrafficLightDisplayBlockEntity.MAX_OFFSET_SECONDS,
					Math.max(0, seconds)));
		}
	}

	/**
	 * 把屏蔽掩码写进目标红绿灯的方块实体（不进方块状态，避免方块状态 ×32 拖慢启动）。
	 *
	 * <p>校验：目标仍是红绿灯（{@link TrafficLightC3Block}，相位 1..7 都算）、仍处于运作状态、
	 * 掩码在 0..31、玩家在 64 格内。任一不满足就静默丢弃。</p>
	 */
	private static void applyBanMask(ServerPlayer player, BlockPos pos, int mask) {
		Level level = player.level();
		BlockState state = level.getBlockState(pos);
		boolean sign = state.getBlock() instanceof RightTurnControlSignBlock
				|| state.getBlock() instanceof RightTurnControlWideSignBlock;
		boolean light = state.getBlock() instanceof TrafficLightC3Block;
		if (!sign && !light) {
			return;
		}
		if (light && state.getValue(TrafficLightC3Block.DISPLAY) == Display.OFF) {
			// 关着的灯不开界面，也不接受屏蔽
			return;
		}
		if (mask < 0 || mask > TrafficLightC3Block.BAN_ALL) {
			return;
		}
		if (player.distanceToSqr(Vec3.atCenterOf(pos)) > 64.0D * 64.0D) {
			return;
		}
		BlockEntity blockEntity = level.getBlockEntity(pos);
		if (sign) {
			// 右转控制牌只有“字亮 / 不亮”两种：掩码 0 恢复发光，非 0 屏蔽
			if (blockEntity instanceof RightTurnControlSignBlockEntity signEntity) {
				signEntity.setBanned(mask != 0);
			}
			return;
		}
		if (blockEntity instanceof TrafficLightDisplayBlockEntity display) {
			display.setBannedMask(mask);
		}
	}

	/**
	 * 把目标位置的全能红绿灯替换成所选动态灯，朝向沿用原方块，玩家视角不变。
	 *
	 * <p>校验三件事：目标仍是全能红绿灯、玩家在 64 格内、参数在合法范围。
	 * 通过则替换为点亮态；成功与失败都不向聊天栏输出任何提示。</p>
	 *
	 * <p>替换出来的灯跟着原方块的颜色/外型家族走：竖向全能块换竖向灯，黄色全能块换黄色灯，
	 * 横向全能块换横向灯。</p>
	 */
	private static void replaceLight(ServerPlayer player, BlockPos pos, int preset, int functionId, int axisId,
			TrafficLightPlan.StraightStyle style, int variantId, int colorId, int offsetSeconds) {
		Level level = player.level();
		TrafficLightPlan.Function[] functions = TrafficLightPlan.Function.values();
		TrafficLightPlan.Axis[] axes = TrafficLightPlan.Axis.values();
		BlockState old = level.getBlockState(pos);
		boolean yellow = old.is(TRAFFIC_LIGHT_C5);
		boolean horizontal = old.is(TRAFFIC_LIGHT_H10);
		boolean pedestrian = old.is(TRAFFIC_LIGHT_R2);
		boolean axisOk = axisId >= 0 && axisId < axes.length;
		int family = horizontal ? 2 : yellow ? 1 : 0;
		Block target = null;
		if (pedestrian) {
			// 人行灯只有 (相位, 方向)，功能固定直行；第 7 页只分红 / 绿两种常亮人形
			if (preset >= 1 && preset <= TrafficLightPlan.PRESET_COUNT && axisOk) {
				target = r2PlanLight(preset, axes[axisId]);
			} else if (preset == PAGE_BUTTON && axisOk) {
				target = r2Phase6Light(axes[axisId]);
			} else if (preset == PAGE_STATIC) {
				// 0 = 红人、2 = 绿人（行人没有黄灯，1 不接受）
				target = colorId == 0 ? R2_STATIC_RED : colorId == 2 ? R2_STATIC_GREEN : null;
			}
		} else if (preset == PAGE_BUTTON) {
			// 相位 6：车道灯默认常绿，接上按钮后按按钮走时间线
			if (functionId >= 0 && functionId < functions.length && axisOk) {
				target = phase6Light(functions[functionId], axes[axisId], style, family);
			}
		} else if (preset == PAGE_STATIC) {
			// 常亮灯页：由灯型 + 颜色直接取固定灯
			if (validStatic(variantId, colorId) && axisOk) {
				target = horizontal
						? h10StaticLight(variantId, colorId)
						: yellow ? c5StaticLight(variantId, colorId) : staticLight(variantId, colorId);
			}
		} else if (preset >= 1 && preset <= TrafficLightPlan.PRESET_COUNT
				&& functionId >= 0 && functionId < functions.length && axisOk) {
			target = horizontal
					? h10PlanLight(preset, functions[functionId], axes[axisId], style)
					: yellow
							? yellowPlanLight(preset, functions[functionId], axes[axisId], style)
							: planLight(preset, functions[functionId], axes[axisId], style);
		}
		boolean ok = target != null
				&& (old.is(TRAFFIC_LIGHT_C3_STATIC) || yellow || horizontal || pedestrian)
				&& player.distanceToSqr(Vec3.atCenterOf(pos)) <= 64.0D * 64.0D;
		if (ok) {
			Direction facing = old.getValue(HorizontalDirectionalBlock.FACING);
			BlockState state = target.defaultBlockState()
					.setValue(HorizontalDirectionalBlock.FACING, facing)
					.setValue(TrafficLightC3Block.DISPLAY, ((TrafficLightC3Block) target).litPhaseOf(level.getGameTime()));
			level.setBlock(pos, state, Block.UPDATE_ALL);
			// 全能界面左上角填的「偏移时间（秒）」：只对相位 1..5 有意义，直接写进新灯的方块实体
			if (preset >= 1 && preset <= TrafficLightPlan.PRESET_COUNT
					&& level.getBlockEntity(pos) instanceof com.mzycab.mzyctransit.block.entity.TrafficLightDisplayBlockEntity display) {
				display.setOffsetSeconds(Math.max(0, Math.min(
						com.mzycab.mzyctransit.block.entity.TrafficLightDisplayBlockEntity.MAX_OFFSET_SECONDS,
						offsetSeconds)));
			}
		}
	}

	public static ResourceLocation id(String path) {
		return new ResourceLocation(MOD_ID, path);
	}
}
