package com.mzycab.mzyctransit.block.entity;

import com.mzycab.mzyctransit.MzycTransit;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

/**
 * 右转控制牌的承载实体：不参与刻更新，只作为
 * {@link com.mzycab.mzyctransit.client.RightTurnControlSignRenderer} 的挂载点，
 * 让「右转控制」四个字以自发光层叠在牌面上。
 *
 * <p>石斧右键可以「屏蔽」这块牌子：屏蔽后 {@code banned} 为真，渲染端把文字层的亮度压到接近熄灭，
 * 牌子上的字就不再发光。屏蔽状态存在这里（不进方块状态），改完把方块实体数据推给附近客户端。</p>
 */
public class RightTurnControlSignBlockEntity extends BlockEntity {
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
		// 26.3 的 ServerLevel.sendBlockUpdated 在“碰撞形状没变”时会直接 return
		// （javap：Shapes.joinIsNotEmpty(...NOT_SAME) 为假就返回），方块状态没动就一个包也发不出去。
		// 所以和灯面一样：只发方块实体数据，直接给同维度所有玩家，不依赖 sendBlockUpdated。
		if (this.level instanceof ServerLevel serverLevel) {
			Packet<?> packet = ClientboundBlockEntityDataPacket.create(this);
			for (ServerPlayer player : serverLevel.players()) {
				player.connection.send(packet);
			}
		}
	}

	@Override
	protected void saveAdditional(ValueOutput output) {
		super.saveAdditional(output);
		output.putBoolean("banned", this.banned);
	}

	@Override
	protected void loadAdditional(ValueInput input) {
		super.loadAdditional(input);
		this.banned = input.getBooleanOr("banned", false);
	}

	/** 进服 / 区块首次下发时也要带上屏蔽状态，否则客户端会以为字还亮着。 */
	@Override
	public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
		return this.saveCustomOnly(registries);
	}

	@Override
	public ClientboundBlockEntityDataPacket getUpdatePacket() {
		return ClientboundBlockEntityDataPacket.create(this);
	}
}
