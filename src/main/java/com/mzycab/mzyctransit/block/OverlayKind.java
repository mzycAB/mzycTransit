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
	/** 左转灯。 */
	LEFT("left"),
	/** 右转灯。 */
	RIGHT("right"),
	/** 调头灯：∩ 形灯面，箭头朝下折回，箭头在左、柄在右。 */
	UTURN("uturn"),
	/**
	 * 电车直行：有轨电车专用信号。允许通行画白色竖条、禁止通行画蓝色横条、
	 * 过渡显示黄色圆灯，且不叠加倒计时数字。
	 */
	TRAM("tram"),
	/**
	 * 倒计时数码管，单独一层：只画数字笔画，不画灯镜。
	 *
	 * <p>竖向/黄色红绿灯的灯镜与数字本来就在同一坐标系里，一个状态就画全；
	 * 横向红绿灯三盏灯是横向排开的，灯镜要挪到各自颜色那一格，数字却必须留在中灯，
	 * 两者不能一起平移，于是数字拆成这一层单独绘制。</p>
	 */
	DIGIT("digit");

	private final String name;

	OverlayKind(String name) {
		this.name = name;
	}

	@Override
	public String getSerializedName() {
		return this.name;
	}
}
