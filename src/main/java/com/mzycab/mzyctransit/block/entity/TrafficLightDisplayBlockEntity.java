package com.mzycab.mzyctransit.block.entity;

import com.mzycab.mzyctransit.MzycTransit;
import com.mzycab.mzyctransit.block.Display;
import com.mzycab.mzyctransit.block.TrafficLightC3Block;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;

/**
 * 红绿灯的显示承载实体：不带数据、不参与刻更新，只作为方块实体渲染器的挂载点。
 *
 * <p>薄片几何是按 (种类, 朝向, 显示状态) 预先烘焙好的，渲染器每帧按全局时钟算出相位直接取用，
 * 所以服务端不再需要每秒改一次 display 属性——状态不变，区块网格也就不会重建。</p>
 */
public class TrafficLightDisplayBlockEntity extends BlockEntity {
	public TrafficLightDisplayBlockEntity(BlockPos pos, BlockState state) {
		super(MzycTransit.TRAFFIC_LIGHT_DISPLAY_BE, pos, state);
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
