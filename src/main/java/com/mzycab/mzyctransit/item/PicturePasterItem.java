package com.mzycab.mzyctransit.item;

import com.mzycab.mzyctransit.MzycTransit;
import com.mzycab.mzyctransit.block.ConcreteSheetBlock;
import com.mzycab.mzyctransit.picture.PictureHoverTooltipComponent;
import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.inventory.tooltip.TooltipComponent;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;

import java.util.Optional;

/**
 * 图片黏贴器（刷子外观）：右键混凝土片墙，把图库里当前选中的图片 / 视频贴到整面墙上。
 * 还没有选中任何媒体时，右键会打开选图界面。
 */
public class PicturePasterItem extends Item {
	public PicturePasterItem(Properties properties) {
		super(properties);
	}

	@Override
	public InteractionResult useOn(UseOnContext context) {
		Level level = context.getLevel();
		BlockPos pos = context.getClickedPos();
		if (!(level.getBlockState(pos).getBlock() instanceof ConcreteSheetBlock)) {
			return InteractionResult.PASS;
		}
		if (level.isClientSide) {
			if (MzycTransit.PICTURE_PASTE_ACTION != null) {
				MzycTransit.PICTURE_PASTE_ACTION.apply(pos);
			} else if (MzycTransit.PICTURE_LIBRARY_OPENER != null) {
				MzycTransit.PICTURE_LIBRARY_OPENER.run();
			}
		}
		return InteractionResult.sidedSuccess(level.isClientSide());
	}

	@Override
	public Optional<TooltipComponent> getTooltipImage(ItemStack stack) {
		return Optional.of(new PictureHoverTooltipComponent());
	}
}