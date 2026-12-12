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
	/**
	 * 避让区间：**完全独立于路口**的一级对象，只按自己的矩形判定（框里有哪些灯就管哪些灯）。
	 *
	 * <p>早先的测试存档把避让区间塞在路口里（NBT 键 {@code avoid}），加载时会被搬到这里，id 重排。</p>
	 */
	private final List<CustomPhaseJunction.AvoidZone> zones = new ArrayList<>();
	private int nextId = 1;
	private int nextZoneId = 1;

	public CustomPhaseData() {
	}

	public static CustomPhaseData get(ServerLevel level) {
		return level.getDataStorage().computeIfAbsent(FACTORY, DATA_NAME);
	}

	public static CustomPhaseData load(CompoundTag tag, HolderLookup.Provider registries) {
		CustomPhaseData data = new CustomPhaseData();
		ListTag list = tag.getList("junctions", Tag.TAG_COMPOUND);
		int maxId = 0;
		List<CustomPhaseJunction.AvoidZone> legacy = new ArrayList<>();
		for (int i = 0; i < list.size(); i++) {
			CompoundTag entry = list.getCompound(i);
			CustomPhaseJunction junction = CustomPhaseJunction.load(entry);
			data.junctions.add(junction);
			maxId = Math.max(maxId, junction.id());
			// 旧格式：避让区间挂在路口里，搬出来（id 在下面统一重排，避免不同路口撞号）
			ListTag old = entry.getList("avoid", Tag.TAG_COMPOUND);
			for (int k = 0; k < old.size(); k++) {
				legacy.add(CustomPhaseJunction.AvoidZone.load(old.getCompound(k)));
			}
		}
		data.nextId = tag.contains("nextId") ? Math.max(tag.getInt("nextId"), maxId + 1) : maxId + 1;

		int maxZoneId = 0;
		ListTag zoneList = tag.getList("zones", Tag.TAG_COMPOUND);
		for (int i = 0; i < zoneList.size(); i++) {
			CustomPhaseJunction.AvoidZone zone = CustomPhaseJunction.AvoidZone.load(zoneList.getCompound(i));
			data.zones.add(zone);
			maxZoneId = Math.max(maxZoneId, zone.id());
		}
		for (CustomPhaseJunction.AvoidZone zone : legacy) {
			zone.setId(++maxZoneId);
			data.zones.add(zone);
		}
		data.nextZoneId = tag.contains("nextZoneId")
				? Math.max(tag.getInt("nextZoneId"), maxZoneId + 1) : maxZoneId + 1;
		return data;
	}

	@Override
	public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
		ListTag list = new ListTag();
		for (CustomPhaseJunction junction : this.junctions) {
			list.add(junction.save());
		}
		tag.put("junctions", list);
		ListTag zoneList = new ListTag();
		for (CustomPhaseJunction.AvoidZone zone : this.zones) {
			zoneList.add(zone.save());
		}
		tag.put("zones", zoneList);
		tag.putInt("nextId", this.nextId);
		tag.putInt("nextZoneId", this.nextZoneId);
		return tag;
	}

	public List<CustomPhaseJunction> junctions() {
		return this.junctions;
	}

	/** 全部避让区间（不分路口，独立一级对象）。 */
	public List<CustomPhaseJunction.AvoidZone> zones() {
		return this.zones;
	}

	public CustomPhaseJunction.AvoidZone zoneById(int id) {
		for (CustomPhaseJunction.AvoidZone zone : this.zones) {
			if (zone.id() == id) {
				return zone;
			}
		}
		return null;
	}

	public int allocateZoneId() {
		return this.nextZoneId++;
	}

	public void addZone(CustomPhaseJunction.AvoidZone zone) {
		this.zones.add(zone);
		this.setDirty(true);
	}

	public boolean removeZone(int id) {
		if (this.zones.removeIf(zone -> zone.id() == id)) {
			this.setDirty(true);
			return true;
		}
		return false;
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
		buf.writeVarInt(this.zones.size());
		for (CustomPhaseJunction.AvoidZone zone : this.zones) {
			zone.write(buf);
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
		int zoneCount = Math.min(buf.readVarInt(), CustomPhaseJunction.MAX_AVOID_ZONES);
		int maxZoneId = 0;
		for (int i = 0; i < zoneCount; i++) {
			CustomPhaseJunction.AvoidZone zone = CustomPhaseJunction.AvoidZone.read(buf);
			data.zones.add(zone);
			maxZoneId = Math.max(maxZoneId, zone.id());
		}
		data.nextZoneId = maxZoneId + 1;
		return data;
	}
}
