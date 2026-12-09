package com.mzycab.mzyctransit;

import com.mojang.serialization.MapCodec;
import com.mzycab.mzyctransit.block.BdPole1Block;
import com.mzycab.mzyctransit.block.BdPole20Block;
import com.mzycab.mzyctransit.block.BdPole21Block;
import com.mzycab.mzyctransit.block.BdPole2BaseBlock;
import com.mzycab.mzyctransit.block.BdPole2Block;
import com.mzycab.mzyctransit.block.BdPole2SlabBlock;
import com.mzycab.mzyctransit.block.BdPole3Block;
import com.mzycab.mzyctransit.block.BdPole5Block;
import com.mzycab.mzyctransit.block.BdPole7Block;
import com.mzycab.mzyctransit.block.BdPole9Block;
import com.mzycab.mzyctransit.block.Display;
import com.mzycab.mzyctransit.block.ManualButtonBlock;
import com.mzycab.mzyctransit.block.ModelShapes;
import com.mzycab.mzyctransit.block.RightTurnControlSignBlock;
import com.mzycab.mzyctransit.block.RightTurnControlWideSignBlock;
import com.mzycab.mzyctransit.block.SignGlowBlock;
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
import com.mzycab.mzyctransit.block.WhitePole4cBlock;
import com.mzycab.mzyctransit.block.entity.RightTurnControlSignBlockEntity;
import com.mzycab.mzyctransit.block.entity.TrafficLightDisplayBlockEntity;
import com.mzycab.mzyctransit.item.CustomPhaseBoardItem;
import com.mzycab.mzyctransit.item.SignalConnectorItem;
import com.mzycab.mzyctransit.item.TrafficLightBrushItem;
import com.mzycab.mzyctransit.net.RawPayload;
import com.mzycab.mzyctransit.phase6.Phase6Server;
import com.mzycab.mzyctransit.traffic.CustomPhaseNetworking;
import java.util.function.Function;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.fabricmc.fabric.api.creativetab.v1.FabricCreativeModeTab;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents.ModifyOutput;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerChunkEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerChunkEvents.Load;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.fabricmc.fabric.api.object.builder.v1.block.entity.FabricBlockEntityTypeBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Registry;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload.Type;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.CreativeModeTab.Output;
import net.minecraft.world.item.Item.Properties;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.phys.Vec3;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class MzycTransit implements ModInitializer {
   public static final String MOD_ID = "mzyctransit";
   public static final Logger LOGGER = LoggerFactory.getLogger("mzyctransit");
   public static final Block BD_POLE_1 = new BdPole1Block(decor("bd_pole_1"));
   public static final Block BD_POLE_2 = new BdPole2Block(decor("bd_pole_2"));
   public static final Block BD_POLE_3 = new BdPole3Block(decor("bd_pole_3"));
   public static final Block BD_POLE_5 = new BdPole5Block(decor("bd_pole_5"));
   public static final Block BD_POLE_7 = new BdPole7Block(decor("bd_pole_7"));
   public static final Block BD_POLE_9 = new BdPole9Block(decor("bd_pole_9"));
   public static final Block BD_POLE_20 = new BdPole20Block(decor("bd_pole_20"));
   public static final Block BD_POLE_21 = new BdPole21Block(decor("bd_pole_21"));
   public static final Block BD_POLE_2_BASE = new BdPole2BaseBlock(decor("bd_pole_2_base"));
   public static final Block BD_POLE_2_SLAB = new BdPole2SlabBlock(decor("bd_pole_2_slab"));
   public static final Block WHITE_POLE_4C = new WhitePole4cBlock(decor("white_pole_4c"));
   public static final Block MANUAL_BUTTON = new ManualButtonBlock(
      buttonDecor("manual_button"), true, ModelShapes.MANUAL_BUTTON, ModelShapes.MANUAL_BUTTON_PRESSED
   );
   public static final Block MANUAL_BUTTON_POLE_THICK = new ManualButtonBlock(
      buttonDecor("manual_button_pole_thick"), false, ModelShapes.MANUAL_BUTTON_POLE_THICK, ModelShapes.MANUAL_BUTTON_POLE_THICK_PRESSED
   );
   public static final Block MANUAL_BUTTON_POLE_THIN = new ManualButtonBlock(
      buttonDecor("manual_button_pole_thin"), false, ModelShapes.MANUAL_BUTTON_POLE_THIN, ModelShapes.MANUAL_BUTTON_POLE_THIN_PRESSED
   );
   public static final Block TRAFFIC_LIGHT_C3_STATIC = new TrafficLightC3StaticBlock(lightDecor("traffic_light_c3_all"));
   public static final Block TRAFFIC_LIGHT_C5 = new TrafficLightC5Block(lightDecor("traffic_light_c5"));
   public static final Block TRAFFIC_LIGHT_H10 = new TrafficLightH10Block(lightDecor("traffic_light_h10"));
   public static final Block TRAFFIC_LIGHT_R2 = new TrafficLightR2Block(lightDecor("traffic_light_r2"));
   /** 上海式「右转控制」竖牌：单独一件物品，放在竖直红绿灯右侧那一格里与灯头拼成一体。 */
   public static final Block RIGHT_TURN_CONTROL_SIGN = new RightTurnControlSignBlock(lightDecor("right_turn_control_sign"));
   /** 横向「右转控制」牌：挂在横向红绿灯（h10）下方那一格，顶端与灯头底边齐平。 */
   public static final Block RIGHT_TURN_CONTROL_WIDE = new RightTurnControlWideSignBlock(lightDecor("right_turn_control_wide_sign"));
   /**
    * 右转控制牌文字层的索引方块：不放置、不进创造栏，只让白字薄片模型在资源加载阶段被烘焙出来，
    * 供 {@code RightTurnControlSignRenderer} 按朝向取用（与红绿灯灯面同一套全亮管线）。
    */
   public static final Block RIGHT_TURN_CONTROL_GLOW = new SignGlowBlock(lightDecor("right_turn_control_glow"));
   /** 横向牌的文字层索引方块，做法与竖牌完全相同。 */
   public static final Block RIGHT_TURN_CONTROL_GLOW_WIDE = new SignGlowBlock(lightDecor("right_turn_control_wide_glow"));
   /** 竖牌与横牌共用一个承载实体类型（无数据、无刻更新，只挂渲染器）。 */
   public static final BlockEntityType<RightTurnControlSignBlockEntity> RIGHT_TURN_CONTROL_SIGN_BE =
      FabricBlockEntityTypeBuilder.create(RightTurnControlSignBlockEntity::new, RIGHT_TURN_CONTROL_SIGN, RIGHT_TURN_CONTROL_WIDE).build();
   public static final Item CUSTOM_PHASE_BOARD = new CustomPhaseBoardItem(
      new Properties().stacksTo(1).setId(ResourceKey.create(Registries.ITEM, id("custom_phase_board")))
   );
   public static final Item TRAFFIC_LIGHT_BRUSH = new TrafficLightBrushItem(
      new Properties().stacksTo(1).setId(ResourceKey.create(Registries.ITEM, id("traffic_light_brush")))
   );
   public static final String[] SIGNAL_COLORS = new String[]{"white"};
   public static final Item[] SIGNAL_CONNECTORS = new Item[SIGNAL_COLORS.length];
   public static final Item[] SIGNAL_REMOVERS = new Item[SIGNAL_COLORS.length];
   private static final TrafficLightPlan.Function[] PLAN_FUNCTIONS = new TrafficLightPlan.Function[]{
      TrafficLightPlan.Function.STRAIGHT, TrafficLightPlan.Function.LEFT, TrafficLightPlan.Function.RIGHT, TrafficLightPlan.Function.UTURN
   };
   private static final TrafficLightPlan.Axis[] PLAN_AXES = new TrafficLightPlan.Axis[]{TrafficLightPlan.Axis.NS, TrafficLightPlan.Axis.EW};
   public static final Block[] PLAN_LIGHTS = new Block[planLightCount()];
   public static final String[] PLAN_LIGHT_IDS = new String[PLAN_LIGHTS.length];
   public static final Block[] STRAIGHT_ARROW_LIGHTS;
   public static final String[] STRAIGHT_ARROW_IDS;
   public static final Block[] YELLOW_PLAN_LIGHTS;
   public static final String[] YELLOW_PLAN_LIGHT_IDS;
   public static final Block[] YELLOW_ARROW_LIGHTS;
   public static final String[] YELLOW_ARROW_IDS;
   public static final Block[] H10_PLAN_LIGHTS;
   public static final String[] H10_PLAN_LIGHT_IDS;
   public static final Block[] H10_ARROW_LIGHTS;
   public static final String[] H10_ARROW_IDS;
   public static final Block[] TRAM_LIGHTS;
   public static final String[] TRAM_LIGHT_IDS;
   public static final Block[] C5_TRAM_LIGHTS;
   public static final String[] C5_TRAM_IDS;
   public static final Block[] H10_TRAM_LIGHTS;
   public static final String[] H10_TRAM_IDS;
   public static final Block[] R2_PLAN_LIGHTS;
   public static final String[] R2_PLAN_LIGHT_IDS;
   public static final Block R2_STATIC_RED;
   public static final Block R2_STATIC_GREEN;
   private static final int PHASE6_FAMILY_COUNT;
   public static final Block[] PHASE6_LIGHTS;
   public static final String[] PHASE6_IDS;
   public static final Block[] C5_PHASE6_LIGHTS;
   public static final String[] C5_PHASE6_IDS;
   public static final Block[] H10_PHASE6_LIGHTS;
   public static final String[] H10_PHASE6_IDS;
   public static final Block[] R2_PHASE6_LIGHTS;
   public static final String[] R2_PHASE6_IDS;
   private static final Block[][][] PLAN_LIGHT_LOOKUP;
   private static final Block[][] STRAIGHT_ARROW_LOOKUP;
   private static final Block[][] R2_PLAN_LOOKUP;
   private static final Block[][][] YELLOW_PLAN_LOOKUP;
   private static final Block[][] YELLOW_ARROW_LOOKUP;
   private static final Block[][][] H10_PLAN_LOOKUP;
   private static final Block[][] H10_ARROW_LOOKUP;
   private static final Block[][] TRAM_LOOKUP;
   private static final Block[][] C5_TRAM_LOOKUP;
   private static final Block[][] H10_TRAM_LOOKUP;
   public static final int PAGE_BUTTON = 6;
   public static final int PAGE_STATIC = 7;
   public static final int STATIC_VARIANT_COUNT = 6;
   public static final int STATIC_COLOR_COUNT = 3;
   private static final TrafficLightPlan.Function[] STATIC_FUNCTIONS;
   private static final TrafficLightPlan.StraightStyle[] STATIC_STYLES;
   private static final String[] STATIC_VARIANT_IDS;
   private static final String[] STATIC_COLOR_IDS;
   private static final Display[] STATIC_COLORS;
   public static final Block[][] STATIC_LIGHTS;
   public static final Block[][] C5_STATIC_LIGHTS;
   public static final Block[][] H10_STATIC_LIGHTS;
   public static final String[][] STATIC_LIGHT_IDS;
   public static final String[][] C5_STATIC_LIGHT_IDS;
   public static final String[][] H10_STATIC_LIGHT_IDS;
   private static final int[] STATIC_TAB_ORDER;
   public static final Block TRAFFIC_LIGHT_DISPLAY;
   public static final Block TRAFFIC_LIGHT_R2_DISPLAY;
   public static final BlockEntityType<TrafficLightDisplayBlockEntity> TRAFFIC_LIGHT_DISPLAY_BE;
   public static final Item LOGO;
   public static Function<BlockPos, Boolean> UNIVERSAL_SCREEN_OPENER;
   public static Function<BlockPos, Boolean> CUSTOM_PHASE_SCREEN_OPENER;
   public static Function<BlockPos, Boolean> PHASE6_SCREEN_OPENER;
   /**
    * 封灯界面的打开器（石斧右键运作中的红绿灯 / 右转控制牌），同样由客户端初始化注入；
    * 专用服务端上为 null。
    */
   public static Function<BlockPos, Boolean> BAN_LIGHT_SCREEN_OPENER;
   /**
    * 屏蔽通道：客户端发 (位置, 屏蔽掩码)，服务端校验目标确实是运作中的红绿灯、玩家在附近，
    * 再把掩码写进方块实体。掩码是绝对值，不是切换位，重复发包也不会翻来覆去。
    */
   public static final Type<RawPayload> BAN_LIGHT_CHANNEL = RawPayload.type("ban_light");
   public static final Type<RawPayload> REPLACE_LIGHT_CHANNEL;
   public static final ParticleType<BlockParticleOption> BLOCK_BREAK;
   public static final ResourceKey<CreativeModeTab> TAB_KEY;

   private static net.minecraft.world.level.block.state.BlockBehaviour.Properties decor(String name) {
      return net.minecraft.world.level.block.state.BlockBehaviour.Properties.of()
         .setId(ResourceKey.create(Registries.BLOCK, id(name)))
         .mapColor(MapColor.METAL)
         .strength(1.5F, 6.0F)
         .noOcclusion()
         .sound(SoundType.METAL);
   }

   private static net.minecraft.world.level.block.state.BlockBehaviour.Properties lightDecor(String name) {
      return decor(name).noTerrainParticles();
   }

   /**
    * 动态红绿灯专用属性：灯壳<b>不再</b>给方块光照。
    *
    * <p>灯镜 / 箭头 / 数码管是方块实体渲染器用全亮管线画的（不采样光照贴图），
    * 所以夜里、白天、光影包下都按贴图原色出图；灯壳本身再发 15 级光只会把整条街照亮，
    * 与 1.20.4 起的做法一致——世界照明回到常态，只有灯面自己亮。</p>
    */
   private static net.minecraft.world.level.block.state.BlockBehaviour.Properties litLightDecor(String name) {
      return lightDecor(name);
   }

   private static net.minecraft.world.level.block.state.BlockBehaviour.Properties buttonDecor(String name) {
      return decor(name).noTerrainParticles().strength(0.6F, 6.0F);
   }

   private static int planLightCount() {
      int count = 0;

      for (int preset = 1; preset <= 5; preset++) {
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

   public static Block r2StaticLight(int color) {
      return switch (color) {
         case 0 -> R2_STATIC_RED;
         case 1 -> R2_STATIC_GREEN;
         default -> null;
      };
   }

   private static int phase6Index(TrafficLightPlan.Function function, TrafficLightPlan.Axis axis) {
      return axis.ordinal() * PLAN_FUNCTIONS.length + function.ordinal();
   }

   private static int phase6ArrowIndex(TrafficLightPlan.Axis axis) {
      return PLAN_FUNCTIONS.length * PLAN_AXES.length + axis.ordinal();
   }

   private static int phase6TramIndex(TrafficLightPlan.Axis axis) {
      return PLAN_FUNCTIONS.length * PLAN_AXES.length + PLAN_AXES.length + axis.ordinal();
   }

   public static Block phase6Light(TrafficLightPlan.Function function, TrafficLightPlan.Axis axis, TrafficLightPlan.StraightStyle style, int family) {
      int slot = function == TrafficLightPlan.Function.STRAIGHT && style == TrafficLightPlan.StraightStyle.ARROW
         ? phase6ArrowIndex(axis)
         : (
            function == TrafficLightPlan.Function.STRAIGHT && style == TrafficLightPlan.StraightStyle.TRAM
               ? phase6TramIndex(axis)
               : phase6Index(function, axis)
         );

      return switch (family) {
         case 1 -> C5_PHASE6_LIGHTS[slot];
         case 2 -> H10_PHASE6_LIGHTS[slot];
         default -> PHASE6_LIGHTS[slot];
      };
   }

   public static Block r2Phase6Light(TrafficLightPlan.Axis axis) {
      return R2_PHASE6_LIGHTS[axis.ordinal()];
   }

   public static Block staticLight(int variant, int color) {
      return validStatic(variant, color) ? STATIC_LIGHTS[variant][color] : null;
   }

   public static Block c5StaticLight(int variant, int color) {
      return validStatic(variant, color) ? C5_STATIC_LIGHTS[variant][color] : null;
   }

   public static Block h10StaticLight(int variant, int color) {
      return validStatic(variant, color) ? H10_STATIC_LIGHTS[variant][color] : null;
   }

   private static boolean validStatic(int variant, int color) {
      return variant >= 0 && variant < 6 && color >= 0 && color < 3;
   }

   public static int staticVariant(TrafficLightPlan.Function function, TrafficLightPlan.StraightStyle style) {
      for (int variant = 0; variant < 6; variant++) {
         if (STATIC_FUNCTIONS[variant] == function && STATIC_STYLES[variant] == style) {
            return variant;
         }
      }

      return -1;
   }

   private static void acceptStaticLights(Output entries, int family) {
      for (int variant : STATIC_TAB_ORDER) {
         for (int color = 0; color < 3; color++) {
            Block constant = switch (family) {
               case 1 -> c5StaticLight(variant, color);
               case 2 -> h10StaticLight(variant, color);
               default -> staticLight(variant, color);
            };
            if (constant != null) {
               entries.accept(constant.asItem());
            }
         }
      }
   }

   public static Block planLight(int preset, TrafficLightPlan.Function function, TrafficLightPlan.Axis axis) {
      return preset >= 1 && preset <= 5 ? PLAN_LIGHT_LOOKUP[preset - 1][function.ordinal()][axis.ordinal()] : null;
   }

   public static Block planLight(int preset, TrafficLightPlan.Function function, TrafficLightPlan.Axis axis, boolean arrowStraight) {
      return function == TrafficLightPlan.Function.STRAIGHT && arrowStraight
         ? STRAIGHT_ARROW_LOOKUP[preset - 1][axis.ordinal()]
         : planLight(preset, function, axis);
   }

   public static Block yellowPlanLight(int preset, TrafficLightPlan.Function function, TrafficLightPlan.Axis axis, boolean arrowStraight) {
      if (preset < 1 || preset > 5) {
         return null;
      } else {
         return function == TrafficLightPlan.Function.STRAIGHT && arrowStraight
            ? YELLOW_ARROW_LOOKUP[preset - 1][axis.ordinal()]
            : YELLOW_PLAN_LOOKUP[preset - 1][function.ordinal()][axis.ordinal()];
      }
   }

   public static Block h10PlanLight(int preset, TrafficLightPlan.Function function, TrafficLightPlan.Axis axis, boolean arrowStraight) {
      if (preset < 1 || preset > 5) {
         return null;
      } else {
         return function == TrafficLightPlan.Function.STRAIGHT && arrowStraight
            ? H10_ARROW_LOOKUP[preset - 1][axis.ordinal()]
            : H10_PLAN_LOOKUP[preset - 1][function.ordinal()][axis.ordinal()];
      }
   }

   public static Block planLight(int preset, TrafficLightPlan.Function function, TrafficLightPlan.Axis axis, TrafficLightPlan.StraightStyle style) {
      if (preset < 1 || preset > 5) {
         return null;
      } else {
         return function == TrafficLightPlan.Function.STRAIGHT && style == TrafficLightPlan.StraightStyle.TRAM
            ? TRAM_LOOKUP[preset - 1][axis.ordinal()]
            : planLight(preset, function, axis, style == TrafficLightPlan.StraightStyle.ARROW);
      }
   }

   public static Block yellowPlanLight(int preset, TrafficLightPlan.Function function, TrafficLightPlan.Axis axis, TrafficLightPlan.StraightStyle style) {
      if (preset < 1 || preset > 5) {
         return null;
      } else {
         return function == TrafficLightPlan.Function.STRAIGHT && style == TrafficLightPlan.StraightStyle.TRAM
            ? C5_TRAM_LOOKUP[preset - 1][axis.ordinal()]
            : yellowPlanLight(preset, function, axis, style == TrafficLightPlan.StraightStyle.ARROW);
      }
   }

   public static Block h10PlanLight(int preset, TrafficLightPlan.Function function, TrafficLightPlan.Axis axis, TrafficLightPlan.StraightStyle style) {
      if (preset < 1 || preset > 5) {
         return null;
      } else {
         return function == TrafficLightPlan.Function.STRAIGHT && style == TrafficLightPlan.StraightStyle.TRAM
            ? H10_TRAM_LOOKUP[preset - 1][axis.ordinal()]
            : h10PlanLight(preset, function, axis, style == TrafficLightPlan.StraightStyle.ARROW);
      }
   }

   public static Block r2PlanLight(int preset, TrafficLightPlan.Axis axis) {
      return preset >= 1 && preset <= 5 ? R2_PLAN_LOOKUP[preset - 1][axis.ordinal()] : null;
   }

   private static String planLightId(int preset, TrafficLightPlan.Function function, TrafficLightPlan.Axis axis) {
      return "traffic_light_p" + preset + "_" + function.id() + "_" + axis.id();
   }

   private static String arrowLightId(int preset, TrafficLightPlan.Axis axis) {
      return "traffic_light_p" + preset + "_straight_" + axis.id() + "_arrow";
   }

   private static String yellowPlanLightId(int preset, TrafficLightPlan.Function function, TrafficLightPlan.Axis axis) {
      return "traffic_light_c5_p" + preset + "_" + function.id() + "_" + axis.id();
   }

   private static String yellowArrowLightId(int preset, TrafficLightPlan.Axis axis) {
      return "traffic_light_c5_p" + preset + "_straight_" + axis.id() + "_arrow";
   }

   private static String h10PlanLightId(int preset, TrafficLightPlan.Function function, TrafficLightPlan.Axis axis) {
      return "traffic_light_h10_p" + preset + "_" + function.id() + "_" + axis.id();
   }

   private static String h10ArrowLightId(int preset, TrafficLightPlan.Axis axis) {
      return "traffic_light_h10_p" + preset + "_straight_" + axis.id() + "_arrow";
   }

   private static String r2PlanLightId(int preset, TrafficLightPlan.Axis axis) {
      return "traffic_light_r2_p" + preset + "_" + axis.id();
   }

   private static String tramLightId(int preset, TrafficLightPlan.Axis axis) {
      return "traffic_light_p" + preset + "_straight_" + axis.id() + "_tram";
   }

   private static Block[] allPlanLights() {
      int staticCount = 18;
      Block[] all = new Block[PLAN_LIGHTS.length
         + STRAIGHT_ARROW_LIGHTS.length
         + TRAM_LIGHTS.length
         + YELLOW_PLAN_LIGHTS.length
         + YELLOW_ARROW_LIGHTS.length
         + C5_TRAM_LIGHTS.length
         + H10_PLAN_LIGHTS.length
         + H10_ARROW_LIGHTS.length
         + H10_TRAM_LIGHTS.length
         + R2_PLAN_LIGHTS.length
         + staticCount * 3
         + 2
         + PHASE6_LIGHTS.length * 3
         + R2_PHASE6_LIGHTS.length];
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
      System.arraycopy(PHASE6_LIGHTS, 0, all, at, PHASE6_LIGHTS.length);
      at += PHASE6_LIGHTS.length;
      System.arraycopy(C5_PHASE6_LIGHTS, 0, all, at, C5_PHASE6_LIGHTS.length);
      at += C5_PHASE6_LIGHTS.length;
      System.arraycopy(H10_PHASE6_LIGHTS, 0, all, at, H10_PHASE6_LIGHTS.length);
      at += H10_PHASE6_LIGHTS.length;
      System.arraycopy(R2_PHASE6_LIGHTS, 0, all, at, R2_PHASE6_LIGHTS.length);
      at += R2_PHASE6_LIGHTS.length;

      for (int variant = 0; variant < 6; variant++) {
         for (int color = 0; color < 3; color++) {
            all[at++] = STATIC_LIGHTS[variant][color];
            all[at++] = C5_STATIC_LIGHTS[variant][color];
            all[at++] = H10_STATIC_LIGHTS[variant][color];
         }
      }

      all[at++] = R2_STATIC_RED;
      all[at] = R2_STATIC_GREEN;
      return all;
   }

   public void onInitialize() {
      Phase6Server.init();
      CustomPhaseNetworking.init();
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

      for (int i = 0; i < PHASE6_LIGHTS.length; i++) {
         register(PHASE6_IDS[i], PHASE6_LIGHTS[i]);
         register(C5_PHASE6_IDS[i], C5_PHASE6_LIGHTS[i]);
         register(H10_PHASE6_IDS[i], H10_PHASE6_LIGHTS[i]);
      }

      for (int i = 0; i < R2_PHASE6_LIGHTS.length; i++) {
         register(R2_PHASE6_IDS[i], R2_PHASE6_LIGHTS[i]);
      }

      Registry.register(BuiltInRegistries.ITEM, id("traffic_light_brush"), TRAFFIC_LIGHT_BRUSH);

      for (int i = 0; i < SIGNAL_COLORS.length; i++) {
         String color = SIGNAL_COLORS[i];
         Item connector = new SignalConnectorItem(
            true, new Properties().stacksTo(1).setId(ResourceKey.create(Registries.ITEM, id("signal_connector_" + color)))
         );
         Registry.register(BuiltInRegistries.ITEM, id("signal_connector_" + color), connector);
         SIGNAL_CONNECTORS[i] = connector;
         Item remover = new SignalConnectorItem(false, new Properties().stacksTo(1).setId(ResourceKey.create(Registries.ITEM, id("signal_remover_" + color))));
         Registry.register(BuiltInRegistries.ITEM, id("signal_remover_" + color), remover);
         SIGNAL_REMOVERS[i] = remover;
      }

      register("traffic_light_r2_static_red", R2_STATIC_RED);
      register("traffic_light_r2_static_green", R2_STATIC_GREEN);

      for (int variant = 0; variant < 6; variant++) {
         for (int color = 0; color < 3; color++) {
            register(STATIC_LIGHT_IDS[variant][color], STATIC_LIGHTS[variant][color]);
            register(C5_STATIC_LIGHT_IDS[variant][color], C5_STATIC_LIGHTS[variant][color]);
            register(H10_STATIC_LIGHT_IDS[variant][color], H10_STATIC_LIGHTS[variant][color]);
         }
      }

      Registry.register(BuiltInRegistries.BLOCK, id("traffic_light_display"), TRAFFIC_LIGHT_DISPLAY);
      Registry.register(BuiltInRegistries.BLOCK, id("traffic_light_r2_display"), TRAFFIC_LIGHT_R2_DISPLAY);
      Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, id("traffic_light_display"), TRAFFIC_LIGHT_DISPLAY_BE);
      // 右转控制牌：文字层索引方块不进创造栏，两块牌与承载实体一起注册
      Registry.register(BuiltInRegistries.BLOCK, id("right_turn_control_glow"), RIGHT_TURN_CONTROL_GLOW);
      Registry.register(BuiltInRegistries.BLOCK, id("right_turn_control_wide_glow"), RIGHT_TURN_CONTROL_GLOW_WIDE);
      register("right_turn_control_sign", RIGHT_TURN_CONTROL_SIGN);
      register("right_turn_control_wide_sign", RIGHT_TURN_CONTROL_WIDE);
      Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, id("right_turn_control_sign"), RIGHT_TURN_CONTROL_SIGN_BE);
      ServerChunkEvents.CHUNK_LOAD.register((Load)(serverLevel, chunk, newChunk) -> TrafficLightDisplayBlockEntity.ensureDisplayEntities(serverLevel, chunk));
      RawPayload.registerC2S(REPLACE_LIGHT_CHANNEL);
      ServerPlayNetworking.registerGlobalReceiver(
         REPLACE_LIGHT_CHANNEL, (payload, context) -> onReplaceLight(context.server(), context.player(), payload.buf())
      );
      RawPayload.registerC2S(BAN_LIGHT_CHANNEL);
      ServerPlayNetworking.registerGlobalReceiver(
         BAN_LIGHT_CHANNEL, (payload, context) -> onBanLight(context.server(), context.player(), payload.buf())
      );
      Registry.register(BuiltInRegistries.ITEM, id("logo"), LOGO);
      CreativeModeTab tab = FabricCreativeModeTab.builder()
         .icon(() -> new ItemStack(TRAFFIC_LIGHT_C3_STATIC.asItem()))
         .title(Component.translatable("itemGroup.mzyctransit"))
         .build();
      Registry.register(BuiltInRegistries.CREATIVE_MODE_TAB, TAB_KEY, tab);
      CreativeModeTabEvents.modifyOutputEvent(TAB_KEY).register((ModifyOutput)entries -> {
         entries.accept(TRAFFIC_LIGHT_C3_STATIC.asItem());
         entries.accept(TRAFFIC_LIGHT_C5.asItem());
         entries.accept(TRAFFIC_LIGHT_H10.asItem());
         entries.accept(TRAFFIC_LIGHT_R2.asItem());
         entries.accept(RIGHT_TURN_CONTROL_SIGN.asItem());
         entries.accept(RIGHT_TURN_CONTROL_WIDE.asItem());
         entries.accept(CUSTOM_PHASE_BOARD);
         entries.accept(TRAFFIC_LIGHT_BRUSH);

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
         entries.accept(MANUAL_BUTTON.asItem());
         entries.accept(MANUAL_BUTTON_POLE_THICK.asItem());
         entries.accept(MANUAL_BUTTON_POLE_THIN.asItem());

         for (int i = 0; i < SIGNAL_CONNECTORS.length; i++) {
            entries.accept(SIGNAL_CONNECTORS[i]);
         }

         for (int i = 0; i < SIGNAL_REMOVERS.length; i++) {
            entries.accept(SIGNAL_REMOVERS[i]);
         }

         for (int preset = 1; preset <= 5; preset++) {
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

                     Block tram = planLight(preset, function, axis, TrafficLightPlan.StraightStyle.TRAM);
                     if (tram != null) {
                        entries.accept(tram.asItem());
                     }
                  }
               }
            }
         }

         for (Block lightx : PHASE6_LIGHTS) {
            entries.accept(lightx.asItem());
         }

         acceptStaticLights(entries, 0);

         for (int preset = 1; preset <= 5; preset++) {
            for (TrafficLightPlan.Axis axis : PLAN_AXES) {
               for (TrafficLightPlan.Function function : PLAN_FUNCTIONS) {
                  Block lightx = yellowPlanLight(preset, function, axis, false);
                  if (lightx != null) {
                     entries.accept(lightx.asItem());
                  }

                  if (function == TrafficLightPlan.Function.STRAIGHT) {
                     Block arrowx = yellowPlanLight(preset, function, axis, true);
                     if (arrowx != null) {
                        entries.accept(arrowx.asItem());
                     }

                     Block tram = yellowPlanLight(preset, function, axis, TrafficLightPlan.StraightStyle.TRAM);
                     if (tram != null) {
                        entries.accept(tram.asItem());
                     }
                  }
               }
            }
         }

         for (Block lightxx : C5_PHASE6_LIGHTS) {
            entries.accept(lightxx.asItem());
         }

         acceptStaticLights(entries, 1);

         for (int preset = 1; preset <= 5; preset++) {
            for (TrafficLightPlan.Axis axis : PLAN_AXES) {
               for (TrafficLightPlan.Function function : PLAN_FUNCTIONS) {
                  Block lightxx = h10PlanLight(preset, function, axis, false);
                  if (lightxx != null) {
                     entries.accept(lightxx.asItem());
                  }

                  if (function == TrafficLightPlan.Function.STRAIGHT) {
                     Block arrowxx = h10PlanLight(preset, function, axis, true);
                     if (arrowxx != null) {
                        entries.accept(arrowxx.asItem());
                     }

                     Block tram = h10PlanLight(preset, function, axis, TrafficLightPlan.StraightStyle.TRAM);
                     if (tram != null) {
                        entries.accept(tram.asItem());
                     }
                  }
               }
            }
         }

         for (Block lightxxx : H10_PHASE6_LIGHTS) {
            entries.accept(lightxxx.asItem());
         }

         for (int preset = 1; preset <= 5; preset++) {
            for (TrafficLightPlan.Axis axis : PLAN_AXES) {
               Block lightxxx = r2PlanLight(preset, axis);
               if (lightxxx != null) {
                  entries.accept(lightxxx.asItem());
               }
            }
         }

         for (Block lightxxx : R2_PHASE6_LIGHTS) {
            entries.accept(lightxxx.asItem());
         }

         entries.accept(R2_STATIC_RED.asItem());
         entries.accept(R2_STATIC_GREEN.asItem());
      });
      LOGGER.info("mzycTransit initialized");
   }

   private static void register(String name, Block block) {
      Registry.register(BuiltInRegistries.BLOCK, id(name), block);
      Registry.register(
         BuiltInRegistries.ITEM,
         id(name),
         new BlockItem(block, new Properties().useBlockDescriptionPrefix().setId(ResourceKey.create(Registries.ITEM, id(name))))
      );
   }

   /** 网络线程收到的封灯请求，转到主线程执行（方块操作必须在主线程）。 */
   private static void onBanLight(MinecraftServer server, ServerPlayer player, FriendlyByteBuf buf) {
      BlockPos pos = buf.readBlockPos();
      int mask = buf.readVarInt();
      server.execute(() -> applyBanMask(player, pos, mask));
   }

   /**
    * 把屏蔽掩码写进目标红绿灯的方块实体（不进方块状态，避免方块状态 ×32 拖慢启动）。
    *
    * <p>校验：目标仍是红绿灯（{@link TrafficLightC3Block}，相位 1..7 都算）或右转控制牌、
    * 红绿灯仍处于运作状态、掩码在 0..31、玩家在 64 格内。任一不满足就静默丢弃。</p>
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

   private static void onReplaceLight(MinecraftServer server, ServerPlayer player, FriendlyByteBuf buf) {
      BlockPos pos = buf.readBlockPos();
      int preset = buf.readVarInt();
      int functionId = buf.readVarInt();
      int axisId = buf.readVarInt();
      int styleOrdinal = buf.readVarInt();
      int variantId = buf.readVarInt();
      int colorId = buf.readVarInt();
      server.execute(() -> replaceLight(player, pos, preset, functionId, axisId, TrafficLightPlan.StraightStyle.byOrdinal(styleOrdinal), variantId, colorId));
   }

   private static void replaceLight(
      ServerPlayer player, BlockPos pos, int preset, int functionId, int axisId, TrafficLightPlan.StraightStyle style, int variantId, int colorId
   ) {
      Level level = player.level();
      TrafficLightPlan.Function[] functions = TrafficLightPlan.Function.values();
      TrafficLightPlan.Axis[] axes = TrafficLightPlan.Axis.values();
      BlockState old = level.getBlockState(pos);
      boolean yellow = old.is(TRAFFIC_LIGHT_C5);
      boolean horizontal = old.is(TRAFFIC_LIGHT_H10);
      boolean pedestrian = old.is(TRAFFIC_LIGHT_R2);
      boolean axisOk = axisId >= 0 && axisId < axes.length;
      int family = horizontal ? 2 : (yellow ? 1 : 0);
      Block target = null;
      if (pedestrian) {
         if (preset >= 1 && preset <= 5 && axisOk) {
            target = r2PlanLight(preset, axes[axisId]);
         } else if (preset == 6 && axisOk) {
            target = r2Phase6Light(axes[axisId]);
         } else if (preset == 7) {
            target = colorId == 0 ? R2_STATIC_RED : (colorId == 2 ? R2_STATIC_GREEN : null);
         }
      } else if (preset == 6) {
         if (functionId >= 0 && functionId < functions.length && axisOk) {
            target = phase6Light(functions[functionId], axes[axisId], style, family);
         }
      } else if (preset == 7) {
         if (validStatic(variantId, colorId) && axisOk) {
            target = horizontal ? h10StaticLight(variantId, colorId) : (yellow ? c5StaticLight(variantId, colorId) : staticLight(variantId, colorId));
         }
      } else if (preset >= 1 && preset <= 5 && functionId >= 0 && functionId < functions.length && axisOk) {
         target = horizontal
            ? h10PlanLight(preset, functions[functionId], axes[axisId], style)
            : (yellow ? yellowPlanLight(preset, functions[functionId], axes[axisId], style) : planLight(preset, functions[functionId], axes[axisId], style));
      }

      boolean ok = target != null
         && (old.is(TRAFFIC_LIGHT_C3_STATIC) || yellow || horizontal || pedestrian)
         && player.distanceToSqr(Vec3.atCenterOf(pos)) <= 4096.0;
      if (ok) {
         Direction facing = (Direction)old.getValue(HorizontalDirectionalBlock.FACING);
         BlockState state = (BlockState)((BlockState)target.defaultBlockState().setValue(HorizontalDirectionalBlock.FACING, facing))
            .setValue(TrafficLightC3Block.DISPLAY, ((TrafficLightC3Block)target).litPhaseOf(level.getGameTime()));
         level.setBlock(pos, state, 3);
      }
   }

   public static Identifier id(String path) {
      return Identifier.fromNamespaceAndPath("mzyctransit", path);
   }

   static {
      int index = 0;

      for (int preset = 1; preset <= 5; preset++) {
         for (TrafficLightPlan.Axis axis : PLAN_AXES) {
            for (TrafficLightPlan.Function function : PLAN_FUNCTIONS) {
               if (TrafficLightPlan.hasPhase(preset, axis, function)) {
                  String lightId = planLightId(preset, function, axis);
                  PLAN_LIGHTS[index] = new TrafficLightPlanBlock(litLightDecor(lightId), function, axis, preset);
                  PLAN_LIGHT_IDS[index] = lightId;
                  index++;
               }
            }
         }
      }

      STRAIGHT_ARROW_LIGHTS = new Block[10];
      STRAIGHT_ARROW_IDS = new String[STRAIGHT_ARROW_LIGHTS.length];
      index = 0;

      for (int preset = 1; preset <= 5; preset++) {
         for (TrafficLightPlan.Axis axis : PLAN_AXES) {
            String lightId = arrowLightId(preset, axis);
            STRAIGHT_ARROW_LIGHTS[index] = new TrafficLightPlanBlock(litLightDecor(lightId), TrafficLightPlan.Function.STRAIGHT, axis, preset, true);
            STRAIGHT_ARROW_IDS[index] = lightId;
            index++;
         }
      }

      YELLOW_PLAN_LIGHTS = new Block[PLAN_LIGHTS.length];
      YELLOW_PLAN_LIGHT_IDS = new String[YELLOW_PLAN_LIGHTS.length];
      YELLOW_ARROW_LIGHTS = new Block[STRAIGHT_ARROW_LIGHTS.length];
      YELLOW_ARROW_IDS = new String[YELLOW_ARROW_LIGHTS.length];
      index = 0;

      for (int preset = 1; preset <= 5; preset++) {
         for (TrafficLightPlan.Axis axis : PLAN_AXES) {
            for (TrafficLightPlan.Function functionx : PLAN_FUNCTIONS) {
               if (TrafficLightPlan.hasPhase(preset, axis, functionx)) {
                  String lightId = yellowPlanLightId(preset, functionx, axis);
                  YELLOW_PLAN_LIGHTS[index] = new TrafficLightC5PlanBlock(litLightDecor(lightId), functionx, axis, preset);
                  YELLOW_PLAN_LIGHT_IDS[index] = lightId;
                  index++;
               }
            }
         }
      }

      int arrowIndex = 0;

      for (int preset = 1; preset <= 5; preset++) {
         for (TrafficLightPlan.Axis axis : PLAN_AXES) {
            String lightId = yellowArrowLightId(preset, axis);
            YELLOW_ARROW_LIGHTS[arrowIndex] = new TrafficLightC5PlanBlock(litLightDecor(lightId), TrafficLightPlan.Function.STRAIGHT, axis, preset, true);
            YELLOW_ARROW_IDS[arrowIndex] = lightId;
            arrowIndex++;
         }
      }

      H10_PLAN_LIGHTS = new Block[PLAN_LIGHTS.length];
      H10_PLAN_LIGHT_IDS = new String[H10_PLAN_LIGHTS.length];
      H10_ARROW_LIGHTS = new Block[STRAIGHT_ARROW_LIGHTS.length];
      H10_ARROW_IDS = new String[H10_ARROW_LIGHTS.length];
      index = 0;

      for (int preset = 1; preset <= 5; preset++) {
         for (TrafficLightPlan.Axis axis : PLAN_AXES) {
            for (TrafficLightPlan.Function functionxx : PLAN_FUNCTIONS) {
               if (TrafficLightPlan.hasPhase(preset, axis, functionxx)) {
                  String lightId = h10PlanLightId(preset, functionxx, axis);
                  H10_PLAN_LIGHTS[index] = new TrafficLightH10PlanBlock(litLightDecor(lightId), functionxx, axis, preset);
                  H10_PLAN_LIGHT_IDS[index] = lightId;
                  index++;
               }
            }
         }
      }

      arrowIndex = 0;

      for (int preset = 1; preset <= 5; preset++) {
         for (TrafficLightPlan.Axis axis : PLAN_AXES) {
            String lightId = h10ArrowLightId(preset, axis);
            H10_ARROW_LIGHTS[arrowIndex] = new TrafficLightH10PlanBlock(litLightDecor(lightId), TrafficLightPlan.Function.STRAIGHT, axis, preset, true);
            H10_ARROW_IDS[arrowIndex] = lightId;
            arrowIndex++;
         }
      }

      TRAM_LIGHTS = new Block[10];
      TRAM_LIGHT_IDS = new String[TRAM_LIGHTS.length];
      C5_TRAM_LIGHTS = new Block[TRAM_LIGHTS.length];
      C5_TRAM_IDS = new String[C5_TRAM_LIGHTS.length];
      H10_TRAM_LIGHTS = new Block[TRAM_LIGHTS.length];
      H10_TRAM_IDS = new String[H10_TRAM_LIGHTS.length];
      index = 0;

      for (int preset = 1; preset <= 5; preset++) {
         for (TrafficLightPlan.Axis axis : PLAN_AXES) {
            String lightId = tramLightId(preset, axis);
            TRAM_LIGHTS[index] = new TrafficLightPlanBlock(
               litLightDecor(lightId), TrafficLightPlan.Function.STRAIGHT, axis, preset, TrafficLightPlan.StraightStyle.TRAM
            );
            TRAM_LIGHT_IDS[index] = lightId;
            String c5Id = "traffic_light_c5_" + lightId.substring("traffic_light_".length());
            C5_TRAM_LIGHTS[index] = new TrafficLightC5PlanBlock(
               litLightDecor(c5Id), TrafficLightPlan.Function.STRAIGHT, axis, preset, TrafficLightPlan.StraightStyle.TRAM
            );
            C5_TRAM_IDS[index] = c5Id;
            String h10Id = "traffic_light_h10_" + lightId.substring("traffic_light_".length());
            H10_TRAM_LIGHTS[index] = new TrafficLightH10PlanBlock(
               litLightDecor(h10Id), TrafficLightPlan.Function.STRAIGHT, axis, preset, TrafficLightPlan.StraightStyle.TRAM
            );
            H10_TRAM_IDS[index] = h10Id;
            index++;
         }
      }

      R2_PLAN_LIGHTS = new Block[10];
      R2_PLAN_LIGHT_IDS = new String[R2_PLAN_LIGHTS.length];
      index = 0;

      for (int preset = 1; preset <= 5; preset++) {
         for (TrafficLightPlan.Axis axis : PLAN_AXES) {
            String lightId = r2PlanLightId(preset, axis);
            R2_PLAN_LIGHTS[index] = new TrafficLightR2PlanBlock(litLightDecor(lightId), axis, preset);
            R2_PLAN_LIGHT_IDS[index] = lightId;
            index++;
         }
      }

      R2_STATIC_RED = new TrafficLightR2StaticBlock(litLightDecor("traffic_light_r2_static_red"), Display.RED);
      R2_STATIC_GREEN = new TrafficLightR2StaticBlock(litLightDecor("traffic_light_r2_static_green"), Display.GREEN);
      PHASE6_FAMILY_COUNT = PLAN_FUNCTIONS.length * PLAN_AXES.length + PLAN_AXES.length * 2;
      PHASE6_LIGHTS = new Block[PHASE6_FAMILY_COUNT];
      PHASE6_IDS = new String[PHASE6_FAMILY_COUNT];
      C5_PHASE6_LIGHTS = new Block[PHASE6_FAMILY_COUNT];
      C5_PHASE6_IDS = new String[PHASE6_FAMILY_COUNT];
      H10_PHASE6_LIGHTS = new Block[PHASE6_FAMILY_COUNT];
      H10_PHASE6_IDS = new String[PHASE6_FAMILY_COUNT];
      R2_PHASE6_LIGHTS = new Block[PLAN_AXES.length];
      R2_PHASE6_IDS = new String[R2_PHASE6_LIGHTS.length];

      for (TrafficLightPlan.Axis axis : PLAN_AXES) {
         for (TrafficLightPlan.Function functionxxx : PLAN_FUNCTIONS) {
            int slot = phase6Index(functionxxx, axis);
            String lightId = planLightId(6, functionxxx, axis);
            PHASE6_LIGHTS[slot] = new TrafficLightPhase6Block(litLightDecor(lightId), functionxxx, axis, TrafficLightPlan.StraightStyle.CIRCLE);
            PHASE6_IDS[slot] = lightId;
            String c5Id = yellowPlanLightId(6, functionxxx, axis);
            C5_PHASE6_LIGHTS[slot] = new TrafficLightPhase6Block(
               litLightDecor(c5Id), functionxxx, axis, TrafficLightPlan.StraightStyle.CIRCLE, ModelShapes.TRAFFIC_LIGHT_C5
            );
            C5_PHASE6_IDS[slot] = c5Id;
            String h10Id = h10PlanLightId(6, functionxxx, axis);
            H10_PHASE6_LIGHTS[slot] = new TrafficLightH10Phase6Block(litLightDecor(h10Id), functionxxx, axis, TrafficLightPlan.StraightStyle.CIRCLE);
            H10_PHASE6_IDS[slot] = h10Id;
         }

         int arrow = phase6ArrowIndex(axis);
         String arrowId = arrowLightId(6, axis);
         PHASE6_LIGHTS[arrow] = new TrafficLightPhase6Block(
            litLightDecor(arrowId), TrafficLightPlan.Function.STRAIGHT, axis, TrafficLightPlan.StraightStyle.ARROW
         );
         PHASE6_IDS[arrow] = arrowId;
         String c5ArrowId = yellowArrowLightId(6, axis);
         C5_PHASE6_LIGHTS[arrow] = new TrafficLightPhase6Block(
            litLightDecor(c5ArrowId), TrafficLightPlan.Function.STRAIGHT, axis, TrafficLightPlan.StraightStyle.ARROW, ModelShapes.TRAFFIC_LIGHT_C5
         );
         C5_PHASE6_IDS[arrow] = c5ArrowId;
         String h10ArrowId = h10ArrowLightId(6, axis);
         H10_PHASE6_LIGHTS[arrow] = new TrafficLightH10Phase6Block(
            litLightDecor(h10ArrowId), TrafficLightPlan.Function.STRAIGHT, axis, TrafficLightPlan.StraightStyle.ARROW
         );
         H10_PHASE6_IDS[arrow] = h10ArrowId;
         int tram = phase6TramIndex(axis);
         String tramId = tramLightId(6, axis);
         PHASE6_LIGHTS[tram] = new TrafficLightPhase6Block(litLightDecor(tramId), TrafficLightPlan.Function.STRAIGHT, axis, TrafficLightPlan.StraightStyle.TRAM);
         PHASE6_IDS[tram] = tramId;
         String c5TramId = "traffic_light_c5_" + tramId.substring("traffic_light_".length());
         C5_PHASE6_LIGHTS[tram] = new TrafficLightPhase6Block(
            litLightDecor(c5TramId), TrafficLightPlan.Function.STRAIGHT, axis, TrafficLightPlan.StraightStyle.TRAM, ModelShapes.TRAFFIC_LIGHT_C5
         );
         C5_PHASE6_IDS[tram] = c5TramId;
         String h10TramId = "traffic_light_h10_" + tramId.substring("traffic_light_".length());
         H10_PHASE6_LIGHTS[tram] = new TrafficLightH10Phase6Block(
            litLightDecor(h10TramId), TrafficLightPlan.Function.STRAIGHT, axis, TrafficLightPlan.StraightStyle.TRAM
         );
         H10_PHASE6_IDS[tram] = h10TramId;
         String r2Id = r2PlanLightId(6, axis);
         R2_PHASE6_LIGHTS[axis.ordinal()] = new TrafficLightR2Phase6Block(litLightDecor(r2Id), axis);
         R2_PHASE6_IDS[axis.ordinal()] = r2Id;
      }

      TrafficLightPlan.Function[] functions = TrafficLightPlan.Function.values();
      TrafficLightPlan.Axis[] axes = PLAN_AXES;
      Block[][][] planLookup = new Block[5][functions.length][axes.length];
      int indexx = 0;

      for (int preset = 1; preset <= 5; preset++) {
         for (TrafficLightPlan.Axis axis : axes) {
            for (TrafficLightPlan.Function functionxxx : functions) {
               if (TrafficLightPlan.hasPhase(preset, axis, functionxxx)) {
                  planLookup[preset - 1][functionxxx.ordinal()][axis.ordinal()] = PLAN_LIGHTS[indexx];
               }

               indexx++;
            }
         }
      }

      PLAN_LIGHT_LOOKUP = planLookup;
      Block[][] arrowLookup = new Block[5][axes.length];

      for (int preset = 1; preset <= 5; preset++) {
         for (TrafficLightPlan.Axis axis : axes) {
            arrowLookup[preset - 1][axis.ordinal()] = STRAIGHT_ARROW_LIGHTS[(preset - 1) * axes.length + axis.ordinal()];
         }
      }

      STRAIGHT_ARROW_LOOKUP = arrowLookup;
      Block[][][] yellowLookup = new Block[5][functions.length][axes.length];
      int yellowIndex = 0;

      for (int preset = 1; preset <= 5; preset++) {
         for (TrafficLightPlan.Axis axis : axes) {
            for (TrafficLightPlan.Function functionxxx : functions) {
               if (TrafficLightPlan.hasPhase(preset, axis, functionxxx)) {
                  yellowLookup[preset - 1][functionxxx.ordinal()][axis.ordinal()] = YELLOW_PLAN_LIGHTS[yellowIndex];
               }

               yellowIndex++;
            }
         }
      }

      YELLOW_PLAN_LOOKUP = yellowLookup;
      Block[][] yellowArrowLookup = new Block[5][axes.length];

      for (int preset = 1; preset <= 5; preset++) {
         for (TrafficLightPlan.Axis axis : axes) {
            yellowArrowLookup[preset - 1][axis.ordinal()] = YELLOW_ARROW_LIGHTS[(preset - 1) * axes.length + axis.ordinal()];
         }
      }

      YELLOW_ARROW_LOOKUP = yellowArrowLookup;
      Block[][][] h10Lookup = new Block[5][functions.length][axes.length];
      int h10Index = 0;

      for (int preset = 1; preset <= 5; preset++) {
         for (TrafficLightPlan.Axis axis : axes) {
            for (TrafficLightPlan.Function functionxxx : functions) {
               if (TrafficLightPlan.hasPhase(preset, axis, functionxxx)) {
                  h10Lookup[preset - 1][functionxxx.ordinal()][axis.ordinal()] = H10_PLAN_LIGHTS[h10Index];
               }

               h10Index++;
            }
         }
      }

      H10_PLAN_LOOKUP = h10Lookup;
      Block[][] h10ArrowLookup = new Block[5][axes.length];

      for (int preset = 1; preset <= 5; preset++) {
         for (TrafficLightPlan.Axis axis : axes) {
            h10ArrowLookup[preset - 1][axis.ordinal()] = H10_ARROW_LIGHTS[(preset - 1) * axes.length + axis.ordinal()];
         }
      }

      H10_ARROW_LOOKUP = h10ArrowLookup;
      Block[][] tramLookup = new Block[5][axes.length];
      Block[][] c5TramLookup = new Block[5][axes.length];
      Block[][] h10TramLookup = new Block[5][axes.length];

      for (int preset = 1; preset <= 5; preset++) {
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
      Block[][] r2Lookup = new Block[5][axes.length];

      for (int preset = 1; preset <= 5; preset++) {
         for (TrafficLightPlan.Axis axis : axes) {
            r2Lookup[preset - 1][axis.ordinal()] = R2_PLAN_LIGHTS[(preset - 1) * axes.length + axis.ordinal()];
         }
      }

      R2_PLAN_LOOKUP = r2Lookup;
      STATIC_FUNCTIONS = new TrafficLightPlan.Function[]{
         TrafficLightPlan.Function.LEFT,
         TrafficLightPlan.Function.STRAIGHT,
         TrafficLightPlan.Function.STRAIGHT,
         TrafficLightPlan.Function.STRAIGHT,
         TrafficLightPlan.Function.RIGHT,
         TrafficLightPlan.Function.UTURN
      };
      STATIC_STYLES = new TrafficLightPlan.StraightStyle[]{
         TrafficLightPlan.StraightStyle.CIRCLE,
         TrafficLightPlan.StraightStyle.ARROW,
         TrafficLightPlan.StraightStyle.CIRCLE,
         TrafficLightPlan.StraightStyle.TRAM,
         TrafficLightPlan.StraightStyle.CIRCLE,
         TrafficLightPlan.StraightStyle.CIRCLE
      };
      STATIC_VARIANT_IDS = new String[]{"left", "straight_arrow", "straight", "straight_tram", "right", "uturn"};
      STATIC_COLOR_IDS = new String[]{"red", "yellow", "green"};
      STATIC_COLORS = new Display[]{Display.RED, Display.YELLOW, Display.GREEN};
      STATIC_LIGHTS = new Block[6][3];
      C5_STATIC_LIGHTS = new Block[6][3];
      H10_STATIC_LIGHTS = new Block[6][3];
      STATIC_LIGHT_IDS = new String[6][3];
      C5_STATIC_LIGHT_IDS = new String[6][3];
      H10_STATIC_LIGHT_IDS = new String[6][3];

      for (int variant = 0; variant < 6; variant++) {
         for (int color = 0; color < 3; color++) {
            TrafficLightPlan.Function functionxxx = STATIC_FUNCTIONS[variant];
            TrafficLightPlan.StraightStyle style = STATIC_STYLES[variant];
            Display fixed = STATIC_COLORS[color];
            String suffix = STATIC_VARIANT_IDS[variant] + "_" + STATIC_COLOR_IDS[color];
            String c3Id = "traffic_light_static_" + suffix;
            STATIC_LIGHTS[variant][color] = new TrafficLightStaticBlock(litLightDecor(c3Id), functionxxx, style, fixed);
            STATIC_LIGHT_IDS[variant][color] = c3Id;
            String c5Id = "traffic_light_c5_static_" + suffix;
            C5_STATIC_LIGHTS[variant][color] = new TrafficLightStaticBlock(litLightDecor(c5Id), functionxxx, style, fixed, ModelShapes.TRAFFIC_LIGHT_C5);
            C5_STATIC_LIGHT_IDS[variant][color] = c5Id;
            String h10Id = "traffic_light_h10_static_" + suffix;
            H10_STATIC_LIGHTS[variant][color] = new TrafficLightH10StaticBlock(litLightDecor(h10Id), functionxxx, style, fixed);
            H10_STATIC_LIGHT_IDS[variant][color] = h10Id;
         }
      }

      STATIC_TAB_ORDER = new int[]{
         staticVariant(TrafficLightPlan.Function.UTURN, TrafficLightPlan.StraightStyle.CIRCLE),
         staticVariant(TrafficLightPlan.Function.LEFT, TrafficLightPlan.StraightStyle.CIRCLE),
         staticVariant(TrafficLightPlan.Function.STRAIGHT, TrafficLightPlan.StraightStyle.CIRCLE),
         staticVariant(TrafficLightPlan.Function.STRAIGHT, TrafficLightPlan.StraightStyle.ARROW),
         staticVariant(TrafficLightPlan.Function.STRAIGHT, TrafficLightPlan.StraightStyle.TRAM),
         staticVariant(TrafficLightPlan.Function.RIGHT, TrafficLightPlan.StraightStyle.CIRCLE)
      };
      TRAFFIC_LIGHT_DISPLAY = new TrafficLightOverlayBlock(
         net.minecraft.world.level.block.state.BlockBehaviour.Properties.of()
            .setId(ResourceKey.create(Registries.BLOCK, id("traffic_light_display")))
            .mapColor(MapColor.METAL)
            .strength(1.5F, 6.0F)
            .noOcclusion()
            .noTerrainParticles()
            .sound(SoundType.METAL)
      );
      TRAFFIC_LIGHT_R2_DISPLAY = new TrafficLightR2DisplayBlock(
         net.minecraft.world.level.block.state.BlockBehaviour.Properties.of()
            .setId(ResourceKey.create(Registries.BLOCK, id("traffic_light_r2_display")))
            .mapColor(MapColor.METAL)
            .strength(1.5F, 6.0F)
            .noOcclusion()
            .noTerrainParticles()
            .sound(SoundType.METAL)
      );
      TRAFFIC_LIGHT_DISPLAY_BE = FabricBlockEntityTypeBuilder.create(TrafficLightDisplayBlockEntity::new, allPlanLights()).build();
      LOGO = new Item(new Properties().setId(ResourceKey.create(Registries.ITEM, id("logo"))));
      REPLACE_LIGHT_CHANNEL = RawPayload.type("replace_light");
      BLOCK_BREAK = (ParticleType<BlockParticleOption>)Registry.register(
         BuiltInRegistries.PARTICLE_TYPE, id("block_break"), new ParticleType<BlockParticleOption>(false) {
            public MapCodec<BlockParticleOption> codec() {
               return BlockParticleOption.codec(this);
            }

            public StreamCodec<? super RegistryFriendlyByteBuf, BlockParticleOption> streamCodec() {
               return BlockParticleOption.streamCodec(this);
            }
         }
      );
      TAB_KEY = ResourceKey.create(Registries.CREATIVE_MODE_TAB, id("main"));
   }
}
