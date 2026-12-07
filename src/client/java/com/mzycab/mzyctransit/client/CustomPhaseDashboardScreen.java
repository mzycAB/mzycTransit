package com.mzycab.mzyctransit.client;

import com.mzycab.mzyctransit.block.Display;
import com.mzycab.mzyctransit.block.GreenFlash;
import com.mzycab.mzyctransit.block.TrafficLightC3Block;
import com.mzycab.mzyctransit.block.TrafficLightPlan;
import com.mzycab.mzyctransit.block.TrafficLightPlanBlock;
import com.mzycab.mzyctransit.block.TrafficLightR2PlanBlock;
import com.mzycab.mzyctransit.traffic.CustomPhaseJunction;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkSource;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.status.ChunkStatus;

public class CustomPhaseDashboardScreen extends Screen {
   private static final int PANEL = 144;
   private static final int LIST_Y = 20;
   private static final int LIST_TOP = 44;
   private static final int ROW_HEIGHT = 20;
   private static final int HEADER_Y = 22;
   private static final int ARGB_PANEL = -15592942;
   private static final int ARGB_WHITE = -1;
   private static final int ARGB_GREEN = -13250486;
   private static final int ARGB_RED = -1951174;
   private static final int ARGB_AMBER = -15842;
   private static final int ARGB_GRAY = -4210753;
   private static final int DEFAULT_COLOR = 8421504;
   private static final int POPUP_WIDTH = 62;
   private static final int POPUP_ROW = 18;
   private static final int POPUP_ROWS = 4;
   private static final int SCAN_HALF = 128;
   private static final int NEARBY_HALF = 48;
   private static final double SCALE_LOWER_LIMIT = 0.0078125;
   private static final double SCALE_UPPER_LIMIT = 64.0;
   private static final Identifier ICON_FIND = icon("icon_find");
   private static final Identifier ICON_FIND_HOVERED = icon("icon_find_highlighted");
   private static final Identifier ICON_DRAW_AREA = icon("icon_draw_area");
   private static final Identifier ICON_DRAW_AREA_HOVERED = icon("icon_draw_area_highlighted");
   private static final Identifier ICON_EDIT = icon("icon_edit");
   private static final Identifier ICON_EDIT_HOVERED = icon("icon_edit_highlighted");
   private static final Identifier ICON_DELETE = icon("icon_delete");
   private static final Identifier ICON_DELETE_HOVERED = icon("icon_delete_highlighted");
   private static final Identifier ICON_LEFT = icon("icon_left");
   private static final Identifier ICON_LEFT_HOVERED = icon("icon_left_highlighted");
   private static final Identifier ICON_RIGHT = icon("icon_right");
   private static final Identifier ICON_RIGHT_HOVERED = icon("icon_right_highlighted");
   private final BlockPos boardPos;
   private CustomPhaseDashboardScreen.Mode mode = CustomPhaseDashboardScreen.Mode.JUNCTIONS;
   private final MapTerrain terrain = new MapTerrain();
   private Button tabJunctions;
   private Button buttonAdd;
   private Button buttonDone;
   private Button buttonCancel;
   private Button buttonZoomIn;
   private Button buttonZoomOut;
   private Button buttonPrev;
   private Button buttonNext;
   private Button buttonColor;
   private EditBox nameField;
   private EditBox secondsField;
   private EditBox searchField;
   private String search = "";
   private CustomPhaseJunction draft;
   private boolean draftExisting;
   private CustomPhaseJunction selected;
   private CustomPhaseJunction.Phase phaseDraft;
   private int phaseIndex = -1;
   private int color = 8421504;
   private boolean hasRect;
   private boolean draggingRect;
   private int dragStartX;
   private int dragStartZ;
   private int dragEndX;
   private int dragEndZ;
   private boolean pressInMap;
   private boolean pressDragged;
   private boolean panning;
   private double pressX;
   private double pressY;
   private CustomPhaseDashboardScreen.LightMark pressLight;
   private boolean popupVisible;
   private double popupX;
   private double popupY;
   private CustomPhaseDashboardScreen.LightMark popupLight;
   private int popupRows = 4;
   private double scale = 1.0;
   private double centerX;
   private double centerZ;
   private final Map<Long, CustomPhaseDashboardScreen.LightMark> lights = new LinkedHashMap<>();
   private final Map<Long, CustomPhaseDashboardScreen.LightMark> allLights = new LinkedHashMap<>();
   private long allLightsSignature = Long.MIN_VALUE;
   private int lightsChunkX = Integer.MIN_VALUE;
   private int lightsChunkZ = Integer.MIN_VALUE;
   private final Map<Long, Integer> liveColorCache = new HashMap<>();
   private long liveColorCacheTick = Long.MIN_VALUE;
   private int liveColorCacheLightCount = -1;
   private final List<CustomPhaseDashboardScreen.Entry> entries = new ArrayList<>();
   private long listSignature = Long.MIN_VALUE;
   private String listSignatureMode = "";
   private int page;
   private int totalPages = 1;
   private int hoverRow = -1;
   private int seenRevision = -1;

   public CustomPhaseDashboardScreen(BlockPos boardPos) {
      super(Component.literal("自定义相位"));
      this.boardPos = boardPos;
      LocalPlayer player = Minecraft.getInstance().player;
      if (player != null) {
         this.centerX = player.getX();
         this.centerZ = player.getZ();
      }
   }

   private static Identifier icon(String name) {
      return Identifier.fromNamespaceAndPath("mzyctransit", "textures/gui/" + name + ".png");
   }

   protected void init() {
      int height = this.height;
      int bottomRow = height - 20;
      this.tabJunctions = (Button)this.addRenderableWidget(
         Button.builder(Component.literal("路口"), button -> this.switchTab(CustomPhaseDashboardScreen.Mode.JUNCTIONS)).bounds(0, 0, 48, 20).build()
      );
      this.buttonAdd = (Button)this.addRenderableWidget(Button.builder(Component.literal("新建路口"), button -> this.onAdd()).bounds(0, bottomRow, 144, 20).build());
      this.buttonDone = (Button)this.addRenderableWidget(Button.builder(Component.literal("完成"), button -> this.onDone()).bounds(0, bottomRow, 144, 20).build());
      this.buttonCancel = (Button)this.addRenderableWidget(
         Button.builder(Component.literal("取消"), button -> this.onCancel()).bounds(0, bottomRow - 22, 144, 20).build()
      );
      this.buttonZoomIn = (Button)this.addRenderableWidget(
         Button.builder(Component.literal("+"), button -> this.zoom(1.0, 144.0 + (double)this.mapWidth() / 2.0, (double)height / 2.0))
            .bounds(this.width - 40, bottomRow - 20, 20, 20)
            .build()
      );
      this.buttonZoomOut = (Button)this.addRenderableWidget(
         Button.builder(Component.literal("-"), button -> this.zoom(-1.0, 144.0 + (double)this.mapWidth() / 2.0, (double)height / 2.0))
            .bounds(this.width - 20, bottomRow - 20, 20, 20)
            .build()
      );
      this.buttonPrev = (Button)this.addRenderableWidget(Button.builder(Component.empty(), button -> this.setPage(this.page - 1)).bounds(0, 22, 20, 20).build());
      this.buttonNext = (Button)this.addRenderableWidget(
         Button.builder(Component.empty(), button -> this.setPage(this.page + 1)).bounds(60, 22, 20, 20).build()
      );
      this.buttonColor = (Button)this.addRenderableWidget(Button.builder(Component.empty(), button -> this.openColor()).bounds(50, height - 42, 44, 20).build());
      this.nameField = (EditBox)this.addRenderableWidget(new EditBox(this.font, 2, height - 64, 140, 20, Component.literal("名字")));
      this.nameField.setMaxLength(24);
      this.nameField.setHint(Component.literal("名字"));
      this.nameField.setResponder(text -> {
         if (this.phaseDraft != null) {
            this.phaseDraft.setName(text);
         } else if (this.draft != null) {
            this.draft.setName(text);
         }
      });
      this.secondsField = (EditBox)this.addRenderableWidget(new EditBox(this.font, 2, height - 42, 44, 20, Component.literal("秒")));
      this.secondsField.setMaxLength(4);
      this.secondsField.setHint(Component.literal("秒"));
      this.secondsField.setResponder(text -> {
         if (!text.matches("\\d*")) {
            String cleaned = text.replaceAll("[^0-9]", "");
            this.secondsField.setValue(cleaned);
         } else {
            if (this.phaseDraft != null && !text.isEmpty()) {
               try {
                  this.phaseDraft.setSeconds(Integer.parseInt(text));
               } catch (NumberFormatException var3) {
               }
            }
         }
      });
      this.searchField = (EditBox)this.addRenderableWidget(new EditBox(this.font, 82, 22, 60, 20, Component.literal("")));
      this.searchField.setMaxLength(256);
      this.searchField.setHint(Component.literal("搜索"));
      this.searchField.setResponder(text -> {
         if (!this.search.equals(text)) {
            this.search = text;
            this.listSignature = Long.MIN_VALUE;
            this.refreshList();
         }
      });
      this.searchField.setValue(this.search);
      if (this.phaseDraft != null) {
         this.nameField.setValue(this.phaseDraft.name());
         this.secondsField.setValue(Integer.toString(this.phaseDraft.seconds()));
      } else if (this.draft != null) {
         this.nameField.setValue(this.draft.name());
      }

      this.listSignature = Long.MIN_VALUE;
      this.layout();
   }

