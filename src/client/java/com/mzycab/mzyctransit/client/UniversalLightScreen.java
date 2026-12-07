package com.mzycab.mzyctransit.client;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mzycab.mzyctransit.MzycTransit;
import com.mzycab.mzyctransit.block.TrafficLightPlan;
import com.mzycab.mzyctransit.net.RawPayload;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.networking.v1.FriendlyByteBufs;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.block.Block;

public class UniversalLightScreen extends Screen {
   private static final int COMPACT_TILE = 26;
   private static final int COMPACT_GAP = 14;
   private static final int NAV_WIDTH = 20;
   private static final int NAV_HEIGHT = 18;
   private static final int BUTTON_HEIGHT = 18;
   private static final int BUTTON_ROW_Y = 14;
   private static final int BUTTON_ROW2_Y = 36;
   private static final TrafficLightPlan.Axis[] GROUP_AXIS = new TrafficLightPlan.Axis[]{
      TrafficLightPlan.Axis.NS, TrafficLightPlan.Axis.NS, TrafficLightPlan.Axis.EW, TrafficLightPlan.Axis.EW
   };
   private static final String[] BIG_LEFT = new String[]{
      ".....................",
      ".....................",
      ".....................",
      ".........#...........",
      "........###..........",
      ".......####..........",
      "......####...........",
      ".....####............",
      "....####.............",
      "...################..",
      "..####.############..",
      "...################..",
      "....####.............",
      ".....####............",
      "......####...........",
      ".......####..........",
      "........###..........",
      ".........#...........",
      ".....................",
      ".....................",
      "....................."
   };
   private static final String[] BIG_UTURN = new String[]{
      ".....................",
      ".....................",
      ".....................",
      ".....###########.....",
      ".....###########.....",
      ".....##.......##.....",
      ".....##.......##.....",
      ".....##.......##.....",
      ".....##.......##.....",
      ".....##.......##.....",
      ".########.....##.....",
      "..######......##.....",
      "...####.......##.....",
      "...####.......##.....",
      "....##........##.....",
      "..............##.....",
      "..............##.....",
      "..............##.....",
      "..............##.....",
      "..............##.....",
      "..............##....."
   };
   private static final String[] RING_COMPACT = ring(21, 9.5, 7.6);
   private static final String[] TRAM_BAR = bar(21, 4, 17, 9, 12);
   private static final String[][] COMPACT_SPRITES = new String[4][];
   private static final int TILE_FRAME = -4934476;
   private static final int TILE_HOVER = 872415231;
   private static final int ARROW_COLOUR = -1;
   private static final int[] STATIC_ROW_COLOURS = new int[]{-42406, -15842, -13250486};
   private static final Path CONFIG_PATH = FabricLoader.getInstance().getConfigDir().resolve("mzyctransit-client.json");
   private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
   private static final TrafficLightPlan.StraightStyle[] STRAIGHT_STYLES = TrafficLightPlan.StraightStyle.values();
   private static boolean offsetEnabled;
   private static TrafficLightPlan.StraightStyle straightStyle = TrafficLightPlan.StraightStyle.CIRCLE;
   private static int compactPreset = 1;
   private final BlockPos pos;
   private final Direction facing;
   private final Block origin;
   private final List<UniversalLightScreen.Tile> compactTiles = new ArrayList<>();
   private boolean needsRebuild;

   private static String[] bar(int size, int fromRow, int toRow, int fromColumn, int toColumn) {
      String[] sprite = new String[size];

      for (int row = 0; row < size; row++) {
         StringBuilder line = new StringBuilder(size);

         for (int column = 0; column < size; column++) {
            boolean filled = row >= fromRow && row < toRow && column >= fromColumn && column < toColumn;
            line.append((char)(filled ? '#' : '.'));
         }

         sprite[row] = line.toString();
      }

      return sprite;
   }

   private static String straightLabel(TrafficLightPlan.StraightStyle style) {
      return switch (style) {
         case CIRCLE -> "圆圈直行";
         case ARROW -> "箭头直行";
         case TRAM -> "电车直行";
      };
   }

