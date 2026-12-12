package com.mzycab.mzyctransit.traffic;

import com.mzycab.mzyctransit.block.Display;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.LongArrayTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.FriendlyByteBuf;

import java.util.ArrayList;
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
	/** 单个路口最多几个避让区间；网络与存档都按这个上限截断。 */
	public static final int MAX_AVOID_ZONES = 16;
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

	/**
	 * 路口里的「避让区间」：一块带名字与颜色的矩形。
	 *
	 * <p>判定口径（用户定）：一条避让链的<b>入口节点与出口节点都落在框内</b>才算命中这个框；
	 * 命中后框内<b>此刻为绿</b>的灯（含相位 6）按避让时序走，红 / 黄 / 关的灯保持自身，
	 * 逐灯连线让位（区域优先于连线）。</p>
	 */
	public static final class AvoidZone {
		private int id;
		private String name;
		private int color;
		private int minX;
		private int minZ;
		private int maxX;
		private int maxZ;

		public AvoidZone(int id, String name, int color, int x1, int z1, int x2, int z2) {
			this.id = id;
			this.name = name == null ? "" : name;
			this.color = color & 0xFFFFFF;
			setRect(x1, z1, x2, z2);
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

		public void setRect(int x1, int z1, int x2, int z2) {
			this.minX = Math.min(x1, x2);
			this.maxX = Math.max(x1, x2);
			this.minZ = Math.min(z1, z2);
			this.maxZ = Math.max(z1, z2);
		}

		public boolean contains(int x, int z) {
			return x >= this.minX && x <= this.maxX && z >= this.minZ && z <= this.maxZ;
		}

		public boolean contains(int x1, int z1, int x2, int z2) {
			return contains(x1, z1) && contains(x2, z2);
		}

		public AvoidZone copy() {
			return new AvoidZone(this.id, this.name, this.color, this.minX, this.minZ, this.maxX, this.maxZ);
		}

		public void write(FriendlyByteBuf buf) {
			buf.writeVarInt(this.id);
			buf.writeUtf(this.name, 64);
			buf.writeInt(this.color);
			buf.writeInt(this.minX);
			buf.writeInt(this.minZ);
			buf.writeInt(this.maxX);
			buf.writeInt(this.maxZ);
		}

		public static AvoidZone read(FriendlyByteBuf buf) {
			return new AvoidZone(buf.readVarInt(), buf.readUtf(64), buf.readInt(),
					buf.readInt(), buf.readInt(), buf.readInt(), buf.readInt());
		}

		public CompoundTag save() {
			CompoundTag tag = new CompoundTag();
			tag.putInt("id", this.id);
			tag.putString("name", this.name);
			tag.putInt("color", this.color);
			tag.putInt("minX", this.minX);
			tag.putInt("minZ", this.minZ);
			tag.putInt("maxX", this.maxX);
			tag.putInt("maxZ", this.maxZ);
			return tag;
		}

		public static AvoidZone load(CompoundTag tag) {
			return new AvoidZone(tag.getInt("id"), tag.getString("name"), tag.getInt("color"),
					tag.getInt("minX"), tag.getInt("minZ"), tag.getInt("maxX"), tag.getInt("maxZ"));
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

	/** 整周期颜色表，按需生成；任何改动都要 {@link #invalidate()}。 */
	private transient Schedule schedule;

	/** 一段同色区间：{@code [start, start + length)} 落在周期内，段与段首尾相接。 */
	private static final class Run {
		private final int start;
		private final int length;
		private final byte color;

		private Run(int start, int length, byte color) {
			this.start = start;
			this.length = length;
			this.color = color;
		}
	}

	/** 一列灯的整周期颜色，按“同色区段”存：段数只跟相位切换次数有关，与周期长短无关。 */
	private static final class Lane {
		private final Run[] runs;

		private Lane(Run[] runs) {
			this.runs = runs;
		}

		/** 周期内第 {@code t} tick 落在哪一段；段数通常只有十几个，二分即可。 */
		private Run runAt(int t) {
			if (this.runs[0].start > t) {
				// t 落在“跨周期边界”的最后一段里
				return this.runs[this.runs.length - 1];
			}
			Run found = this.runs[0];
			int low = 1;
			int high = this.runs.length - 1;
			while (low <= high) {
				int mid = (low + high) >>> 1;
				if (this.runs[mid].start <= t) {
					found = this.runs[mid];
					low = mid + 1;
				} else {
					high = mid - 1;
				}
			}
			return found;
		}
	}

	private static final class Schedule {
		private final int period;
		private final Map<Long, Lane> lanes;

		private Schedule(int period, Map<Long, Lane> lanes) {
			this.period = period;
			this.lanes = lanes;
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
		Lane lane = plan.lanes.get(columnKey);
		if (lane == null) {
			// 路口里没有任何相位设置过这一列：不接管，灯保持自身黄闪
			return null;
		}
		int t = (int) Math.floorMod(gameTime, (long) plan.period);
		Run run = lane.runAt(t);
		if (run.color == COLOR_UNSET) {
			// 本相位这一列是“闪”：不接管，灯保持自身黄闪
			return null;
		}
		if (run.color == COLOR_OFF) {
			// 本相位这一列是“关”：灯壳全灭，不亮任何灯
			return Display.OFF;
		}
		int digit = (remainingOf(plan, lane, run, t) + DIGIT_STEP - 1) / DIGIT_STEP;
		switch (run.color) {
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
		Lane lane = plan.lanes.get(columnKey);
		if (lane == null) {
			return -1;
		}
		int t = (int) Math.floorMod(gameTime, (long) plan.period);
		Run run = lane.runAt(t);
		return run.color == COLOR_GREEN ? remainingOf(plan, lane, run, t) : -1;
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

		// 每列只记“同色区段”，不再铺逐 tick 数组：内存与构建时间都只跟相位切换次数成正比，
		// 与相位时长、列数无关。旧实现是每列 byte[period] + int[period]，长周期下能吃掉几十 MB。
		Map<Long, Lane> lanes = new HashMap<>();
		List<Run> runs = new ArrayList<>(count * 2 + 2);
		for (long key : columns) {
			runs.clear();
			int cursor = 0;
			for (int i = 0; i < count; i++) {
				boolean green = this.phases.get(i).isGreen(key);
				byte base = green ? COLOR_GREEN
						: this.phases.get(i).stateOf(key) == LIGHT_RED ? COLOR_RED
						: this.phases.get(i).stateOf(key) == LIGHT_OFF ? COLOR_OFF : COLOR_UNSET;
				cursor = appendRun(runs, cursor, base, durations[i]);
				if (gap[i]) {
					boolean nextGreen = this.phases.get((i + 1) % count).isGreen(key);
					if (green && !nextGreen) {
						cursor = appendRun(runs, cursor, COLOR_YELLOW, GAP_YELLOW_TICKS);
						cursor = appendRun(runs, cursor, COLOR_RED, GAP_RED_TICKS);
					} else {
						cursor = appendRun(runs, cursor, base, GAP_TICKS);
					}
				}
			}
			lanes.put(key, new Lane(canonicalRuns(runs, period)));
		}
		return new Schedule(period, lanes);
	}

	/** 追加一段；和上一段同色就并进去，保证“同色只有一个段”。 */
	private static int appendRun(List<Run> runs, int cursor, byte color, int length) {
		if (length <= 0) {
			return cursor;
		}
		if (!runs.isEmpty()) {
			Run last = runs.get(runs.size() - 1);
			if (last.color == color) {
				runs.set(runs.size() - 1, new Run(last.start, last.length + length, color));
				return cursor + length;
			}
		}
		runs.add(new Run(cursor, length, color));
		return cursor + length;
	}

	/**
	 * 环形首尾同色时并成一段：把周期起点那一段并进最后一段，最后一段因此跨过周期边界。
	 * 查询时 {@link Lane#runAt(int)} 负责把落在边界另一侧的时刻指回这一段。
	 */
	private static Run[] canonicalRuns(List<Run> runs, int period) {
		if (runs.size() > 1 && runs.get(0).color == runs.get(runs.size() - 1).color) {
			Run first = runs.remove(0);
			Run last = runs.get(runs.size() - 1);
			runs.set(runs.size() - 1, new Run(last.start, last.length + first.length, last.color));
		}
		return runs.toArray(new Run[0]);
	}

	/**
	 * 当前这一段还剩多少 tick（含当前 tick）：红段就是红灯倒数，绿段就是绿灯剩余。
	 *
	 * <p>整周期同色时没有“下一次变化”，按 {@code period + 400} 返回，和旧实现一致，
	 * 这样数字永远超过 10/15 的上限，不会显示读秒。</p>
	 */
	private static int remainingOf(Schedule plan, Lane lane, Run run, int t) {
		if (lane.runs.length == 1) {
			return plan.period + 400;
		}
		int end = run.start + run.length;
		// 最后一段跨周期边界时，边界另一侧的时刻要按“绕回来”的距离算
		return end > plan.period && t < run.start ? end - plan.period - t : end - t;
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
