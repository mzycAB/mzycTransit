package com.mzycab.mzyctransit.traffic;

import com.mzycab.mzyctransit.block.Display;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.LongArrayTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.FriendlyByteBuf;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 自定义相位板上的一个路口：一块平面矩形区域 + 若干相位。
 *
 * <p><b>像素 = 方块列。</b>一个路口按 (x, z) 覆盖一片区域，区域内所有“相位 5”红绿灯
 * （车道灯、人行红绿灯都算）都归它控制；同一列上的灯共用一份状态（地图上 1 格就是 1 个方块列）。
 * 区域大小不设上限：界面只扫地图中心附近的一片灯位，所以路口再大也不会卡。</p>
 *
 * <p><b>相位。</b>每个相位给路口里每一列灯三种状态之一：绿 / 红 / 没设置。没设置的列不接管，
 * 灯保持自身黄闪。相位按列表顺序首尾相接循环，只有一个相位时就是常驻那个状态。</p>
 *
 * <p><b>相位之间的过渡。</b>相邻两个相位之间，只要有任意一列从绿变红，就插入 4 秒
 * 过渡（3 秒黄灯 + 1 秒假红灯）。这 4 秒单独计算，不加进任何一个相位的时长：</p>
 * <ul>
 *   <li>绿→红的列：3 秒黄，1 秒红（假红灯）；</li>
 *   <li>红→绿的列：这 4 秒继续保持红，也就是它的红灯比相位表多 4 秒；</li>
 *   <li>绿→绿 / 红→红的列：颜色不变。</li>
 * </ul>
 * <p>假红灯功能上就是红灯，只是不计进该灯的“自定义红灯时长”：红灯倒计时按“距离下一次
 * 变绿还有多少秒”算，所以假红灯落在最后 15 秒里时，它同样参与倒数。</p>
 *
 * <p>颜色序列在第一次用到时展开成逐 tick 的数组并缓存，之后查询只做数组下标；
 * 相位被改动时调用 {@link #invalidate()} 丢掉缓存。</p>
 */
public final class CustomPhaseJunction {
	public static final int MAX_PHASES = 24;
	public static final int MIN_SECONDS = 1;
	public static final int MAX_SECONDS = 600;

	private static final int TICKS_PER_SECOND = 20;
	private static final int GAP_YELLOW_TICKS = 3 * TICKS_PER_SECOND;
	private static final int GAP_RED_TICKS = TICKS_PER_SECOND;
	private static final int GAP_TICKS = GAP_YELLOW_TICKS + GAP_RED_TICKS;
	private static final int GREEN_DIGITS = 10;
	private static final int RED_DIGITS = 15;
	private static final int DIGIT_STEP = TICKS_PER_SECOND;

	private static final byte COLOR_GREEN = 0;
	private static final byte COLOR_YELLOW = 1;
	private static final byte COLOR_RED = 2;
	private static final byte COLOR_UNSET = 3;
	/** 关：这一列在本相位里完全不亮（灯壳只剩外壳，没有灯镜也没有动画）。 */
	private static final byte COLOR_OFF = 4;

	/** 相位里一格灯的状态：闪黄（默认，不接管）/ 绿 / 红 / 关（不亮）。 */
	public static final int LIGHT_FLASH = 0;
	public static final int LIGHT_GREEN = 1;
	public static final int LIGHT_RED = 2;
	public static final int LIGHT_OFF = 3;

	/** 一个相位：名字、界面颜色、时长（秒），以及哪些方块列亮绿、亮红、关闭。 */
	public static final class Phase {
		private String name;
		private int color;
		private int seconds;
		private final Set<Long> green = new LinkedHashSet<>();
		private final Set<Long> red = new LinkedHashSet<>();
		private final Set<Long> off = new LinkedHashSet<>();

		public Phase(String name, int color, int seconds) {
			this.name = name == null ? "" : name;
			this.color = color & 0xFFFFFF;
			this.seconds = clampSeconds(seconds);
		}

		public String name() {
			return this.name;
		}

		public int color() {
			return this.color;
		}

		public int seconds() {
			return this.seconds;
		}

		public Set<Long> green() {
			return this.green;
		}

		public Set<Long> red() {
			return this.red;
		}

		public Set<Long> off() {
			return this.off;
		}

		public boolean isGreen(long columnKey) {
			return this.green.contains(columnKey);
		}

		/** 这一列在本相位里的状态：{@link #LIGHT_FLASH} / {@link #LIGHT_GREEN} / {@link #LIGHT_RED} / {@link #LIGHT_OFF}。 */
		public int stateOf(long columnKey) {
			if (this.green.contains(columnKey)) {
				return LIGHT_GREEN;
			} else if (this.red.contains(columnKey)) {
				return LIGHT_RED;
			} else if (this.off.contains(columnKey)) {
				return LIGHT_OFF;
			}
			return LIGHT_FLASH;
		}

		public void setState(long columnKey, int state) {
			this.green.remove(columnKey);
			this.red.remove(columnKey);
			this.off.remove(columnKey);
			if (state == LIGHT_GREEN) {
				this.green.add(columnKey);
			} else if (state == LIGHT_RED) {
				this.red.add(columnKey);
			} else if (state == LIGHT_OFF) {
				this.off.add(columnKey);
			}
		}

		public void setName(String name) {
			this.name = name;
		}

		public void setColor(int color) {
			this.color = color & 0xFFFFFF;
		}

		public void setSeconds(int seconds) {
			this.seconds = clampSeconds(seconds);
		}

		public Phase copy() {
			Phase copy = new Phase(this.name, this.color, this.seconds);
			copy.green.addAll(this.green);
			copy.red.addAll(this.red);
			copy.off.addAll(this.off);
			return copy;
		}
	}

	private int id;
	private String name;
	private int color;
	private int minX;
	private int minZ;
	private int maxX;
	private int maxZ;
	private final List<Phase> phases = new ArrayList<>();

	/** 逐 tick 颜色表，按需生成；任何改动都要 {@link #invalidate()}。 */
	private transient Schedule schedule;

	private static final class Schedule {
		private final int period;
		private final Map<Long, byte[]> color;
		private final Map<Long, int[]> span;

		private Schedule(int period, Map<Long, byte[]> color, Map<Long, int[]> span) {
			this.period = period;
			this.color = color;
			this.span = span;
		}
	}

	public CustomPhaseJunction(int id, String name, int color, int x1, int z1, int x2, int z2) {
		this.id = id;
		this.name = name == null ? "" : name;
		this.color = color & 0xFFFFFF;
		this.minX = Math.min(x1, x2);
		this.maxX = Math.max(x1, x2);
		this.minZ = Math.min(z1, z2);
		this.maxZ = Math.max(z1, z2);
	}

	private static int clampSeconds(int seconds) {
		return Math.min(MAX_SECONDS, Math.max(MIN_SECONDS, seconds));
	}

	public int id() {
		return this.id;
	}

	public void setId(int id) {
		this.id = id;
	}

	public String name() {
		return this.name;
	}

	public void setName(String name) {
		this.name = name == null ? "" : name;
	}

	public int color() {
		return this.color;
	}

	public void setColor(int color) {
		this.color = color & 0xFFFFFF;
	}

	public int minX() {
		return this.minX;
	}

	public int minZ() {
		return this.minZ;
	}

	public int maxX() {
		return this.maxX;
	}

	public int maxZ() {
		return this.maxZ;
	}

	/** 重设矩形范围（自动整理成 min/max）。 */
	public void setRect(int x1, int z1, int x2, int z2) {
		this.minX = Math.min(x1, x2);
		this.maxX = Math.max(x1, x2);
		this.minZ = Math.min(z1, z2);
		this.maxZ = Math.max(z1, z2);
		this.invalidate();
	}

	public int width() {
		return this.maxX - this.minX + 1;
	}

	public int depth() {
		return this.maxZ - this.minZ + 1;
	}

	public List<Phase> phases() {
		return this.phases;
	}

	public boolean contains(int x, int z) {
		return x >= this.minX && x <= this.maxX && z >= this.minZ && z <= this.maxZ;
	}

	public boolean hasPhases() {
		return !this.phases.isEmpty();
	}

	/** 方块列打包成一个 long（y 固定 0），地图与存档都用它当键。 */
	public static long columnKey(int x, int z) {
		return BlockPos.asLong(x, 0, z);
	}

	public static int keyX(long key) {
		return BlockPos.getX(key);
	}

	public static int keyZ(long key) {
		return BlockPos.getZ(key);
	}

	public void invalidate() {
		this.schedule = null;
	}

	/**
	 * 某列在给定时刻的显示形态；这个路口没有相位时返回 {@code null}（灯回到自身的黄闪）。
	 */
	public Display display(long columnKey, long gameTime) {
		Schedule plan = schedule();
		if (plan == null) {
			return null;
		}
		byte[] colors = plan.color.get(columnKey);
		if (colors == null) {
			// 路口里没有任何相位设置过这一列：不接管，灯保持自身黄闪
			return null;
		}
		int t = (int) Math.floorMod(gameTime, (long) plan.period);
		if (colors[t] == COLOR_UNSET) {
			// 本相位这一列是“闪”：不接管，灯保持自身黄闪
			return null;
		}
		if (colors[t] == COLOR_OFF) {
			// 本相位这一列是“关”：灯壳全灭，不亮任何灯
			return Display.OFF;
		}
		int remaining = plan.span.get(columnKey)[t];
		int digit = (remaining + DIGIT_STEP - 1) / DIGIT_STEP;
		switch (colors[t]) {
			case COLOR_GREEN:
				return digit <= GREEN_DIGITS ? Display.greenWith(digit) : Display.GREEN;
			case COLOR_YELLOW:
				return Display.YELLOW;
			default:
				return digit <= RED_DIGITS ? Display.redWith(digit) : Display.RED;
		}
	}

	/**
	 * 某列当前绿灯段还剩多少 tick；不是绿灯（红/黄/关/未设置）返回 {@code -1}。
	 *
	 * <p>只给客户端画「绿灯末段闪烁」用，不参与拦车判断。</p>
	 */
	public int greenRemaining(long columnKey, long gameTime) {
		Schedule plan = schedule();
		if (plan == null) {
			return -1;
		}
		byte[] colors = plan.color.get(columnKey);
		if (colors == null) {
			return -1;
		}
		int t = (int) Math.floorMod(gameTime, (long) plan.period);
		return colors[t] == COLOR_GREEN ? plan.span.get(columnKey)[t] : -1;
	}

	private Schedule schedule() {
		if (this.phases.isEmpty()) {
			return null;
		}
		if (this.schedule == null) {
			this.schedule = buildSchedule();
		}
		return this.schedule;
	}

	private Schedule buildSchedule() {
		int count = this.phases.size();
		int[] durations = new int[count];
		for (int i = 0; i < count; i++) {
			durations[i] = clampSeconds(this.phases.get(i).seconds()) * TICKS_PER_SECOND;
		}

		// 相邻相位之间要不要插 4 秒过渡：只要有任意一列在这一相位亮绿、下一相位不再亮绿
		// （变红或变灰都算）。
		boolean[] gap = new boolean[count];
		Set<Long> columns = new LinkedHashSet<>();
		for (Phase phase : this.phases) {
			columns.addAll(phase.green());
			columns.addAll(phase.red());
			columns.addAll(phase.off());
		}
		for (int i = 0; i < count; i++) {
			Phase current = this.phases.get(i);
			Phase next = this.phases.get((i + 1) % count);
			for (long key : current.green) {
				if (next.stateOf(key) != LIGHT_GREEN) {
					gap[i] = true;
					break;
				}
			}
		}

		int period = 0;
		for (int i = 0; i < count; i++) {
			period += durations[i];
			if (gap[i]) {
				period += GAP_TICKS;
			}
		}
		if (period <= 0) {
			return null;
		}

		Map<Long, byte[]> colors = new HashMap<>();
		Map<Long, int[]> spans = new HashMap<>();
		for (long key : columns) {
			byte[] line = new byte[period];
			int cursor = 0;
			boolean hasGreen = false;
			for (int i = 0; i < count; i++) {
				boolean green = this.phases.get(i).isGreen(key);
				byte base = green ? COLOR_GREEN
						: this.phases.get(i).stateOf(key) == LIGHT_RED ? COLOR_RED
						: this.phases.get(i).stateOf(key) == LIGHT_OFF ? COLOR_OFF : COLOR_UNSET;
				for (int t = 0; t < durations[i]; t++) {
					line[cursor++] = base;
				}
				if (gap[i]) {
					boolean nextGreen = this.phases.get((i + 1) % count).isGreen(key);
					if (green && !nextGreen) {
						for (int t = 0; t < GAP_YELLOW_TICKS; t++) {
							line[cursor++] = COLOR_YELLOW;
						}
						for (int t = 0; t < GAP_RED_TICKS; t++) {
							line[cursor++] = COLOR_RED;
						}
					} else {
						for (int t = 0; t < GAP_TICKS; t++) {
							line[cursor++] = base;
						}
					}
				}
				if (green) {
					hasGreen = true;
				}
			}
			colors.put(key, line);
			spans.put(key, spansOf(line, period, hasGreen));
		}
		return new Schedule(period, colors, spans);
	}

	/** 每一 tick 距离“当前颜色结束”还有多少 tick（红结束=变绿，所以也等于红灯倒数）。 */
	private static int[] spansOf(byte[] line, int period, boolean hasGreen) {
		int[] span = new int[period];
		boolean changes = false;
		for (int i = 0; i < period; i++) {
			if (line[i] != line[(i + 1) % period]) {
				changes = true;
				break;
			}
		}
		if (!changes) {
			// 整周期一个颜色（全绿或全红）：没有“接下来的变化”，倒数永远不显示
			Arrays.fill(span, period + 400);
			return span;
		}
		int head = 0;
		while (line[head] == line[(head + period - 1) % period]) {
			head++;
		}
		int t = head;
		int done = 0;
		while (done < period) {
			int run = 1;
			while (run < period && line[(t + run) % period] == line[t]) {
				run++;
			}
			for (int k = 0; k < run; k++) {
				span[(t + k) % period] = run - k;
			}
			t = (t + run) % period;
			done += run;
		}
		return span;
	}

	public CustomPhaseJunction copy() {
		CustomPhaseJunction copy = new CustomPhaseJunction(this.id, this.name, this.color,
				this.minX, this.minZ, this.maxX, this.maxZ);
		for (Phase phase : this.phases) {
			copy.phases.add(phase.copy());
		}
		return copy;
	}

	// ---------------------------------------------------------------- 存档 / 网络

	public CompoundTag save() {
		CompoundTag tag = new CompoundTag();
		tag.putInt("id", this.id);
		tag.putString("name", this.name);
		tag.putInt("color", this.color);
		tag.putInt("minX", this.minX);
		tag.putInt("minZ", this.minZ);
		tag.putInt("maxX", this.maxX);
		tag.putInt("maxZ", this.maxZ);
		ListTag list = new ListTag();
		for (Phase phase : this.phases) {
			CompoundTag entry = new CompoundTag();
			entry.putString("name", phase.name);
			entry.putInt("color", phase.color);
			entry.putInt("seconds", phase.seconds);
			entry.put("green", new LongArrayTag(new ArrayList<>(phase.green)));
			entry.put("red", new LongArrayTag(new ArrayList<>(phase.red)));
			entry.put("off", new LongArrayTag(new ArrayList<>(phase.off)));
			list.add(entry);
		}
		tag.put("phases", list);
		return tag;
	}

	public static CustomPhaseJunction load(CompoundTag tag) {
		CustomPhaseJunction junction = new CustomPhaseJunction(
				tag.getInt("id"),
				tag.getString("name"),
				tag.getInt("color"),
				tag.getInt("minX"),
				tag.getInt("minZ"),
				tag.getInt("maxX"),
				tag.getInt("maxZ"));
		ListTag list = tag.getList("phases", Tag.TAG_COMPOUND);
		for (int i = 0; i < list.size(); i++) {
			CompoundTag entry = list.getCompound(i);
			Phase phase = new Phase(entry.getString("name"), entry.getInt("color"), entry.getInt("seconds"));
			if (entry.contains("green", Tag.TAG_LONG_ARRAY)) {
				for (long key : entry.getLongArray("green")) {
					phase.green.add(key);
				}
			}
			if (entry.contains("red", Tag.TAG_LONG_ARRAY)) {
				for (long key : entry.getLongArray("red")) {
					phase.red.add(key);
				}
			}
			if (entry.contains("off", Tag.TAG_LONG_ARRAY)) {
				for (long key : entry.getLongArray("off")) {
					phase.off.add(key);
				}
			}
			junction.phases.add(phase);
		}
		return junction;
	}

	public void write(FriendlyByteBuf buf) {
		buf.writeVarInt(this.id);
		buf.writeUtf(this.name, 64);
		buf.writeInt(this.color);
		buf.writeInt(this.minX);
		buf.writeInt(this.minZ);
		buf.writeInt(this.maxX);
		buf.writeInt(this.maxZ);
		buf.writeVarInt(this.phases.size());
		for (Phase phase : this.phases) {
			buf.writeUtf(phase.name, 64);
			buf.writeInt(phase.color);
			buf.writeVarInt(phase.seconds);
			buf.writeVarInt(phase.green.size());
			for (long key : phase.green) {
				buf.writeLong(key);
			}
			buf.writeVarInt(phase.red.size());
			for (long key : phase.red) {
				buf.writeLong(key);
			}
			buf.writeVarInt(phase.off.size());
			for (long key : phase.off) {
				buf.writeLong(key);
			}
		}
	}

	public static CustomPhaseJunction read(FriendlyByteBuf buf) {
		int id = buf.readVarInt();
		String name = buf.readUtf(64);
		int color = buf.readInt();
		int minX = buf.readInt();
		int minZ = buf.readInt();
		int maxX = buf.readInt();
		int maxZ = buf.readInt();
		CustomPhaseJunction junction = new CustomPhaseJunction(id, name, color, minX, minZ, maxX, maxZ);
		int count = Math.min(buf.readVarInt(), MAX_PHASES);
		for (int i = 0; i < count; i++) {
			Phase phase = new Phase(buf.readUtf(64), buf.readInt(), buf.readVarInt());
			int greenCount = Math.min(buf.readVarInt(), 4096);
			for (int k = 0; k < greenCount; k++) {
				phase.green.add(buf.readLong());
			}
			int redCount = Math.min(buf.readVarInt(), 4096);
			for (int k = 0; k < redCount; k++) {
				phase.red.add(buf.readLong());
			}
			int offCount = Math.min(buf.readVarInt(), 4096);
			for (int k = 0; k < offCount; k++) {
				phase.off.add(buf.readLong());
			}
			junction.phases.add(phase);
		}
		return junction;
	}
}