   private static TrafficLightPlan.StraightStyle nextStraightStyle(TrafficLightPlan.StraightStyle style) {
      return STRAIGHT_STYLES[(style.ordinal() + 1) % STRAIGHT_STYLES.length];
   }

   private static void loadSettings() {
      if (Files.exists(CONFIG_PATH)) {
         try {
            JsonObject root = JsonParser.parseString(Files.readString(CONFIG_PATH, StandardCharsets.UTF_8)).getAsJsonObject();
            if (root.has("offset_enabled")) {
               offsetEnabled = root.get("offset_enabled").getAsBoolean();
            } else if (root.has("offset")) {
               offsetEnabled = !root.get("offset").getAsString().equals("north");
            }

            if (root.has("straight_style")) {
               straightStyle = TrafficLightPlan.StraightStyle.byId(root.get("straight_style").getAsString());
            }

            if (root.has("compact_preset")) {
               compactPreset = Math.min(Math.max(root.get("compact_preset").getAsInt(), 1), 7);
            }
         } catch (RuntimeException | IOException var1) {
            MzycTransit.LOGGER.warn("读取全能红绿灯界面设置失败，改用默认值", var1);
         }
      }
   }

   private static void saveSettings() {
      JsonObject root = new JsonObject();
      root.addProperty("offset_enabled", offsetEnabled);
      root.addProperty("straight_style", straightStyle.id());
      root.addProperty("compact_preset", compactPreset);

      try {
         Files.createDirectories(CONFIG_PATH.getParent());
         Files.writeString(CONFIG_PATH, GSON.toJson(root), StandardCharsets.UTF_8);
      } catch (IOException var2) {
         MzycTransit.LOGGER.warn("保存全能红绿灯界面设置失败", var2);
      }
   }

   public UniversalLightScreen(BlockPos pos, Direction facing, Block origin) {
      super(Component.translatable("screen.mzyctransit.universal_light"));
      this.pos = pos;
      this.facing = facing;
      this.origin = origin;
   }

   public boolean isPauseScreen() {
      return false;
   }

   public void extractBackground(GuiGraphicsExtractor guiGraphics, int mouseX, int mouseY, float partialTick) {
      guiGraphics.fill(0, 0, this.width, this.height, -1072689136);
   }

   protected void init() {
      this.rebuildLayout();
   }

   private void rebuildLayout() {
      this.clearWidgets();
      this.compactTiles.clear();
      int styleWidth = Math.max(56, this.widest("圆圈直行", "箭头直行", "电车直行", "偏移开启", "偏移关闭") + 16);
      int styleX = this.width - 4 - styleWidth;
      this.addRenderableWidget(Button.builder(Component.literal(this.offsetLabel()), pressed -> {
         offsetEnabled = !offsetEnabled;
         saveSettings();
         this.needsRebuild = true;
      }).bounds(styleX, 36, styleWidth, 18).build());
      this.addRenderableWidget(Button.builder(Component.literal(straightLabel(straightStyle)), pressed -> {
         straightStyle = nextStraightStyle(straightStyle);
         saveSettings();
         this.needsRebuild = true;
      }).bounds(styleX, 14, styleWidth, 18).build());
      this.rebuildCompact();
   }

   private void rebuildCompact() {
      int total = 146;
      int left = (this.width - total) / 2;
      int top = (this.height - 26) / 2;
      TrafficLightPlan.Function[] order = new TrafficLightPlan.Function[]{
         TrafficLightPlan.Function.UTURN, TrafficLightPlan.Function.LEFT, TrafficLightPlan.Function.STRAIGHT, TrafficLightPlan.Function.RIGHT
      };
      int group = groupOf(this.effectiveDirection());
      if (compactPreset == 7) {
         this.buildStaticGrid(group, order);
      } else if (this.pedestrianMode()) {
         this.compactTiles.add(new UniversalLightScreen.Tile((this.width - 26) / 2, top, compactPreset, group, TrafficLightPlan.Function.STRAIGHT, -1));
      } else {
         for (int i = 0; i < order.length; i++) {
            this.compactTiles.add(new UniversalLightScreen.Tile(left + i * 40, top, compactPreset, group, order[i], -1));
         }
      }

      int lastPage = this.lastPage();
      int navNextX = this.width - 4 - 20;
      int navPrevX = navNextX - 4 - 20;
      int navY = this.height - 4 - 18;
      this.addRenderableWidget(Button.builder(Component.literal("<"), pressed -> {
         compactPreset = compactPreset <= 1 ? lastPage : compactPreset - 1;
         saveSettings();
         this.needsRebuild = true;
      }).bounds(navPrevX, navY, 20, 18).build());
      this.addRenderableWidget(Button.builder(Component.literal(">"), pressed -> {
         compactPreset = compactPreset >= lastPage ? 1 : compactPreset + 1;
         saveSettings();
         this.needsRebuild = true;
      }).bounds(navNextX, navY, 20, 18).build());
   }

