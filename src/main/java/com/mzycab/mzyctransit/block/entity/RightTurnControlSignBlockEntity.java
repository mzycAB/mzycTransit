package com.mzycab.mzyctransit.block.entity;

import com.mzycab.mzyctransit.MzycTransit;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/**
 * 右转控制牌的承载实体：不参与刻更新，只作为
 * {@link com.mzycab.mzyctransit.client.RightTurnControlSignRenderer} 的挂载点，
 * 让「右转控制」四个字以自发光层叠在牌面上。
 *
 * <p>石斧右键可以「屏蔽」这块牌子：屏蔽后 {@code banned} 为真，渲染端把文字层的亮度压到接近熄灭，
 * 牌子上的字就不再发光。屏蔽状态存在这里（不进方块状态），改完把方块实体数据推给附近客户端。</p>
 */
public class RightTurnControlSignBlockEntity extends BlockEntity {
	/** 存档键：屏蔽后牌子上的字不再发光。 */
	private static final String BANNED_KEY = "banned";

	private boolean banned;

	public RightTurnControlSignBlockEntity(BlockPos pos, BlockState state) {
		super(MzycTransit.RIGHT_TURN_CONTROL_SIGN_BE, pos, state);
	}

	/** 这块牌子是不是被屏蔽了（屏蔽 = 字不发光）。 */
	public boolean banned() {
		return this.banned;
	}

	/** 服务端改屏蔽状态：存档标脏，并把方块实体数据发给附近客户端（不重建区块网格）。 */
	public void setBanned(boolean banned) {
		if (this.banned == banned) {
			return;
		}
		this.banned = banned;
		this.setChanged();
		if (this.level != null) {
			this.level.sendBlockUpdated(this.worldPosition, this.getBlockState(), this.getBlockState(),
					Block.UPDATE_CLIENTS);
		}
	}

	@Override
	protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
		super.saveAdditional(tag, registries);
		tag.putBoolean(BANNED_KEY, this.banned);
	}

	@Override
	protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
		super.loadAdditional(tag, registries);
		this.banned = tag.getBoolean(BANNED_KEY);
	}

	@Override
	public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
		return this.saveWithoutMetadata(registries);
	}

	@Override
	public ClientboundBlockEntityDataPacket getUpdatePacket() {
		return ClientboundBlockEntityDataPacket.create(this);
	}
}
