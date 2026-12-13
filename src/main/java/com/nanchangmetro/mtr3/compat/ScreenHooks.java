package com.nanchangmetro.mtr3.compat;

import net.minecraft.core.BlockPos;

import java.util.function.Consumer;

/**
 * 主源码集 → 客户端界面的「打开界面」钩子。
 * <p>
 * 合并进 mzycTransit 后，本模组采用 Fabric 的 split source sets：
 * {@code src/main} 编译时看不到 {@code src/client} 的类，而 {@code BlockNcmPids} /
 * {@code BlockNcmStationNameWall} 又在主源码集里，不能直接引用 {@code PidsTimeStyleScreen} /
 * {@code StationNameConfigScreen}。这里保留一个只依赖 {@link BlockPos} 的中立类，
 * 由客户端入口 {@code com.nanchangmetro.mtr3.client.ClientScreens#init()} 在启动时注入真正实现；
 * 专用服务端上两个字段保持空实现，右键只做分支判断、不加载任何 GUI 类。
 */
public final class ScreenHooks {

    /** PIDS 时间样式界面（石斧右键 PIDS）。 */
    public static volatile Consumer<BlockPos> PIDS_TIME_STYLE = pos -> {
    };
    /** 站名设定界面（石斧右键站名牌）。 */
    public static volatile Consumer<BlockPos> STATION_NAME_CONFIG = pos -> {
    };

    private ScreenHooks() {
    }

    public static void openPidsTimeStyle(BlockPos pos) {
        PIDS_TIME_STYLE.accept(pos);
    }

    public static void openStationNameConfig(BlockPos pos) {
        STATION_NAME_CONFIG.accept(pos);
    }
}