   private void buildStaticGrid(int group, TrafficLightPlan.Function[] order) {
      boolean pedestrian = this.pedestrianMode();
      TrafficLightPlan.Function[] functions = pedestrian ? new TrafficLightPlan.Function[]{TrafficLightPlan.Function.STRAIGHT} : order;
      int[] colors = pedestrian ? new int[]{0, 2} : new int[]{0, 1, 2};
      int gap = 10;
      int totalWidth = 26 * functions.length + gap * (functions.length - 1);
      int totalHeight = 26 * colors.length + gap * (colors.length - 1);
      int left = (this.width - totalWidth) / 2;
      int top = (this.height - totalHeight) / 2;

      for (int row = 0; row < colors.length; row++) {
         for (int column = 0; column < functions.length; column++) {
            this.compactTiles
               .add(new UniversalLightScreen.Tile(left + column * (26 + gap), top + row * (26 + gap), compactPreset, group, functions[column], colors[row]));
         }
      }
   }

   private int lastPage() {
      return 7;
   }

   public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
      if (this.needsRebuild) {
         this.needsRebuild = false;
         this.rebuildLayout();
      }

      super.extractRenderState(graphics, mouseX, mouseY, partialTick);
      graphics.centeredText(this.font, this.title, this.width / 2, 6, -1);
      UniversalLightScreen.Tile hovered = this.renderCompact(graphics, mouseX, mouseY);
      String facingText = "朝向：" + this.chinese(this.presentedFacing()) + "/偏移：" + this.chinese(this.effectiveDirection());
      graphics.text(this.font, facingText, this.width - 4 - this.font.width(facingText), 4, -1, true);
      if (hovered != null) {
         Block block = this.previewLight(hovered);
         if (block != null) {
            graphics.setTooltipForNextFrame(this.font, block.getName(), mouseX, mouseY);
         }
      }
   }

   private Block previewLight(UniversalLightScreen.Tile tile) {
      if (tile.isStatic()) {
         if (this.origin == MzycTransit.TRAFFIC_LIGHT_R2) {
            return MzycTransit.r2StaticLight(tile.color() == 0 ? 0 : 1);
         } else {
            int variant = MzycTransit.staticVariant(tile.function(), this.styleOf(tile.function()));
            if (this.origin == MzycTransit.TRAFFIC_LIGHT_H10) {
               return MzycTransit.h10StaticLight(variant, tile.color());
            } else {
               return this.origin == MzycTransit.TRAFFIC_LIGHT_C5
                  ? MzycTransit.c5StaticLight(variant, tile.color())
                  : MzycTransit.staticLight(variant, tile.color());
            }
         }
      } else {
         TrafficLightPlan.Function function = tile.function();
         TrafficLightPlan.Axis axis = GROUP_AXIS[tile.group()];
         TrafficLightPlan.StraightStyle style = this.styleOf(function);
         if (tile.preset() == 6) {
            if (this.origin == MzycTransit.TRAFFIC_LIGHT_R2) {
               return MzycTransit.r2Phase6Light(axis);
            } else {
               int family = this.origin == MzycTransit.TRAFFIC_LIGHT_H10 ? 2 : (this.origin == MzycTransit.TRAFFIC_LIGHT_C5 ? 1 : 0);
               return MzycTransit.phase6Light(function, axis, style, family);
            }
         } else if (this.origin == MzycTransit.TRAFFIC_LIGHT_R2) {
            return MzycTransit.r2PlanLight(tile.preset(), axis);
         } else if (this.origin == MzycTransit.TRAFFIC_LIGHT_C5) {
            return MzycTransit.yellowPlanLight(tile.preset(), function, axis, style);
         } else {
            return this.origin == MzycTransit.TRAFFIC_LIGHT_H10
               ? MzycTransit.h10PlanLight(tile.preset(), function, axis, style)
               : MzycTransit.planLight(tile.preset(), function, axis, style);
         }
      }
   }

   private UniversalLightScreen.Tile renderCompact(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
      UniversalLightScreen.Tile hovered = null;
      int top = this.compactTiles.isEmpty() ? this.height / 2 : this.compactTiles.get(0).y();
      graphics.centeredText(this.font, this.pageLabel(), this.width / 2, top - 16, -1);

      for (UniversalLightScreen.Tile tile : this.compactTiles) {
         outline(graphics, tile.x(), tile.y(), 26, 26, -4934476);
         boolean hover = tile.contains((double)mouseX, (double)mouseY, 26);
         if (hover) {
            graphics.fill(tile.x() + 1, tile.y() + 1, tile.x() + 26 - 1, tile.y() + 26 - 1, 872415231);
            hovered = tile;
         }

         String[] sprite = this.tileSprite(tile);
         this.drawSprite(
            graphics,
            sprite,
            tile.x() + (26 - sprite[0].length()) / 2,
            tile.y() + (26 - sprite.length) / 2,
            1,
            tile.isStatic() ? STATIC_ROW_COLOURS[tile.color()] : -1
         );
      }

      return hovered;
   }

   private String pageLabel() {
      return "相位" + compactPreset;
   }

   private int widest(String... labels) {
      int max = 0;

      for (String label : labels) {
         max = Math.max(max, this.font.width(label));
      }

      return max;
   }

   private String offsetLabel() {
      return offsetEnabled ? "偏移开启" : "偏移关闭";
   }

   private String chinese(Direction direction) {
      return switch (direction) {
         case NORTH -> "北";
         case SOUTH -> "南";
         case WEST -> "西";
         default -> "东";
      };
   }

   private boolean pedestrianMode() {
      return this.origin == MzycTransit.TRAFFIC_LIGHT_R2;
   }

   private Direction presentedFacing() {
      return this.facing.getOpposite();
   }

   private TrafficLightPlan.StraightStyle styleOf(TrafficLightPlan.Function function) {
      if (this.pedestrianMode()) {
         return TrafficLightPlan.StraightStyle.CIRCLE;
      } else {
         return function == TrafficLightPlan.Function.STRAIGHT ? straightStyle : TrafficLightPlan.StraightStyle.CIRCLE;
      }
   }

   private String[] tileSprite(UniversalLightScreen.Tile tile) {
      if (this.pedestrianMode()) {
         return RING_COMPACT;
      } else if (tile.function() == TrafficLightPlan.Function.STRAIGHT) {
         return switch (straightStyle) {
            case CIRCLE -> RING_COMPACT;
            case ARROW -> COMPACT_SPRITES[TrafficLightPlan.Function.STRAIGHT.ordinal()];
            case TRAM -> TRAM_BAR;
         };
      } else {
         return COMPACT_SPRITES[tile.function().ordinal()];
      }
   }

   private Direction effectiveDirection() {
      int base = switch (this.presentedFacing()) {
         case NORTH -> 0;
         case SOUTH -> 2;
         default -> 3;
         case EAST -> 1;
      };

      return switch ((base + (offsetEnabled ? 1 : 0)) % 4) {
         case 0 -> Direction.NORTH;
         case 1 -> Direction.EAST;
         case 2 -> Direction.SOUTH;
         default -> Direction.WEST;
      };
   }

   private static int groupOf(Direction direction) {
      return switch (direction) {
         case NORTH -> 0;
         case SOUTH -> 1;
         case WEST -> 2;
         default -> 3;
      };
   }

   private void drawSprite(GuiGraphicsExtractor graphics, String[] sprite, int originX, int originY, int scale, int colour) {
      int height = sprite.length;
      int width = sprite[0].length();

      for (int row = 0; row < height; row++) {
         String pixels = sprite[row];

         for (int column = 0; column < width; column++) {
            if (pixels.charAt(column) == '#') {
               graphics.fill(originX + column * scale, originY + row * scale, originX + (column + 1) * scale, originY + (row + 1) * scale, colour);
            }
         }
      }
   }

   public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
      double mouseX = event.x();
      double mouseY = event.y();
      if (event.button() == 1) {
         for (UniversalLightScreen.Tile tile : this.compactTiles) {
            if (tile.contains(mouseX, mouseY, 26)) {
               this.sendSelection(tile);
               this.onClose();
               return true;
            }
         }
      }

      return super.mouseClicked(event, doubleClick);
   }

   private void sendSelection(UniversalLightScreen.Tile tile) {
      TrafficLightPlan.StraightStyle style = this.styleOf(tile.function());
      int variant = tile.isStatic() ? MzycTransit.staticVariant(tile.function(), style) : -1;
      FriendlyByteBuf buf = FriendlyByteBufs.create();
      buf.writeBlockPos(this.pos);
      buf.writeVarInt(tile.preset());
      buf.writeVarInt(tile.function().ordinal());
      buf.writeVarInt(GROUP_AXIS[tile.group()].ordinal());
      buf.writeVarInt(style.ordinal());
      buf.writeVarInt(variant);
      buf.writeVarInt(tile.color());
      ClientPlayNetworking.send(RawPayload.of(MzycTransit.REPLACE_LIGHT_CHANNEL, buf));
   }

   private static String[] ring(int size, double outer, double inner) {
      double centre = (double)(size - 1) / 2.0;
      String[] sprite = new String[size];

      for (int row = 0; row < size; row++) {
         StringBuilder line = new StringBuilder(size);

         for (int column = 0; column < size; column++) {
            double dx = (double)column - centre;
            double dy = (double)row - centre;
            double distance = Math.sqrt(dx * dx + dy * dy);
            line.append((char)(distance <= outer && distance >= inner ? '#' : '.'));
         }

         sprite[row] = line.toString();
      }

      return sprite;
   }

   private static void outline(GuiGraphicsExtractor graphics, int x, int y, int width, int height, int colour) {
      graphics.fill(x, y, x + width, y + 1, colour);
      graphics.fill(x, y + height - 1, x + width, y + height, colour);
      graphics.fill(x, y, x + 1, y + height, colour);
      graphics.fill(x + width - 1, y, x + width, y + height, colour);
   }

   private static String[] mirrorX(String[] sprite) {
      String[] mirrored = new String[sprite.length];

      for (int row = 0; row < sprite.length; row++) {
         mirrored[row] = new StringBuilder(sprite[row]).reverse().toString();
      }

      return mirrored;
   }

   private static String[] rotateCW(String[] sprite) {
      int height = sprite.length;
      int width = sprite[0].length();
      String[] rotated = new String[width];

      for (int column = 0; column < width; column++) {
         StringBuilder row = new StringBuilder(height);

         for (int line = height - 1; line >= 0; line--) {
            row.append(sprite[line].charAt(column));
         }

         rotated[column] = row.toString();
      }

      return rotated;
   }

   static {
      COMPACT_SPRITES[TrafficLightPlan.Function.STRAIGHT.ordinal()] = rotateCW(BIG_LEFT);
      COMPACT_SPRITES[TrafficLightPlan.Function.LEFT.ordinal()] = BIG_LEFT;
      COMPACT_SPRITES[TrafficLightPlan.Function.RIGHT.ordinal()] = mirrorX(BIG_LEFT);
      COMPACT_SPRITES[TrafficLightPlan.Function.UTURN.ordinal()] = BIG_UTURN;
      loadSettings();
   }

   private static record Tile(int x, int y, int preset, int group, TrafficLightPlan.Function function, int color) {
      boolean isStatic() {
         return this.color >= 0;
      }

      boolean contains(double mouseX, double mouseY, int size) {
         return mouseX >= (double)this.x && mouseX < (double)(this.x + size) && mouseY >= (double)this.y && mouseY < (double)(this.y + size);
      }
   }
}
