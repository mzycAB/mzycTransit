package com.mzycab.mzyctransit.block.entity;

import com.mzycab.mzyctransit.MzycTransit;
import com.mzycab.mzyctransit.block.Display;
import com.mzycab.mzyctransit.block.TrafficLightC3Block;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;

/**
 * 红绿灯的显示承载实体：不参与刻更新，既是灯面的渲染挂载点，也存封灯掩码与初始时间偏移。
 *
 * <p>薄片几何是按 (种类, 朝向, 显示状态) 预先烘焙好的，渲染器每帧按全局时钟算出相位直接取用，
 * 所以服务端不再需要每秒改一次 display 属性——状态不变，区块网格也就不会重建。</p>
 *
 * <p>封灯掩码与时间偏移刻意<b>不</b>放进方块状态：那会让每种灯的方块状态翻几十倍，模型烘焙与启动
 * 都要多背一大截。放在方块实体里只多两个 int，不占方块状态、也不触发区块网格重建；
 * 靠方块实体数据包同步给客户端。</p>
 */
public class TrafficLightDisplayBlockEntity extends BlockEntity {
	private static final String TAG_BANNED = "Banned";
	private static final String TAG_OFFSET = "Offset";

	/** 初始时间偏移上限（秒）：与相位时长上限同一个量级，够做绿波，也不至于填出天文数字。 */
	public static final int MAX_OFFSET_SECONDS = 600;
	/** tick / 秒。 */
	public static final int TICKS_PER_SECOND = 20;

	/** 封灯掩码：红 / 黄 / 绿 / 红数字 / 绿数字各一位，见 {@link TrafficLightC3Block} 的 BAN_* 常量。 */
	private int bannedMask;
	/** 初始时间偏移（tick）：把这道灯的相位时间轴整体后移这么多 tick。0 = 从世界时钟 0 起算。 */
	private int offsetTicks;

	public TrafficLightDisplayBlockEntity(BlockPos pos, BlockState state) {
		super(MzycTransit.TRAFFIC_LIGHT_DISPLAY_BE, pos, state);
	}

	public int bannedMask() {
		return this.bannedMask;
	}

	/** 初始时间偏移（tick）。 */
	public int offsetTicks() {
		return this.offsetTicks;
	}

	public int offsetSeconds() {
		return this.offsetTicks / TICKS_PER_SECOND;
	}

	/** 服务端改封灯掩码：存档标脏，并把方块实体数据发给附近客户端（不重建区块网格）。 */
	public void setBannedMask(int mask) {
		int clamped = mask & TrafficLightC3Block.BAN_ALL;
		if (clamped == this.bannedMask) {
			return;
		}
		this.bannedMask = clamped;
		this.sync();
	}

	/**
	 * 服务端改初始时间偏移（秒）。
	 *
	 * <p>只对“按自己的相位表自走”的灯有意义：相位 1–4 的车道灯 / 人行灯用它错开绿灯起点做绿波。
	 * 相位 6 是按钮触发、相位 5 被自定义相位板接管时以路口时间为准，这两类都不会读这个值。</p>
	 */
	public void setOffsetSeconds(int seconds) {
		int clamped = Math.min(MAX_OFFSET_SECONDS, Math.max(0, seconds)) * TICKS_PER_SECOND;
		if (clamped == this.offsetTicks) {
			return;
		}
		this.offsetTicks = clamped;
		this.sync();
	}

	/** 存档标脏 + 只发方块实体数据（不动方块状态 → 不触发区块网格重建）。 */
	private void sync() {
		this.setChanged();
		if (this.level instanceof ServerLevel serverLevel) {
			// 封灯 / 改偏移都是低频操作，包也很小，直接发给同维度所有玩家，省得算视距边界。
			Packet<?> packet = ClientboundBlockEntityDataPacket.create(this);
			for (ServerPlayer player : serverLevel.players()) {
				player.connection.send(packet);
			}
		}
	}

