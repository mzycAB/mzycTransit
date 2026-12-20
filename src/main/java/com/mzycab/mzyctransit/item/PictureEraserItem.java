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
 * 图片黏贴删除器（刷子外观）：右键贴过图片 / 视频的混凝土片墙，删掉这面墙上的媒体。
 */
public class PictureEraserItem extends Item {
	public PictureEraserItem(Properties properties) {
		super(properties);
	}

	@Override
	public InteractionResult useOn(UseOnContext context) {
		Level level = context.getLevel();
		BlockPos pos = context.getClickedPos();
		if (!(level.getBlockState(pos).getBlock() instanceof ConcreteSheetBlock)) {
			return InteractionResult.PASS;
		}
		if (level.isClientSide && MzycTransit.PICTURE_ERASE_ACTION != null) {
			MzycTransit.PICTURE_ERASE_ACTION.apply(pos);
		}
		return InteractionResult.sidedSuccess(level.isClientSide());
	}

	@Override
	public Optional<TooltipComponent> getTooltipImage(ItemStack stack) {
		return Optional.of(new PictureHoverTooltipComponent());
	}
}