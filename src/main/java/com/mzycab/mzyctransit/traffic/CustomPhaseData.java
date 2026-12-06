package com.mzycab.mzyctransit.traffic;

import com.mzycab.mzyctransit.block.Display;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.ArrayList;
import java.util.List;

/**
 * 存档里的全部自定义路口（按维度各存一份）。
 *
 * <p>用 {@link SavedData} 挂在 {@link ServerLevel} 上，和区块一起存盘；客户端不读这个类，
 * 只接收服务端广播过来的只读副本（见客户端 {@code CustomPhaseClientData}）。</p>
 */
public final class CustomPhaseData extends SavedData {
	public static final String DATA_NAME = "mzyc_custom_phase";

	private static final SavedData.Factory<CustomPhaseData> FACTORY =
			new SavedData.Factory<>(CustomPhaseData::new, CustomPhaseData::load, null);

	private final List<CustomPhaseJunction> junctions = new ArrayList<>();
	private int nextId = 1;

	public CustomPhaseData() {
	}

	public static CustomPhaseData get(ServerLevel level) {
		return level.getDataStorage().computeIfAbsent(FACTORY, DATA_NAME);
	}

	public static CustomPhaseData load(CompoundTag tag, HolderLookup.Provider registries) {
		CustomPhaseData data = new CustomPhaseData();
		ListTag list = tag.getList("junctions", Tag.TAG_COMPOUND);
		int maxId = 0;
		for (int i = 0; i < list.size(); i++) {
			CustomPhaseJunction junction = CustomPhaseJunction.load(list.getCompound(i));
			data.junctions.add(junction);
			maxId = Math.max(maxId, junction.id());
		}
		data.nextId = tag.contains("nextId") ? Math.max(tag.getInt("nextId"), maxId + 1) : maxId + 1;
		return data;
	}

	@Override
	public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
		ListTag list = new ListTag();
		for (CustomPhaseJunction junction : this.junctions) {
			list.add(junction.save());
		}
		tag.put("junctions", list);
		tag.putInt("nextId", this.nextId);
		return tag;
	}

	public List<CustomPhaseJunction> junctions() {
		return this.junctions;
	}

	public CustomPhaseJunction byId(int id) {
		for (CustomPhaseJunction junction : this.junctions) {
			if (junction.id() == id) {
				return junction;
			}
		}
		return null;
	}

	public int allocateId() {
		return this.nextId++;
	}

	public void add(CustomPhaseJunction junction) {
		this.junctions.add(junction);
		this.setDirty(true);
	}

	public boolean remove(int id) {
		if (this.junctions.removeIf(junction -> junction.id() == id)) {
			this.setDirty(true);
			return true;
		}
		return false;
	}

	/** 包含这一列、且有相位的第一个路口；没有返回 null。 */
	public CustomPhaseJunction controlling(int x, int z) {
		for (CustomPhaseJunction junction : this.junctions) {
			if (junction.hasPhases() && junction.contains(x, z)) {
				return junction;
			}
		}
		return null;
	}

	/** 某盏灯现在由路口相位决定的显示形态；没有路口接管（或路口还没有相位）时返回 null。 */
	public Display displayAt(BlockPos pos, long gameTime) {
		CustomPhaseJunction junction = controlling(pos.getX(), pos.getZ());
		if (junction == null) {
			return null;
		}
		return junction.display(CustomPhaseJunction.columnKey(pos.getX(), pos.getZ()), gameTime);
	}

	/** 某盏灯当前绿灯段还剩多少 tick；没有路口接管或不是绿灯返回 {@code -1}。 */
	public int greenRemainingAt(BlockPos pos, long gameTime) {
		CustomPhaseJunction junction = controlling(pos.getX(), pos.getZ());
		if (junction == null) {
			return -1;
		}
		return junction.greenRemaining(CustomPhaseJunction.columnKey(pos.getX(), pos.getZ()), gameTime);
	}

	public void write(FriendlyByteBuf buf) {
		buf.writeVarInt(this.junctions.size());
		for (CustomPhaseJunction junction : this.junctions) {
			junction.write(buf);
		}
	}

	public static CustomPhaseData read(FriendlyByteBuf buf) {
		CustomPhaseData data = new CustomPhaseData();
		int count = Math.min(buf.readVarInt(), 128);
		int maxId = 0;
		for (int i = 0; i < count; i++) {
			CustomPhaseJunction junction = CustomPhaseJunction.read(buf);
			data.junctions.add(junction);
			maxId = Math.max(maxId, junction.id());
		}
		data.nextId = maxId + 1;
		return data;
	}
}