   private void layout() {
      int height = this.height;
      boolean phaseFields = this.mode == CustomPhaseDashboardScreen.Mode.CREATE_PHASE || this.mode == CustomPhaseDashboardScreen.Mode.EDIT_PHASE;
      boolean junctionFields = this.mode == CustomPhaseDashboardScreen.Mode.DRAW_JUNCTION;
      boolean fields = phaseFields || junctionFields;
      this.tabJunctions.active = this.mode != CustomPhaseDashboardScreen.Mode.JUNCTIONS;
      this.buttonAdd.visible = this.mode == CustomPhaseDashboardScreen.Mode.JUNCTIONS || this.mode == CustomPhaseDashboardScreen.Mode.PHASES;
      this.buttonAdd.setMessage(Component.literal(this.mode == CustomPhaseDashboardScreen.Mode.PHASES ? "新建相位" : "新建路口"));
      this.buttonDone.visible = this.mode == CustomPhaseDashboardScreen.Mode.PHASES || fields;
      this.buttonDone.setMessage(Component.literal(phaseFields ? "保存相位" : "完成"));
      this.buttonCancel.visible = junctionFields;
      this.nameField.visible = fields;
      this.secondsField.visible = phaseFields;
      this.buttonColor.visible = fields;
      setBounds(this.tabJunctions, 0, 0, 48, 20);
      if (this.mode == CustomPhaseDashboardScreen.Mode.PHASES) {
         setBounds(this.buttonAdd, 0, height - 42, 144, 20);
      } else {
         setBounds(this.buttonAdd, 0, height - 20, 144, 20);
      }

      setBounds(this.buttonDone, 0, height - 20, 144, 20);
      setBounds(this.buttonCancel, 0, height - 42, 144, 20);
      setBounds(this.buttonZoomIn, this.width - 40, height - 40, 20, 20);
      setBounds(this.buttonZoomOut, this.width - 20, height - 40, 20, 20);
      setBounds(this.nameField, 2, height - 64, 140, 20);
      setBounds(this.secondsField, 2, height - 42, 44, 20);
      setBounds(this.buttonColor, 50, height - 42, 44, 20);
      setBounds(this.buttonPrev, 0, 22, 20, 20);
      setBounds(this.buttonNext, 60, 22, 20, 20);
      setBounds(this.searchField, 82, 22, 60, 20);
      if (phaseFields) {
         setBounds(this.nameField, 2, height - 64, 92, 20);
         setBounds(this.secondsField, 96, height - 64, 44, 20);
         setBounds(this.buttonColor, 2, height - 42, 44, 20);
      } else if (junctionFields) {
         setBounds(this.nameField, 2, height - 64, 92, 20);
         setBounds(this.buttonColor, 98, height - 64, 44, 20);
      }

      this.refreshList();
   }

   private static void setBounds(AbstractWidget widget, int x, int y, int width, int height) {
      widget.setX(x);
      widget.setY(y);
      widget.setWidth(width);
      widget.setHeight(height);
   }

   private int listHeight() {
      boolean fields = this.mode == CustomPhaseDashboardScreen.Mode.CREATE_PHASE
         || this.mode == CustomPhaseDashboardScreen.Mode.EDIT_PHASE
         || this.mode == CustomPhaseDashboardScreen.Mode.DRAW_JUNCTION;
      if (fields) {
         return this.height - 92;
      } else {
         return this.mode == CustomPhaseDashboardScreen.Mode.PHASES ? this.height - 80 : this.height - 56;
      }
   }

   private int itemsToShow() {
      return Math.max(1, (this.listHeight() - 24) / 20);
   }

   public void extractRenderState(GuiGraphicsExtractor guiGraphics, int mouseX, int mouseY, float partialTick) {
      this.renderMap(guiGraphics, mouseX, mouseY);
      guiGraphics.fill(0, 0, 144, this.height, -15592942);
      this.drawOverlayTexts(guiGraphics);
      if (this.popupVisible && this.isPhaseEditing()) {
         this.drawPopup(guiGraphics);
      }

      this.drawList(guiGraphics, mouseX, mouseY);
      super.extractRenderState(guiGraphics, mouseX, mouseY, partialTick);
      this.drawPageArrows(guiGraphics, mouseX, mouseY);
      this.drawColorBlock(guiGraphics);
   }

   private void renderMap(GuiGraphicsExtractor guiGraphics, int mouseX, int mouseY) {
      int mapWidth = this.mapWidth();
      guiGraphics.fill(144, 0, this.width, this.height, -16777216);
      guiGraphics.enableScissor(144, 0, this.width, this.height);
      this.terrain.draw(guiGraphics, this.scale, this.centerX, this.centerZ, 144, 0, mapWidth, this.height);
      this.drawPlayerSymbol(guiGraphics);
      boolean phaseEditing = this.isPhaseEditing();
      List<CustomPhaseJunction> junctions = CustomPhaseClientData.junctions();

      for (CustomPhaseJunction junction : junctions) {
         this.drawMapRect(guiGraphics, junction.minX(), junction.minZ(), junction.maxX() + 1, junction.maxZ() + 1, 1073741824 | junction.color());
         this.drawMapOutline(guiGraphics, junction.minX(), junction.minZ(), junction.maxX() + 1, junction.maxZ() + 1, 0xFF000000 | junction.color());
      }

      if (this.selected != null) {
         this.drawMapOutline(guiGraphics, this.selected.minX(), this.selected.minZ(), this.selected.maxX() + 1, this.selected.maxZ() + 1, -1);
      }

      if (this.hasRect && this.draft != null) {
         this.drawMapRect(guiGraphics, this.draft.minX(), this.draft.minZ(), this.draft.maxX() + 1, this.draft.maxZ() + 1, 1442840575);
         this.drawMapOutline(guiGraphics, this.draft.minX(), this.draft.minZ(), this.draft.maxX() + 1, this.draft.maxZ() + 1, -1);
      }

      if (phaseEditing) {
         this.ensureAllLights();

         for (CustomPhaseDashboardScreen.LightMark light : this.allLights.values()) {
            long key = CustomPhaseJunction.columnKey(light.x(), light.z());
            boolean controllable = this.lights.containsKey(key);
            boolean hovered = controllable && !this.popupVisible && this.lightContains(light, (double)mouseX, (double)mouseY);
            int markerColor = controllable && this.phaseDraft != null
               ? this.phaseColor(this.phaseDraft.stateOf(key), light.pedestrian())
               : this.liveLightColor(light);
            this.drawLightMarker(guiGraphics, light, markerColor, hovered);
         }
      } else {
         this.ensureAllLights();

         for (CustomPhaseDashboardScreen.LightMark light : this.allLights.values()) {
            this.drawLightMarker(guiGraphics, light, this.liveLightColor(light), false);
         }
      }

      guiGraphics.disableScissor();

      for (CustomPhaseJunction junction : junctions) {
         int screenX = (int)this.projectX((double)junction.minX());
         int screenY = (int)this.projectY((double)junction.minZ());
         if (screenX > 144 && screenX < this.width - 8 && screenY > 2 && screenY < this.height - 12) {
            guiGraphics.text(this.font, junction.name(), screenX + 2, screenY + 2, -1, true);
         }
      }

      LocalPlayer player = Minecraft.getInstance().player;
      if (player != null) {
         double cursorX = ((double)(mouseX - 144) - (double)this.mapWidth() / 2.0) / this.scale + this.centerX;
         double cursorZ = ((double)mouseY - (double)this.height / 2.0) / this.scale + this.centerZ;
         String text = String.format(Locale.ROOT, "(%.1f, %.1f)", cursorX, cursorZ);
         guiGraphics.text(this.font, text, this.width - 6 - this.font.width(text), 6, -1, false);
      }
   }

   private void drawPlayerSymbol(GuiGraphicsExtractor guiGraphics) {
      LocalPlayer player = Minecraft.getInstance().player;
      if (player != null) {
         double x = this.projectX(player.getX());
         double y = this.projectY(player.getZ());
         if (!(x < 140.0) && !(x > (double)(this.width + 4)) && !(y < -4.0) && !(y > (double)(this.height + 4))) {
            fill(guiGraphics, Math.max(144.0, x - 2.0), y - 3.0, Math.min((double)this.width, x + 2.0), y + 3.0, -1);
            fill(guiGraphics, Math.max(144.0, x - 3.0), y - 2.0, Math.min((double)this.width, x + 3.0), y + 2.0, -1);
            fill(guiGraphics, Math.max(144.0, x - 2.0), y - 2.0, Math.min((double)this.width, x + 2.0), y + 2.0, -12409356);
         }
      }
   }

