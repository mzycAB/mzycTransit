package com.nanchangmetro.mtr3.client;

import com.nanchangmetro.mtr3.compat.ScreenHooks;

/**
 * 客户端「打开界面」入口的装配。
 * <p>
 * 合并进 mzycTransit 后使用 Fabric 的 split source sets：方块类在主源码集里，
 * 不能直接引用本源码集的 Screen 类。主源码集只留一个中立钩子
 * {@link ScreenHooks}，由本类在客户端启动时把真正实现注入进去。
 * <p>
 * 注意：这里的方法签名与赋值目标都不出现任何客户端类型，
 * 专用服务端只要不调用 {@link #init()} 就不会加载 GUI 类。
 */
public final class ClientScreens {

    private ClientScreens() {
    }

    /** 由客户端入口调用一次，把两个界面注入主源码集的钩子。 */
    public static void init() {
        ScreenHooks.PIDS_TIME_STYLE = PidsTimeStyleScreen::open;
        ScreenHooks.STATION_NAME_CONFIG = StationNameConfigScreen::open;
    }
}
