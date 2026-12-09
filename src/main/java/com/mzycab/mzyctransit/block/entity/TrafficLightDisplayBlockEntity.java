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
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;

/**
 * 红绿灯的显示承载实体：不参与刻更新，既是灯面的渲染挂载点，也存封灯掩码。
 *
 * <p>薄片几何是按 (种类, 朝向, 显示状态) 预先烘焙好的，渲染器每帧按全局时钟算出相位直接取用，
 * 所以服务端不再需要每秒改一次 display 属性——状态不变，区块网格也就不会重建。</p>
 *
 * <p>封灯掩码刻意<b>不</b>放进方块状态：那会让每种灯的方块状态翻 32 倍，模型烘焙与启动都要多背一大截。
 * 放在方块实体里只多一个 int，不占方块状态、也不触发区块网格重建；靠方块实体数据包同步给客户端。</p>
 */
public class TrafficLightDisplayBlockEntity extends BlockEntity {
	private static final String TAG_BANNED = "Banned";

	/** 封灯掩码：红 / 黄 / 绿 / 红数字 / 绿数字各一位，见 {@link TrafficLightC3Block} 的 BAN_* 常量。 */
	private int bannedMask;

	public TrafficLightDisplayBlockEntity(BlockPos pos, BlockState state) {
		super(MzycTransit.TRAFFIC_LIGHT_DISPLAY_BE, pos, state);
	}

	public int bannedMask() {
		return this.bannedMask;
	}

	/** 服务端改封灯掩码：存档标脏，并把方块实体数据发给附近客户端（不重建区块网格）。 */
	public void setBannedMask(int mask) {
		int clamped = mask & TrafficLightC3Block.BAN_ALL;
		if (clamped == this.bannedMask) {
			return;
		}
		this.bannedMask = clamped;
		this.setChanged();
		if (this.level instanceof ServerLevel serverLevel) {
			// 只发方块实体数据，不动方块状态 → 不会触发区块网格重建。
			// 封灯是低频操作，包也很小，直接发给同维度所有玩家，省得算视距边界。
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
	}

	@Override
	protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
		super.loadAdditional(tag, registries);
		this.bannedMask = tag.getInt(TAG_BANNED) & TrafficLightC3Block.BAN_ALL;
	}

	/** 进服 / 区块首次下发时也要带上掩码，否则客户端会以为一盏都没封。 */
	@Override
	public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
		CompoundTag tag = new CompoundTag();
		tag.putInt(TAG_BANNED, this.bannedMask);
		return tag;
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