   private void drawOverlayTexts(GuiGraphicsExtractor guiGraphics) {
      boolean phaseEditing = this.isPhaseEditing();
      if (!phaseEditing) {
         guiGraphics.text(this.font, "灯位 " + this.allLights.size(), this.width - 62, 4, -4473925, true);
      }

      if (this.mode == CustomPhaseDashboardScreen.Mode.DRAW_JUNCTION && this.hasRect && this.draft != null) {
         guiGraphics.text(this.font, this.draft.name() + " " + this.draft.width() + "×" + this.draft.depth(), 150, this.height - 32, -1, true);
      }

      if (phaseEditing && this.lights.isEmpty()) {
         guiGraphics.text(this.font, "本路口范围内没有找到相位 5 的灯头（车道灯或人行灯）", 150, this.height - 48, -32640, true);
      }
   }

   private void drawColorBlock(GuiGraphicsExtractor guiGraphics) {
      if (this.buttonColor.visible) {
         int x = this.buttonColor.getX();
         int y = this.buttonColor.getY();
         guiGraphics.fill(x - 1, y - 1, x + this.buttonColor.getWidth() + 1, y + this.buttonColor.getHeight() + 1, 0xFF000000 | this.color & 16777215);
      }
   }

   private void drawList(GuiGraphicsExtractor guiGraphics, int mouseX, int mouseY) {
      int x = 0;
      int y = 20;
      int width = 144;
      guiGraphics.centeredText(this.font, this.page + 1 + "/" + this.totalPages, 40, 28, -1);
      this.hoverRow = this.hoverRowAt((double)mouseX, (double)mouseY);
      int items = this.itemsToShow();

      for (int i = 0; i < items; i++) {
         int index = i + items * this.page;
         if (index >= this.entries.size()) {
            break;
         }

         CustomPhaseDashboardScreen.Entry entry = this.entries.get(index);
         int drawY = 20 * i + 6 + 24;
         int top = 20 + drawY;
         guiGraphics.fill(6, top, 14, top + 8, 0xFF000000 | entry.color());
         String text = entry.label();
         int textWidth = this.font.width(text);
         int available = 124;
         guiGraphics.pose().pushMatrix();
         guiGraphics.pose().translate(20.0F, 0.0F);
         if (textWidth > 124) {
            guiGraphics.pose().scale(124.0F / (float)textWidth, 1.0F);
         }

         guiGraphics.text(this.font, text, 0, top, -1, false);
         guiGraphics.pose().popMatrix();
      }

      if (this.hoverRow >= 0) {
         this.drawRowIcons(guiGraphics, 20 + this.hoverRow * 20 + 24, mouseX, this.hoverRow >= 0 && this.entries.get(this.hoverRow).junction());
      }
   }

   private void drawRowIcons(GuiGraphicsExtractor guiGraphics, int top, int mouseX, boolean junction) {
      if (junction) {
         this.drawIcon(guiGraphics, ICON_FIND, ICON_FIND_HOVERED, 64, top, mouseX);
         this.drawIcon(guiGraphics, ICON_DRAW_AREA, ICON_DRAW_AREA_HOVERED, 84, top, mouseX);
         this.drawIcon(guiGraphics, ICON_EDIT, ICON_EDIT_HOVERED, 104, top, mouseX);
      } else {
         this.drawIcon(guiGraphics, ICON_EDIT, ICON_EDIT_HOVERED, 104, top, mouseX);
      }

      this.drawIcon(guiGraphics, ICON_DELETE, ICON_DELETE_HOVERED, 124, top, mouseX);
   }

   private void drawIcon(GuiGraphicsExtractor guiGraphics, Identifier normal, Identifier hovered, int x, int y, int mouseX) {
      boolean over = mouseX >= x && mouseX < x + 20;
      guiGraphics.blit(over ? hovered : normal, x, y, x + 20, y + 20, 0.0F, 1.0F, 0.0F, 1.0F);
   }

   private void drawPageArrows(GuiGraphicsExtractor guiGraphics, int mouseX, int mouseY) {
      boolean hoverPrev = this.buttonPrev.active
         && mouseX >= this.buttonPrev.getX()
         && mouseX < this.buttonPrev.getX() + 20
         && mouseY >= this.buttonPrev.getY()
         && mouseY < this.buttonPrev.getY() + 20;
      boolean hoverNext = this.buttonNext.active
         && mouseX >= this.buttonNext.getX()
         && mouseX < this.buttonNext.getX() + 20
         && mouseY >= this.buttonNext.getY()
         && mouseY < this.buttonNext.getY() + 20;
      guiGraphics.blit(
         hoverPrev ? ICON_LEFT_HOVERED : ICON_LEFT,
         this.buttonPrev.getX(),
         this.buttonPrev.getY(),
         this.buttonPrev.getX() + 20,
         this.buttonPrev.getY() + 20,
         0.0F,
         1.0F,
         0.0F,
         1.0F
      );
      guiGraphics.blit(
         hoverNext ? ICON_RIGHT_HOVERED : ICON_RIGHT,
         this.buttonNext.getX(),
         this.buttonNext.getY(),
         this.buttonNext.getX() + 20,
         this.buttonNext.getY() + 20,
         0.0F,
         1.0F,
         0.0F,
         1.0F
      );
   }

   private int hoverRowAt(double mouseX, double mouseY) {
      if (!(mouseX < 0.0) && !(mouseX >= 144.0) && !(mouseY < 44.0) && !(mouseY >= (double)(44 + 20 * this.itemsToShow()))) {
         int index = (int)((mouseY - 44.0) / 20.0);
         return index + this.itemsToShow() * this.page < this.entries.size() ? index : -1;
      } else {
         return -1;
      }
   }

   private boolean handleListClick(double mouseX, double mouseY) {
      int row = this.hoverRowAt(mouseX, mouseY);
      if (row < 0) {
         return false;
      } else {
         CustomPhaseDashboardScreen.Entry entry = this.entries.get(row + this.itemsToShow() * this.page);
         boolean junction = entry.junction();
         if (junction && mouseX >= 64.0 && mouseX < 84.0) {
            this.onFind(entry);
         } else if (junction && mouseX >= 84.0 && mouseX < 104.0) {
            this.onEdit(entry);
         } else if (mouseX >= 104.0 && mouseX < 124.0) {
            if (junction) {
               this.onDrawArea(entry);
            } else {
               this.onEdit(entry);
            }
         } else {
            if (!(mouseX >= 124.0)) {
               return false;
            }

            this.onDelete(entry);
         }

         return true;
      }
   }

   private void setPage(int newPage) {
      this.page = Math.max(0, Math.min(this.totalPages - 1, newPage));
      this.buttonPrev.active = this.page > 0;
      this.buttonNext.active = this.page < this.totalPages - 1;
   }

   private long listSignature() {
      long hash = 1469598103934665603L;
      hash = (hash ^ (long)this.mode.ordinal()) * 1099511628211L;
      hash = (hash ^ (long)this.search.hashCode()) * 1099511628211L;
      if (this.mode != CustomPhaseDashboardScreen.Mode.JUNCTIONS && this.mode != CustomPhaseDashboardScreen.Mode.DRAW_JUNCTION) {
         if (this.selected != null) {
            hash = (hash ^ (long)this.selected.id()) * 1099511628211L;

            for (CustomPhaseJunction.Phase phase : this.selected.phases()) {
               hash = (hash ^ (long)phase.name().hashCode()) * 1099511628211L;
               hash = (hash ^ (long)phase.seconds()) * 1099511628211L;
               hash = (hash ^ (long)phase.color()) * 1099511628211L;
            }
         }
      } else {
         for (CustomPhaseJunction junction : CustomPhaseClientData.junctions()) {
            hash = (hash ^ (long)junction.id()) * 1099511628211L;
            hash = (hash ^ (long)junction.name().hashCode()) * 1099511628211L;
            hash = (hash ^ (long)junction.color()) * 1099511628211L;
         }
      }

      return hash;
   }

