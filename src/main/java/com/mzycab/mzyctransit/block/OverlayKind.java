package com.mzycab.mzyctransit.block;

import net.minecraft.util.StringRepresentable;

/**
 * 红绿灯的显示部件种类：决定薄片用哪一套几何（灯镜圆片 / 左转箭头 / 右转箭头）。
 *
 * <p>它与 {@link Display} 一起构成“显示部件索引方块”的两条状态轴，方块实体渲染器
 * 拿这两条轴查出一张已经烘焙好的薄片模型，再把它画在灯腔里。索引方块本身从不放置。
 * 具体某道灯用哪一套，由 {@link TrafficLightC3Block#overlayKind()} 决定。</p>
 */
public enum OverlayKind implements StringRepresentable {
	NONE("none"),
	/** 直行灯（圆形版）：一枚圆形灯镜。 */
	C3("c3"),
	/** 直行灯（箭头版）：灯面上是一枚直行箭头。 */
	STRAIGHT("straight"),
	/** 左转灯（调头暂用同一套箭头占位）。 */
	LEFT("left"),
	/** 右转灯。 */
	RIGHT("right");

	private final String name;

	OverlayKind(String name) {
		this.name = name;
	}

	@Override
	public String getSerializedName() {
		return this.name;
	}
}