	@Override
	protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
		super.saveAdditional(tag, registries);
		tag.putInt(TAG_BANNED, this.bannedMask);
		if (this.offsetTicks != 0) {
			tag.putInt(TAG_OFFSET, this.offsetTicks);
		}
	}

	@Override
	protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
		super.loadAdditional(tag, registries);
		this.bannedMask = tag.getInt(TAG_BANNED) & TrafficLightC3Block.BAN_ALL;
		// 旧存档没有这个键 → 0，行为与升级前逐 tick 一致
		this.offsetTicks = Math.min(MAX_OFFSET_SECONDS * TICKS_PER_SECOND,
				Math.max(0, tag.contains(TAG_OFFSET) ? tag.getInt(TAG_OFFSET) : 0));
	}

	/** 进服 / 区块首次下发时也要带上掩码与偏移，否则客户端会以为一盏都没封、也没偏移。 */
	@Override
	public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
		CompoundTag tag = new CompoundTag();
		tag.putInt(TAG_BANNED, this.bannedMask);
		tag.putInt(TAG_OFFSET, this.offsetTicks);
		return tag;
	}

	/**
	 * 某盏灯当前的时间偏移（tick）；方块实体不存在、区块没加载都返回 0。
	 *
	 * <p><b>刻意不加载区块</b>：渲染、拦车判断都会频繁问这个值，{@code level.getChunkSource()
	 * .getChunk(..., false)} 只查已加载的区块，查不到就当没有偏移，绝不把远处的区块拉起来。</p>
	 */
	public static int offsetAt(Level level, BlockPos pos) {
		if (level == null || pos == null) {
			return 0;
		}
		final ChunkAccess chunk = level.getChunkSource().getChunk(pos.getX() >> 4, pos.getZ() >> 4,
				ChunkStatus.FULL, false);
		if (chunk instanceof LevelChunk levelChunk) {
			final BlockEntity entity = levelChunk.getBlockEntity(pos);
			if (entity instanceof TrafficLightDisplayBlockEntity display) {
				return display.offsetTicks;
			}
		}
		return 0;
	}

	@Override
	public Packet<ClientGamePacketListener> getUpdatePacket() {
		return ClientboundBlockEntityDataPacket.create(this);
	}

	/**
	 * 老存档兼容：升级前放置的红绿灯没有方块实体（灯镜与数字过去由方块模型直接画），
	 * 不补建的话它们会一直停在“只剩外壳”的熄灭样子。区块加载时按扇区调色板快速筛一遍，
	 * 只对真正含红绿灯的扇区逐格检查，已有实体则跳过（可重复执行）。
	 */
	public static void ensureDisplayEntities(Level level, LevelChunk chunk) {
		LevelChunkSection[] sections = chunk.getSections();
		BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
		int minY = chunk.getMinBuildHeight();
		int baseX = chunk.getPos().getMinBlockX();
		int baseZ = chunk.getPos().getMinBlockZ();
		for (int index = 0; index < sections.length; index++) {
			LevelChunkSection section = sections[index];
			if (section == null || section.hasOnlyAir()) {
				continue;
			}
			if (!section.maybeHas(state -> state.getBlock() instanceof TrafficLightC3Block)) {
				continue;
			}
			int baseY = minY + index * 16;
			for (int y = 0; y < 16; y++) {
				for (int z = 0; z < 16; z++) {
					for (int x = 0; x < 16; x++) {
						BlockState state = section.getBlockState(x, y, z);
						if (!(state.getBlock() instanceof TrafficLightC3Block)) {
							continue;
						}
						if (state.getValue(TrafficLightC3Block.DISPLAY) == Display.OFF) {
							continue;
						}
						cursor.set(baseX + x, baseY + y, baseZ + z);
						if (chunk.getBlockEntity(cursor) instanceof TrafficLightDisplayBlockEntity) {
							continue;
						}
						chunk.setBlockEntity(new TrafficLightDisplayBlockEntity(cursor.immutable(), state));
					}
				}
			}
		}
	}
}