   private void refreshList() {
      this.syncSelectedFromServer();
      String modeKey = this.mode + "|" + this.search;
      long signature = this.listSignature();
      if (signature != this.listSignature || !modeKey.equals(this.listSignatureMode)) {
         this.listSignature = signature;
         this.listSignatureMode = modeKey;
         this.entries.clear();
         if (this.mode != CustomPhaseDashboardScreen.Mode.JUNCTIONS && this.mode != CustomPhaseDashboardScreen.Mode.DRAW_JUNCTION) {
            if (this.selected != null) {
               List<CustomPhaseJunction.Phase> phases = this.selected.phases();

               for (int i = 0; i < phases.size(); i++) {
                  CustomPhaseJunction.Phase phase = phases.get(i);
                  if (this.search.isEmpty() || phase.name().toLowerCase(Locale.ENGLISH).contains(this.search.toLowerCase(Locale.ENGLISH))) {
                     this.entries
                        .add(new CustomPhaseDashboardScreen.Entry(0L, i, i + 1 + ". " + phase.name() + " " + phase.seconds() + "s", phase.color(), false));
                  }
               }
            }
         } else {
            for (CustomPhaseJunction junction : CustomPhaseClientData.junctions()) {
               if (this.search.isEmpty() || junction.name().toLowerCase(Locale.ENGLISH).contains(this.search.toLowerCase(Locale.ENGLISH))) {
                  this.entries.add(new CustomPhaseDashboardScreen.Entry((long)junction.id(), -1, junction.name(), junction.color(), true));
               }
            }
         }

         int items = this.itemsToShow();
         this.totalPages = this.entries.isEmpty() ? 1 : (int)Math.ceil((double)this.entries.size() / (double)items);
         this.setPage(this.page);
      }
   }

   private void syncSelectedFromServer() {
      int revision = CustomPhaseClientData.revision();
      if (revision != this.seenRevision) {
         this.seenRevision = revision;
         if (this.selected != null && this.phaseDraft == null) {
            CustomPhaseJunction fresh = CustomPhaseClientData.data().byId(this.selected.id());
            if (fresh == null) {
               this.selected = null;
               this.phaseIndex = -1;
               this.mode = CustomPhaseDashboardScreen.Mode.JUNCTIONS;
               this.layout();
            } else {
               this.selected = fresh.copy();
               this.listSignature = Long.MIN_VALUE;
            }
         }
      }
   }

   private CustomPhaseJunction findJunction(long id) {
      for (CustomPhaseJunction junction : CustomPhaseClientData.junctions()) {
         if ((long)junction.id() == id) {
            return junction;
         }
      }

      return null;
   }

   private void onFind(CustomPhaseDashboardScreen.Entry entry) {
      if (this.mode == CustomPhaseDashboardScreen.Mode.JUNCTIONS) {
         CustomPhaseJunction junction = this.findJunction(entry.junctionId());
         if (junction != null) {
            this.centerOn((double)(junction.minX() + junction.maxX()) / 2.0, (double)(junction.minZ() + junction.maxZ()) / 2.0);
         }
      }
   }

   private void onDrawArea(CustomPhaseDashboardScreen.Entry entry) {
      if (this.mode == CustomPhaseDashboardScreen.Mode.JUNCTIONS) {
         CustomPhaseJunction junction = this.findJunction(entry.junctionId());
         if (junction != null) {
            this.centerOn((double)(junction.minX() + junction.maxX()) / 2.0, (double)(junction.minZ() + junction.maxZ()) / 2.0);
            this.beginJunctionDraft(junction.copy(), true);
         }
      }
   }

   private void onEdit(CustomPhaseDashboardScreen.Entry entry) {
      if (this.mode == CustomPhaseDashboardScreen.Mode.JUNCTIONS) {
         CustomPhaseJunction junction = this.findJunction(entry.junctionId());
         if (junction != null) {
            this.enterJunction(junction);
         }
      } else if (this.selected != null && entry.phaseIndex() >= 0 && entry.phaseIndex() < this.selected.phases().size()) {
         this.beginPhaseDraft(entry.phaseIndex());
      }
   }

   private void onDelete(CustomPhaseDashboardScreen.Entry entry) {
      if (this.mode == CustomPhaseDashboardScreen.Mode.JUNCTIONS) {
         CustomPhaseJunction junction = this.findJunction(entry.junctionId());
         String name = junction == null ? entry.label() : junction.name();
         int id = (int)entry.junctionId();
         Minecraft.getInstance().setScreenAndShow(new PhaseDeleteScreen(this, name, () -> CustomPhaseClientData.sendDelete(id)));
      } else if (this.selected != null && entry.phaseIndex() >= 0 && entry.phaseIndex() < this.selected.phases().size()) {
         this.selected.phases().remove(entry.phaseIndex());
         this.selected.invalidate();
         this.refreshList();
         CustomPhaseClientData.sendUpdate(this.selected.copy());
      }
   }

   private void onAdd() {
      int centerX = this.worldX(144.0 + (double)this.mapWidth() / 2.0);
      int centerZ = this.worldZ((double)this.height / 2.0);
      if (this.mode == CustomPhaseDashboardScreen.Mode.JUNCTIONS) {
         this.beginJunctionDraft(
            new CustomPhaseJunction(-1, "路口" + (CustomPhaseClientData.junctions().size() + 1), 8421504, centerX, centerZ, centerX, centerZ), false
         );
      } else if (this.mode == CustomPhaseDashboardScreen.Mode.PHASES && this.selected != null) {
         this.beginPhaseDraft(-1);
      }
   }

   private void beginJunctionDraft(CustomPhaseJunction junction, boolean existing) {
      this.draft = junction;
      this.draftExisting = existing;
      this.hasRect = existing;
      this.mode = CustomPhaseDashboardScreen.Mode.DRAW_JUNCTION;
      this.nameField.setValue(junction.name());
      this.color = junction.color();
      this.layout();
   }

   private void enterJunction(CustomPhaseJunction junction) {
      this.selected = junction.copy();
      this.phaseDraft = null;
      this.phaseIndex = -1;
      this.lights.clear();
      if (!junction.contains((int)Math.floor(this.centerX), (int)Math.floor(this.centerZ))) {
         this.centerOn((double)(junction.minX() + junction.maxX() + 1) / 2.0, (double)(junction.minZ() + junction.maxZ() + 1) / 2.0);
      }

      this.mode = CustomPhaseDashboardScreen.Mode.PHASES;
      this.layout();
   }

   private void onDone() {
      switch (this.mode) {
         case PHASES:
            this.applyAndExit();
            break;
         case DRAW_JUNCTION:
            this.commitJunction();
            break;
         case CREATE_PHASE:
         case EDIT_PHASE:
            this.commitPhase();
      }
   }

   private void commitJunction() {
      if (this.draft != null && this.hasRect) {
         if (this.draft.name() == null || this.draft.name().trim().isEmpty()) {
            this.draft.setName("路口" + (CustomPhaseClientData.junctions().size() + 1));
         }

         if (this.draftExisting) {
            CustomPhaseClientData.sendUpdate(this.draft.copy());
         } else {
            CustomPhaseClientData.sendCreate(this.draft.copy());
         }

         this.draft = null;
         this.draftExisting = false;
         this.hasRect = false;
         this.mode = CustomPhaseDashboardScreen.Mode.JUNCTIONS;
         this.layout();
      }
   }

   private void onCancel() {
      if (this.mode == CustomPhaseDashboardScreen.Mode.DRAW_JUNCTION) {
         this.draft = null;
         this.draftExisting = false;
         this.hasRect = false;
         this.mode = CustomPhaseDashboardScreen.Mode.JUNCTIONS;
         this.layout();
      }
   }

   private void switchTab(CustomPhaseDashboardScreen.Mode target) {
      if (target == CustomPhaseDashboardScreen.Mode.JUNCTIONS) {
         if (this.mode == CustomPhaseDashboardScreen.Mode.PHASES) {
            this.applyAndExit();
         } else if (this.mode == CustomPhaseDashboardScreen.Mode.DRAW_JUNCTION) {
            this.onCancel();
         } else if (this.mode == CustomPhaseDashboardScreen.Mode.CREATE_PHASE || this.mode == CustomPhaseDashboardScreen.Mode.EDIT_PHASE) {
            this.phaseDraft = null;
            this.phaseIndex = -1;
            this.lights.clear();
            this.mode = CustomPhaseDashboardScreen.Mode.PHASES;
            this.layout();
         }
      }
   }

   private void beginPhaseDraft(int index) {
      if (this.selected != null) {
         if (index >= 0 && index < this.selected.phases().size()) {
            this.phaseIndex = index;
            this.phaseDraft = this.selected.phases().get(index).copy();
         } else {
            this.phaseIndex = -1;
            this.phaseDraft = new CustomPhaseJunction.Phase("相位" + (this.selected.phases().size() + 1), 8421504, 30);
            if (!this.selected.phases().isEmpty()) {
               CustomPhaseJunction.Phase previous = this.selected.phases().get(this.selected.phases().size() - 1);
               this.phaseDraft.green().addAll(previous.green());
               this.phaseDraft.red().addAll(previous.red());
               this.phaseDraft.off().addAll(previous.off());
            }
         }

         this.mode = index >= 0 ? CustomPhaseDashboardScreen.Mode.EDIT_PHASE : CustomPhaseDashboardScreen.Mode.CREATE_PHASE;
         this.nameField.setValue(this.phaseDraft.name());
         this.secondsField.setValue(Integer.toString(this.phaseDraft.seconds()));
         this.color = this.phaseDraft.color();
         this.scanLights(this.selected);
         this.layout();
      }
   }

