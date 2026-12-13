package com.nanchangmetro.mtr3.client;

import net.fabricmc.api.ClientModInitializer;

/**
 * 原 Crab Mzyc Transit Fabric 的客户端入口，已并入 mzycTransit。
 * <p>
 * 合并后不再单独注册 entrypoint：由 {@code MzycTransitClient} 在检测到 MTR 时调用 {@link #init()}。
 * <p>
 * 顺序说明：
 * <ol>
 *   <li>{@link ClientScreens} —— 把两个石斧界面注入主源码集的钩子；</li>
 *   <li>{@link ClientEvents} —— 渲染层 / 方块实体渲染器 / 资源重载监听；</li>
 *   <li>{@link PsdLineColorUpdater} —— 客户端 tick（线路色 / 站名跟随）+ 世界渲染事件（推进门动画、
 *       释放本帧淘汰贴图）；</li>
 *   <li>{@link NcmPsdToneBridge} —— 石斧右键兜底打开 mzycBetterMTR 的提示音界面；</li>
 *   <li>{@link ClientPacketHandlers} —— S2C 包接收（PIDS 时间样式同步）。</li>
 * </ol>
 */
public final class NanchangMetroClient implements ClientModInitializer {

    /** 兼容旧的入口调用方式。 */
    @Override
    public void onInitializeClient() {
        init();
    }

    /** 由 mzycTransit 的客户端入口在 {@code mtr} 已加载时调用。 */
    public static void init() {
        try {
            ClientScreens.init();
            ClientEvents.init();
            PsdLineColorUpdater.init();
            NcmPsdToneBridge.init();
            ClientPacketHandlers.init();
        } catch (Throwable throwable) {
            com.nanchangmetro.mtr3.NanchangMetro.LOGGER.error(
                    "[NanchangMetro] 合并内容的客户端初始化失败，本部分内容将缺席", throwable);
        }
    }
}
