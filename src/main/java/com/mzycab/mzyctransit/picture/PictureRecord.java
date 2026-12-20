package com.mzycab.mzyctransit.picture;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;

/**
 * 贴在某一面混凝土片墙上的一张图片 / 视频记录。
 *
 * <p>墙面用「朝向 + 平面坐标 + 切向范围 + 高度范围」描述，足以唯一确定任意形状连通片墙的
 * 包围矩形（渲染时按整面墙铺满）。{@code mediaId} 指向 {@link PictureLibrary} 里的条目。</p>
 */
public record PictureRecord(int id, ResourceLocation dimension, int planeX, int planeZ,
		int tMin, int tMax, int yMin, int yMax, Direction facing, String mediaId) {

	/** 片墙所在平面内的水平轴：面向南北时沿 X，面向东西时沿 Z。 */
	public Direction.Axis tangentAxis() {
		return this.facing.getAxis() == Direction.Axis.Z ? Direction.Axis.X : Direction.Axis.Z;
	}

	/** 点击的方块是否落在这面媒体墙上。 */
	public boolean contains(BlockPos pos) {
		if (this.tangentAxis() == Direction.Axis.X) {
			return pos.getZ() == this.planeZ
					&& pos.getX() >= this.tMin && pos.getX() <= this.tMax
					&& pos.getY() >= this.yMin && pos.getY() <= this.yMax;
		}
		return pos.getX() == this.planeX
				&& pos.getZ() >= this.tMin && pos.getZ() <= this.tMax
				&& pos.getY() >= this.yMin && pos.getY() <= this.yMax;
	}

	public boolean sameWall(ResourceLocation dimension, Direction facing, int planeX, int planeZ,
			int tMin, int tMax, int yMin, int yMax) {
		boolean samePlane = this.facing.getAxis() == Direction.Axis.Z
				? this.planeZ == planeZ
				: this.planeX == planeX;
		return this.dimension.equals(dimension) && this.facing == facing
				&& samePlane
				&& this.tMin == tMin && this.tMax == tMax
				&& this.yMin == yMin && this.yMax == yMax;
	}

	public CompoundTag save() {
		CompoundTag tag = new CompoundTag();
		tag.putInt("id", this.id);
		tag.putString("dim", this.dimension.toString());
		tag.putInt("px", this.planeX);
		tag.putInt("pz", this.planeZ);
		tag.putInt("t0", this.tMin);
		tag.putInt("t1", this.tMax);
		tag.putInt("y0", this.yMin);
		tag.putInt("y1", this.yMax);
		tag.putString("facing", this.facing.getName());
		tag.putString("media", this.mediaId);
		return tag;
	}

	public static PictureRecord load(CompoundTag tag) {
		Direction facing = Direction.byName(tag.getString("facing"));
		if (facing == null) {
			facing = Direction.NORTH;
		}
		ResourceLocation dimension = ResourceLocation.tryParse(tag.getString("dim"));
		if (dimension == null) {
			dimension = new ResourceLocation("minecraft", "overworld");
		}
		return new PictureRecord(tag.getInt("id"), dimension,
				tag.getInt("px"), tag.getInt("pz"),
				tag.getInt("t0"), tag.getInt("t1"), tag.getInt("y0"), tag.getInt("y1"),
				facing, tag.getString("media"));
	}

	public void write(FriendlyByteBuf buf) {
		buf.writeVarInt(this.id);
		buf.writeUtf(this.dimension.toString());
		buf.writeInt(this.planeX);
		buf.writeInt(this.planeZ);
		buf.writeInt(this.tMin);
		buf.writeInt(this.tMax);
		buf.writeInt(this.yMin);
		buf.writeInt(this.yMax);
		buf.writeVarInt(this.facing.ordinal());
		buf.writeUtf(this.mediaId);
	}

	public static PictureRecord read(FriendlyByteBuf buf) {
		int id = buf.readVarInt();
		ResourceLocation dimension = ResourceLocation.tryParse(buf.readUtf());
		if (dimension == null) {
			dimension = new ResourceLocation("minecraft", "overworld");
		}
		int planeX = buf.readInt();
		int planeZ = buf.readInt();
		int tMin = buf.readInt();
		int tMax = buf.readInt();
		int yMin = buf.readInt();
		int yMax = buf.readInt();
		int facingIndex = buf.readVarInt();
		Direction[] values = Direction.values();
		Direction facing = facingIndex >= 0 && facingIndex < values.length ? values[facingIndex] : Direction.NORTH;
		String mediaId = buf.readUtf();
		return new PictureRecord(id, dimension, planeX, planeZ, tMin, tMax, yMin, yMax, facing, mediaId);
	}
}