   private void commitPhase() {
      if (this.selected != null && this.phaseDraft != null) {
         if (this.phaseDraft.name() == null || this.phaseDraft.name().trim().isEmpty()) {
            this.phaseDraft.setName("相位" + (this.selected.phases().size() + 1));
         }

         if (this.phaseIndex >= 0 && this.phaseIndex < this.selected.phases().size()) {
            this.selected.phases().set(this.phaseIndex, this.phaseDraft.copy());
         } else {
            this.selected.phases().add(this.phaseDraft.copy());
         }

         this.selected.invalidate();
         CustomPhaseClientData.sendUpdate(this.selected.copy());
         this.phaseDraft = null;
         this.phaseIndex = -1;
         this.lights.clear();
         this.mode = CustomPhaseDashboardScreen.Mode.PHASES;
         this.layout();
      }
   }

   private void applyAndExit() {
      if (this.selected != null) {
         CustomPhaseClientData.sendUpdate(this.selected.copy());
      }

      this.selected = null;
      this.phaseDraft = null;
      this.phaseIndex = -1;
      this.lights.clear();
      this.mode = CustomPhaseDashboardScreen.Mode.JUNCTIONS;
      this.layout();
   }

   private boolean isPhaseEditing() {
      return this.mode == CustomPhaseDashboardScreen.Mode.CREATE_PHASE || this.mode == CustomPhaseDashboardScreen.Mode.EDIT_PHASE;
   }

   private void openColor() {
      if (this.isPhaseEditing() || this.mode == CustomPhaseDashboardScreen.Mode.DRAW_JUNCTION) {
         Minecraft.getInstance().setScreenAndShow(new PhaseColorScreen(this, this.color, picked -> {
            this.color = picked;
            if (this.phaseDraft != null) {
               this.phaseDraft.setColor(picked);
            } else if (this.draft != null) {
               this.draft.setColor(picked);
            }
         }));
      }
   }

   private void scanLights(CustomPhaseJunction junction) {
      this.lights.clear();
      this.lightsChunkX = (int)Math.floor(this.centerX) >> 4;
      this.lightsChunkZ = (int)Math.floor(this.centerZ) >> 4;
      this.collectLights(junction, this.lights);
   }

   private void ensureAllLights() {
      List<CustomPhaseJunction> junctions = CustomPhaseClientData.junctions();
      LocalPlayer player = Minecraft.getInstance().player;
      int chunkCenterX = (int)Math.floor(this.centerX) >> 4;
      int chunkCenterZ = (int)Math.floor(this.centerZ) >> 4;
      int aroundX = player == null ? 0 : player.getBlockX() / 32 * 32;
      int aroundZ = player == null ? 0 : player.getBlockZ() / 32 * 32;
      long signature = 1469598103934665603L;
      signature = (signature ^ (long)chunkCenterX) * 1099511628211L;
      signature = (signature ^ (long)chunkCenterZ) * 1099511628211L;
      signature = (signature ^ (long)aroundX) * 1099511628211L;
      signature = (signature ^ (long)aroundZ) * 1099511628211L;

      for (CustomPhaseJunction junction : junctions) {
         signature = (signature ^ (long)junction.id()) * 1099511628211L;
         signature = (signature ^ (long)junction.minX()) * 1099511628211L;
         signature = (signature ^ (long)junction.minZ()) * 1099511628211L;
         signature = (signature ^ (long)junction.maxX()) * 1099511628211L;
         signature = (signature ^ (long)junction.maxZ()) * 1099511628211L;
      }

      if (signature != this.allLightsSignature) {
         this.allLightsSignature = signature;
         this.allLights.clear();

         for (CustomPhaseJunction junction : junctions) {
            this.collectLights(junction, this.allLights);
         }

         Level level = Minecraft.getInstance().level;
         if (player != null && level != null) {
            Map<Long, CustomPhaseDashboardScreen.LightMark> nearby = new LinkedHashMap<>();
            this.scanWindow(level, aroundX - 48, aroundZ - 48, aroundX + 48, aroundZ + 48, nearby);

            for (Map.Entry<Long, CustomPhaseDashboardScreen.LightMark> entry : nearby.entrySet()) {
               this.allLights.putIfAbsent(entry.getKey(), entry.getValue());
            }
         }
      }
   }

   private void collectLights(CustomPhaseJunction junction, Map<Long, CustomPhaseDashboardScreen.LightMark> target) {
      Level level = Minecraft.getInstance().level;
      if (level != null) {
         int centerX = (int)Math.floor(this.centerX);
         int centerZ = (int)Math.floor(this.centerZ);
         int x0 = Math.max(junction.minX(), centerX - 128);
         int x1 = Math.min(junction.maxX(), centerX + 128);
         int z0 = Math.max(junction.minZ(), centerZ - 128);
         int z1 = Math.min(junction.maxZ(), centerZ + 128);
         if (x1 >= x0 && z1 >= z0) {
            this.scanWindow(level, x0, z0, x1, z1, target);
         }
      }
   }

   private void scanWindow(Level level, int x0, int z0, int x1, int z1, Map<Long, CustomPhaseDashboardScreen.LightMark> target) {
      ChunkSource source = level.getChunkSource();

      for (int chunkX = x0 >> 4; chunkX <= x1 >> 4; chunkX++) {
         for (int chunkZ = z0 >> 4; chunkZ <= z1 >> 4; chunkZ++) {
            ChunkAccess chunk = source.getChunk(chunkX, chunkZ, ChunkStatus.FULL, false);
            if (chunk instanceof LevelChunk) {
               LevelChunk levelChunk = (LevelChunk)chunk;

               for (BlockEntity entity : levelChunk.getBlockEntities().values()) {
                  BlockPos pos = entity.getBlockPos();
                  if (pos.getX() >= x0 && pos.getX() <= x1 && pos.getZ() >= z0 && pos.getZ() <= z1) {
                     CustomPhaseDashboardScreen.LightMark mark = this.lightMarkAt(level, pos);
                     if (mark != null) {
                        long key = CustomPhaseJunction.columnKey(mark.x(), mark.z());
                        CustomPhaseDashboardScreen.LightMark previous = target.get(key);
                        if (previous == null || mark.y() < previous.y()) {
                           target.put(key, mark);
                        }
                     }
                  }
               }
            }
         }
      }
   }

   private CustomPhaseDashboardScreen.LightMark lightMarkAt(Level level, BlockPos pos) {
      BlockState state = level.getBlockState(pos);
      boolean pedestrian;
      TrafficLightPlan.Function function;
      if (state.getBlock() instanceof TrafficLightPlanBlock plan) {
         if (plan.preset() != 5) {
            return null;
         }

         pedestrian = false;
         function = plan.function();
      } else {
         if (!(state.getBlock() instanceof TrafficLightR2PlanBlock ped)) {
            return null;
         }

         if (ped.preset() != 5) {
            return null;
         }

         pedestrian = true;
         function = TrafficLightPlan.Function.STRAIGHT;
      }

      if (!state.hasProperty(HorizontalDirectionalBlock.FACING)) {
         return null;
      } else {
         Direction facing = (Direction)state.getValue(HorizontalDirectionalBlock.FACING);
         return new CustomPhaseDashboardScreen.LightMark(
            pos.getX(), pos.getY(), pos.getZ(), facing, function, (TrafficLightC3Block)state.getBlock(), pedestrian
         );
      }
   }

   private int phaseColor(int state, boolean pedestrian) {
      if (pedestrian) {
         return switch (state) {
            case 1 -> -13250486;
            case 2 -> -1951174;
            default -> -4210753;
         };
      } else {
         return switch (state) {
            case 1 -> -13250486;
            case 2 -> -1951174;
            case 3 -> -4210753;
            default -> -15842;
         };
      }
   }

   private void drawLightMarker(GuiGraphicsExtractor guiGraphics, CustomPhaseDashboardScreen.LightMark light, int markerColor, boolean hovered) {
      double x1 = this.projectX((double)light.x());
      double z1 = this.projectY((double)light.z());
      double x2 = this.projectX((double)(light.x() + 1));
      double z2 = this.projectY((double)(light.z() + 1));
      double centerX = (this.projectX((double)light.x()) + this.projectX((double)(light.x() + 1))) / 2.0;
      double centerY = (this.projectY((double)light.z()) + this.projectY((double)(light.z() + 1))) / 2.0;
      if (!(centerX < 136.0) && !(centerX > (double)(this.width + 8)) && !(centerY < -8.0) && !(centerY > (double)(this.height + 8))) {
         double halfWidth = Math.max(0.5, Math.abs(x2 - x1) / 2.0);
         double halfHeight = Math.max(0.5, Math.abs(z2 - z1) / 2.0);
         if (hovered) {
            halfWidth *= 1.1;
            halfHeight *= 1.1;
         }

         double left = Math.max(144.0, centerX - halfWidth);
         double right = Math.min((double)this.width, centerX + halfWidth);
         double top = Math.max(0.0, centerY - halfHeight);
         double bottom = Math.min((double)this.height, centerY + halfHeight);
         if (!(right <= left) && !(bottom <= top)) {
            centerX = (left + right) / 2.0;
            centerY = (top + bottom) / 2.0;
            fill(guiGraphics, left, top, right, bottom, markerColor);
            double size = Math.min(right - left, bottom - top);
            if (!(size < 4.0)) {
               double line = Math.max(1.0, Math.ceil(size * 0.04));
               double gap = Math.max(1.0, Math.ceil(size * 0.06));
               fill(guiGraphics, left, top, right, top + line, -1);
               fill(guiGraphics, left, bottom - line, right, bottom, -1);
               fill(guiGraphics, left, top, left + line, bottom, -1);
               fill(guiGraphics, right - line, top, right, bottom, -1);
               switch (light.facing()) {
                  case NORTH:
                     fill(guiGraphics, left, top, right, top + line, -1);
                     double innerxxx = top + line + gap;
                     if (innerxxx + line <= bottom) {
                        fill(guiGraphics, left, innerxxx, right, innerxxx + line, -1);
                     }
                     break;
                  case SOUTH:
                     fill(guiGraphics, left, bottom - line, right, bottom, -1);
                     double innerxx = bottom - line - gap - line;
                     if (innerxx >= top) {
                        fill(guiGraphics, left, innerxx, right, innerxx + line, -1);
                     }
                     break;
                  case WEST:
                     fill(guiGraphics, left, top, left + line, bottom, -1);
                     double innerx = left + line + gap;
                     if (innerx + line <= right) {
                        fill(guiGraphics, innerx, top, innerx + line, bottom, -1);
                     }
                     break;
                  case EAST:
                     fill(guiGraphics, right - line, top, right, bottom, -1);
                     double inner = right - line - gap - line;
                     if (inner >= left) {
                        fill(guiGraphics, inner, top, inner + line, bottom, -1);
                     }
               }

               if (!(size < 9.0)) {
                  if (light.pedestrian()) {
                     this.drawPersonIcon(guiGraphics, centerX, centerY, size);
                  } else {
                     this.drawFunctionArrow(guiGraphics, light, centerX, centerY, size);
                  }
               }
            }
         }
      }
   }

   private void drawPersonIcon(GuiGraphicsExtractor guiGraphics, double centerX, double centerY, double size) {
      double head = Math.max(2.0, (double)Math.round(size * 0.15));
      double headY = centerY - size * 0.33;
      fill(guiGraphics, centerX - head / 2.0, headY, centerX + head / 2.0, headY + head, -1);
      double thickness = Math.max(1.0, (double)Math.round(size * 0.045));
      this.personStroke(guiGraphics, centerX, centerY - size * 0.19, centerX, centerY + size * 0.02, thickness);
      this.personStroke(guiGraphics, centerX + size * 0.03, centerY - size * 0.16, centerX + size * 0.13, centerY + size * 0.01, thickness);
      this.personStroke(guiGraphics, centerX - size * 0.03, centerY - size * 0.16, centerX - size * 0.17, centerY - size * 0.05, thickness);
      this.personStroke(guiGraphics, centerX + size * 0.02, centerY + size * 0.02, centerX + size * 0.12, centerY + size * 0.32, thickness);
      this.personStroke(guiGraphics, centerX - size * 0.02, centerY + size * 0.02, centerX - size * 0.16, centerY + size * 0.2, thickness);
   }

   private void personStroke(GuiGraphicsExtractor guiGraphics, double x1, double y1, double x2, double y2, double thickness) {
      int steps = Math.max(1, (int)Math.round(Math.max(Math.abs(x2 - x1), Math.abs(y2 - y1))));
      double half = Math.max(0.5, thickness / 2.0);

      for (int i = 0; i <= steps; i++) {
         double t = (double)i / (double)steps;
         double x = x1 + (x2 - x1) * t;
         double y = y1 + (y2 - y1) * t;
         fill(guiGraphics, x - half, y - half, x + half, y + half, -1);
      }
   }

   private void drawFunctionArrow(GuiGraphicsExtractor guiGraphics, CustomPhaseDashboardScreen.LightMark light, double centerX, double centerY, double size) {
      double fx = (double)light.facing().getStepX();
      double fz = (double)light.facing().getStepZ();
      if (fx != 0.0 || fz != 0.0) {
         double ux = -fx;
         double uz = -fz;
         double lz = -ux;
         switch (light.function()) {
            case LEFT:
               this.drawTurnArrow(guiGraphics, centerX, centerY, ux, uz, size, 1.0);
               break;
            case RIGHT:
               this.drawTurnArrow(guiGraphics, centerX, centerY, ux, uz, size, -1.0);
               break;
            case UTURN:
               this.drawUturnArrow(guiGraphics, centerX, centerY, ux, uz, uz, lz, size);
               break;
            default:
               this.drawStraightArrow(guiGraphics, centerX, centerY, ux, uz, size);
         }
      }
   }

   private void drawStraightArrow(GuiGraphicsExtractor guiGraphics, double cx, double cy, double ux, double uz, double size) {
      double shaft = Math.max(1.0, (double)Math.round(size * 0.05));
      this.cellBar(guiGraphics, cx, cy, ux, uz, -size * 0.32, size * 0.08, -shaft, shaft, -1);
      this.cellBar(guiGraphics, cx, cy, ux, uz, size * 0.08, size * 0.19, -size * 0.12, size * 0.12, -1);
      this.cellBar(guiGraphics, cx, cy, ux, uz, size * 0.19, size * 0.28, -size * 0.08, size * 0.08, -1);
      this.cellBar(guiGraphics, cx, cy, ux, uz, size * 0.28, size * 0.36, -size * 0.04, size * 0.04, -1);
   }

   private void drawTurnArrow(GuiGraphicsExtractor guiGraphics, double cx, double cy, double ux, double uz, double size, double direction) {
      double thickness = Math.max(1.0, (double)Math.round(size * 0.05));
      this.cellBar(guiGraphics, cx, cy, ux, uz, -size * 0.3, size * 0.05, -thickness, thickness, -1);
      this.cellBar(guiGraphics, cx, cy, ux, uz, size * 0.05 - thickness, size * 0.05 + thickness, direction * 0.01 * size, direction * 0.17 * size, -1);

      for (int step = 0; step < 3; step++) {
         double from = direction * size * (0.17 + (double)step * 0.055);
         double to = direction * size * (0.225 + (double)step * 0.055);
         double half = Math.max(1.0, (double)Math.round(size * (0.12 - (double)step * 0.035)));
         this.cellBar(guiGraphics, cx, cy, ux, uz, size * 0.05 - half, size * 0.05 + half, Math.min(from, to), Math.max(from, to), -1);
      }
   }

   private void drawUturnArrow(GuiGraphicsExtractor guiGraphics, double cx, double cy, double ux, double uz, double lx, double lz, double size) {
      double thickness = Math.max(1.0, (double)Math.round(size * 0.05));
      double lane = size * 0.13;
      this.cellBar(guiGraphics, cx, cy, ux, uz, -size * 0.26, size * 0.12, -lane - thickness, -lane + thickness, -1);
      this.cellBar(guiGraphics, cx, cy, ux, uz, size * 0.12 - thickness, size * 0.12 + thickness, -lane - thickness, lane + thickness, -1);
      this.cellBar(guiGraphics, cx, cy, ux, uz, -size * 0.18, size * 0.12, lane - thickness, lane + thickness, -1);

      for (int step = 0; step < 3; step++) {
         double from = -size * (0.18 + (double)step * 0.055);
         double to = -size * (0.235 + (double)step * 0.055);
         double half = Math.max(1.0, (double)Math.round(size * (0.12 - (double)step * 0.035)));
         this.cellBar(guiGraphics, cx, cy, ux, uz, Math.min(from, to), Math.max(from, to), lane - half, lane + half, -1);
      }
   }

   private void cellBar(GuiGraphicsExtractor guiGraphics, double cx, double cy, double ux, double uz, double a1, double a2, double b1, double b2, int argb) {
      double lz = -ux;
      double x1 = cx + ux * a1 + uz * b1;
      double y1 = cy + uz * a1 + lz * b1;
      double x2 = cx + ux * a2 + uz * b2;
      double y2 = cy + uz * a2 + lz * b2;
      fill(guiGraphics, Math.min(x1, x2), Math.min(y1, y2), Math.max(x1, x2), Math.max(y1, y2), argb);
   }

   private static void fill(GuiGraphicsExtractor guiGraphics, double x1, double y1, double x2, double y2, int argb) {
      int left = (int)Math.round(x1);
      int top = (int)Math.round(y1);
      int right = (int)Math.round(x2);
      int bottom = (int)Math.round(y2);
      if (right > left && bottom > top) {
         guiGraphics.fill(left, top, right, bottom, argb);
      }
   }

   private void drawMapRect(GuiGraphicsExtractor guiGraphics, int worldX1, int worldZ1, int worldX2, int worldZ2, int argb) {
      double x1 = Math.max(144.0, this.projectX((double)worldX1));
      double y1 = this.projectY((double)worldZ1);
      double x2 = Math.min((double)this.width, this.projectX((double)worldX2));
      double y2 = this.projectY((double)worldZ2);
      if (!(x2 <= x1) && !(y2 < 0.0) && !(y1 > (double)this.height)) {
         fill(guiGraphics, x1, y1, x2, y2, argb);
      }
   }

   private void drawMapOutline(GuiGraphicsExtractor guiGraphics, int worldX1, int worldZ1, int worldX2, int worldZ2, int argb) {
      double x1 = Math.max(144.0, this.projectX((double)worldX1));
      double y1 = Math.max(0.0, this.projectY((double)worldZ1));
      double x2 = Math.min((double)this.width, this.projectX((double)worldX2));
      double y2 = Math.min((double)this.height, this.projectY((double)worldZ2));
      if (!(x2 <= x1) && !(y2 <= y1)) {
         fill(guiGraphics, x1, y1, x2, y1 + 1.0, argb);
         fill(guiGraphics, x1, y2 - 1.0, x2, y2, argb);
         fill(guiGraphics, x1, y1, x1 + 1.0, y2, argb);
         fill(guiGraphics, x2 - 1.0, y1, x2, y2, argb);
      }
   }

   private boolean lightContains(CustomPhaseDashboardScreen.LightMark light, double mouseX, double mouseY) {
      double left = Math.min(this.projectX((double)light.x()), this.projectX((double)(light.x() + 1)));
      double right = Math.max(this.projectX((double)light.x()), this.projectX((double)(light.x() + 1)));
      double top = Math.min(this.projectY((double)light.z()), this.projectY((double)(light.z() + 1)));
      double bottom = Math.max(this.projectY((double)light.z()), this.projectY((double)(light.z() + 1)));
      double pad = 1.5;
      return mouseX >= left - 1.5 && mouseX <= right + 1.5 && mouseY >= top - 1.5 && mouseY <= bottom + 1.5;
   }

   private int liveLightColor(CustomPhaseDashboardScreen.LightMark light) {
      Level level = Minecraft.getInstance().level;
      if (level == null) {
         return -4210753;
      } else {
         long gameTime = level.getGameTime();
         long key = CustomPhaseJunction.columnKey(light.x(), light.z());
         if (gameTime != this.liveColorCacheTick || this.liveColorCacheLightCount != this.allLights.size()) {
            this.liveColorCacheTick = gameTime;
            this.liveColorCacheLightCount = this.allLights.size();
            this.liveColorCache.clear();
         }

         Integer cached = this.liveColorCache.get(key);
         if (cached != null) {
            return cached;
         } else {
            int color = this.computeLiveLightColor(level, light, gameTime);
            this.liveColorCache.put(key, color);
            return color;
         }
      }
   }

   private int computeLiveLightColor(Level level, CustomPhaseDashboardScreen.LightMark light, long gameTime) {
      BlockPos pos = new BlockPos(light.x(), light.y(), light.z());
      Display display = CustomPhaseClientData.displayAt(level, pos, gameTime);
      int greenRemaining = -1;
      if (display == null) {
         TrafficLightC3Block block = light.block();
         display = block == null ? Display.OFF : block.phaseAt(level, pos, gameTime);
         if (block instanceof TrafficLightR2PlanBlock pedestrian) {
            greenRemaining = pedestrian.greenRemaining(gameTime);
         } else if (block instanceof TrafficLightPlanBlock plan && display.isGreenFamily()) {
            greenRemaining = TrafficLightPlan.greenRemaining(plan.preset(), plan.axis(), plan.function(), gameTime);
         }
      } else if (display.isGreenFamily()) {
         greenRemaining = CustomPhaseClientData.greenRemainingAt(level, pos, gameTime);
      }

      if (GreenFlash.isDark(greenRemaining)) {
         return -4210753;
      } else {
         String name = display.getSerializedName();
         if (name.startsWith("green")) {
            return -13250486;
         } else if (name.startsWith("red")) {
            return -1951174;
         } else {
            return "yellow".equals(name) ? -15842 : -4210753;
         }
      }
   }

   private void openPopup(CustomPhaseDashboardScreen.LightMark light, double mouseX, double mouseY) {
      if (this.phaseDraft != null && light != null && this.isPhaseEditing()) {
         this.popupLight = light;
         this.popupVisible = true;
         this.popupRows = light.pedestrian() ? 3 : 4;
         this.popupX = Math.max(146.0, Math.min((double)(this.width - 62 - 2), mouseX));
         this.popupY = Math.max(2.0, Math.min((double)(this.height - 18 * this.popupRows - 2), mouseY));
      }
   }

   private void closePopup() {
      this.popupVisible = false;
      this.popupLight = null;
   }

   private void applyPopupOption(int row) {
      CustomPhaseDashboardScreen.LightMark light = this.popupLight;
      this.closePopup();
      if (light != null && this.phaseDraft != null) {
         long key = CustomPhaseJunction.columnKey(light.x(), light.z());
         byte var10000;
         if (light.pedestrian()) {
            switch (row) {
               case 0:
                  var10000 = 1;
                  break;
               case 1:
                  var10000 = 2;
                  break;
               case 2:
                  var10000 = 3;
                  break;
               default:
                  var10000 = -1;
            }
         } else {
            switch (row) {
               case 0:
                  var10000 = 1;
                  break;
               case 1:
                  var10000 = 2;
                  break;
               case 2:
                  var10000 = 3;
                  break;
               case 3:
                  var10000 = 0;
                  break;
               default:
                  var10000 = -1;
            }
         }

         int state = var10000;
         if (state >= 0) {
            this.phaseDraft.setState(key, state);
         }
      }
   }

   private void drawPopup(GuiGraphicsExtractor guiGraphics) {
      int x = (int)this.popupX;
      int y = (int)this.popupY;
      int rows = this.popupRows;
      int h = 18 * rows;
      guiGraphics.fill(x, y, x + 62, y + h, -14803426);
      guiGraphics.fill(x, y, x + 62, y + 1, -7697782);
      guiGraphics.fill(x, y + h - 1, x + 62, y + h, -7697782);
      guiGraphics.fill(x, y, x + 1, y + h, -7697782);
      guiGraphics.fill(x + 62 - 1, y, x + 62, y + h, -7697782);

      for (int row = 1; row < rows; row++) {
         guiGraphics.fill(x + 4, y + row * 18, x + 62 - 4, y + row * 18 + 1, -11119018);
      }

      int[] colors = new int[]{-13250486, -1951174, -4210753, -15842};

      for (int row = 0; row < rows; row++) {
         guiGraphics.fill(x + 6, y + row * 18 + 5, x + 14, y + row * 18 + 13, colors[row]);
         guiGraphics.fill(x + 6, y + row * 18 + 5, x + 14, y + row * 18 + 6, -16777216);
      }

      String[] labels = new String[]{"绿", "红", "关", "闪"};

      for (int row = 0; row < rows; row++) {
         guiGraphics.text(this.font, labels[row], x + 20, y + row * 18 + 5, -1, true);
      }
   }

   private CustomPhaseDashboardScreen.LightMark lightAt(double mouseX, double mouseY) {
      CustomPhaseDashboardScreen.LightMark nearest = null;
      double bestDistance = 36.0;

      for (CustomPhaseDashboardScreen.LightMark light : this.lights.values()) {
         double left = Math.min(this.projectX((double)light.x()), this.projectX((double)(light.x() + 1)));
         double right = Math.max(this.projectX((double)light.x()), this.projectX((double)(light.x() + 1)));
         double top = Math.min(this.projectY((double)light.z()), this.projectY((double)(light.z() + 1)));
         double bottom = Math.max(this.projectY((double)light.z()), this.projectY((double)(light.z() + 1)));
         if (mouseX >= left - 1.0 && mouseX <= right + 1.0 && mouseY >= top - 1.0 && mouseY <= bottom + 1.0) {
            return light;
         }

         double dx = this.projectX((double)light.x() + 0.5) - mouseX;
         double dy = this.projectY((double)light.z() + 0.5) - mouseY;
         double distance = dx * dx + dy * dy;
         if (distance < bestDistance) {
            bestDistance = distance;
            nearest = light;
         }
      }

      return nearest;
   }

   public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
      double mouseX = event.x();
      double mouseY = event.y();
      int button = event.button();
      if (!this.popupVisible) {
         if (button == 3 && this.overSearchField(mouseX, mouseY)) {
            this.searchField.setValue("");
            return true;
         } else if (button == 1 && this.handleListClick(mouseX, mouseY)) {
            return true;
         } else {
            if (button == 1 && this.insideMap(mouseX, mouseY)) {
               if (this.mode == CustomPhaseDashboardScreen.Mode.DRAW_JUNCTION) {
                  this.draggingRect = true;
                  this.dragStartX = this.worldX(mouseX);
                  this.dragStartZ = this.worldZ(mouseY);
                  this.dragEndX = this.dragStartX;
                  this.dragEndZ = this.dragStartZ;
                  this.updateDraftRect();
                  return true;
               }

               if (this.isPhaseEditing()) {
                  this.pressInMap = true;
                  this.pressDragged = false;
                  this.pressX = mouseX;
                  this.pressY = mouseY;
                  this.pressLight = this.lightAt(mouseX, mouseY);
               } else {
                  this.panning = true;
               }
            }

            return super.mouseClicked(event, doubleClick);
         }
      } else {
         boolean inside = mouseX >= this.popupX
            && mouseX <= this.popupX + 62.0
            && mouseY >= this.popupY
            && mouseY <= this.popupY + (double)(18 * this.popupRows);
         if (inside && button == 1) {
            this.applyPopupOption((int)((mouseY - this.popupY) / 18.0));
         } else {
            this.closePopup();
         }

         return true;
      }
   }

   public boolean mouseDragged(MouseButtonEvent event, double dragX, double dragY) {
      double mouseX = event.x();
      double mouseY = event.y();
      if (this.draggingRect && this.mode == CustomPhaseDashboardScreen.Mode.DRAW_JUNCTION) {
         this.dragEndX = this.worldX(Math.max(144.0, Math.min((double)(this.width - 1), mouseX)));
         this.dragEndZ = this.worldZ(Math.max(0.0, Math.min((double)(this.height - 1), mouseY)));
         this.updateDraftRect();
         return true;
      } else {
         if (this.pressInMap && (Math.abs(mouseX - this.pressX) > 3.0 || Math.abs(mouseY - this.pressY) > 3.0)) {
            this.pressDragged = true;
         }

         if ((this.panning || this.pressInMap && this.pressDragged) && this.mode != CustomPhaseDashboardScreen.Mode.DRAW_JUNCTION) {
            double scale = Math.max(0.0078125, this.scale);
            this.centerX -= dragX / scale;
            this.centerZ -= dragY / scale;
         }

         return super.mouseDragged(event, dragX, dragY);
      }
   }

   public boolean mouseReleased(MouseButtonEvent event) {
      double mouseX = event.x();
      double mouseY = event.y();
      if (this.draggingRect) {
         this.draggingRect = false;
         return true;
      } else {
         boolean pressed = this.pressInMap;
         boolean moved = this.pressDragged;
         CustomPhaseDashboardScreen.LightMark light = this.pressLight;
         this.pressInMap = false;
         this.pressDragged = false;
         this.pressLight = null;
         this.panning = false;
         boolean handled = super.mouseReleased(event);
         if (pressed && !moved && light != null) {
            this.openPopup(light, mouseX, mouseY);
         }

         return handled || pressed;
      }
   }

   public boolean mouseScrolled(double mouseX, double mouseY, double horizontalAmount, double verticalAmount) {
      if (this.insideList(mouseX, mouseY)) {
         this.setPage(this.page + (int)Math.signum(-verticalAmount));
         return true;
      } else if (this.insideMap(mouseX, mouseY)) {
         double oldScale = Math.max(0.0078125, this.scale);
         double offsetX = mouseX - 144.0 - (double)this.mapWidth() / 2.0;
         double offsetZ = mouseY - (double)this.height / 2.0;
         if (oldScale > 0.0078125 && verticalAmount < 0.0) {
            this.centerX -= offsetX / oldScale;
            this.centerZ -= offsetZ / oldScale;
         }

         double newScale = Math.min(64.0, Math.max(0.0078125, oldScale * Math.pow(2.0, verticalAmount)));
         if (oldScale < 64.0 && verticalAmount > 0.0) {
            this.centerX += offsetX / newScale;
            this.centerZ += offsetZ / newScale;
         }

         this.scale = newScale;
         return true;
      } else {
         return super.mouseScrolled(mouseX, mouseY, horizontalAmount, verticalAmount);
      }
   }

   public boolean keyPressed(KeyEvent event) {
      int keyCode = event.key();
      if (keyCode == 256 && this.popupVisible) {
         this.closePopup();
         return true;
      } else if (keyCode == 256) {
         switch (this.mode) {
            case PHASES:
               this.applyAndExit();
               return true;
            case DRAW_JUNCTION:
               this.onCancel();
               return true;
            case CREATE_PHASE:
               this.phaseDraft = null;
               this.phaseIndex = -1;
               this.lights.clear();
               this.mode = CustomPhaseDashboardScreen.Mode.PHASES;
               this.layout();
               return true;
            case EDIT_PHASE:
               this.commitPhase();
               return true;
            default:
               this.onClose();
               return true;
         }
      } else {
         return super.keyPressed(event);
      }
   }

   public void onClose() {
      this.terrain.dispose();
      super.onClose();
   }

   public boolean isPauseScreen() {
      return false;
   }

   public void extractBackground(GuiGraphicsExtractor guiGraphics, int mouseX, int mouseY, float partialTick) {
   }

   public void tick() {
      Level level = Minecraft.getInstance().level;
      LocalPlayer player = Minecraft.getInstance().player;
      if (level != null && player != null) {
         double halfWidth = Math.max(0.5, (double)this.mapWidth() / 2.0 / this.scale);
         double halfHeight = Math.max(0.5, (double)this.height / 2.0 / this.scale);
         this.terrain
            .tick(
               level,
               player,
               1.0F,
               this.centerX - halfWidth - 16.0,
               this.centerZ - halfHeight - 16.0,
               this.centerX + halfWidth + 16.0,
               this.centerZ + halfHeight + 16.0
            );
      }

      this.refreshList();
      if (this.isPhaseEditing() && this.selected != null) {
         int chunkX = (int)Math.floor(this.centerX) >> 4;
         int chunkZ = (int)Math.floor(this.centerZ) >> 4;
         if (chunkX != this.lightsChunkX || chunkZ != this.lightsChunkZ) {
            this.scanLights(this.selected);
         }
      }
   }

   private int mapWidth() {
      return Math.max(1, this.width - 144);
   }

   private void zoom(double direction, double pivotX, double pivotY) {
      double worldX = (double)this.worldX(pivotX);
      double worldZ = (double)this.worldZ(pivotY);
      this.scale = Math.min(64.0, Math.max(0.0078125, this.scale * Math.pow(2.0, direction)));
      this.centerX = worldX - (pivotX - 144.0 - (double)this.mapWidth() / 2.0) / this.scale;
      this.centerZ = worldZ - (pivotY - (double)this.height / 2.0) / this.scale;
   }

   private void centerOn(double worldX, double worldZ) {
      this.centerX = worldX;
      this.centerZ = worldZ;
   }

   private double projectX(double worldX) {
      return 144.0 + (double)this.mapWidth() / 2.0 + (worldX - this.centerX) * this.scale;
   }

   private double projectY(double worldZ) {
      return (double)this.height / 2.0 + (worldZ - this.centerZ) * this.scale;
   }

   private int worldX(double mouseX) {
      return (int)Math.floor((mouseX - 144.0 - (double)this.mapWidth() / 2.0) / this.scale + this.centerX);
   }

   private int worldZ(double mouseY) {
      return (int)Math.floor((mouseY - (double)this.height / 2.0) / this.scale + this.centerZ);
   }

   private boolean insideMap(double mouseX, double mouseY) {
      return mouseX >= 144.0 && mouseX < (double)this.width && mouseY >= 0.0 && mouseY < (double)this.height;
   }

   private boolean insideList(double mouseX, double mouseY) {
      return mouseX >= 0.0 && mouseX < 144.0 && mouseY >= 20.0 && mouseY < (double)this.listHeight();
   }

   private boolean overSearchField(double mouseX, double mouseY) {
      return this.searchField != null
         && this.searchField.visible
         && mouseX >= (double)this.searchField.getX()
         && mouseX < (double)(this.searchField.getX() + this.searchField.getWidth())
         && mouseY >= (double)this.searchField.getY()
         && mouseY < (double)(this.searchField.getY() + this.searchField.getHeight());
   }

   private void updateDraftRect() {
      if (this.draft != null) {
         this.draft.setRect(this.dragStartX, this.dragStartZ, this.dragEndX, this.dragEndZ);
         this.hasRect = true;
      }
   }

   private static record Entry(long junctionId, int phaseIndex, String label, int color, boolean junction) {
   }

   private static record LightMark(int x, int y, int z, Direction facing, TrafficLightPlan.Function function, TrafficLightC3Block block, boolean pedestrian) {
   }

   private static enum Mode {
      JUNCTIONS,
      PHASES,
      DRAW_JUNCTION,
      CREATE_PHASE,
      EDIT_PHASE;
   }
}
