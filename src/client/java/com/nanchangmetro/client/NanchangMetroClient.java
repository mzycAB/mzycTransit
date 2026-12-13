package com.nanchangmetro.client;

import net.fabricmc.api.ClientModInitializer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * 原 Crab Mzyc Transit 的客户端入口，已并入 mzycTransit。
 * <p>
 * 合并后不再作为独立模组的 client 入口注册，由 {@code MzycTransitClient#onInitializeClient}
 * 在 MTR 已加载时调用 {@link #init()}。
 * <p>
 * 顺序说明：
 * <ol>
 *   <li>{@link ClientScreens} —— 把两个界面注入主源码集的钩子（必须先于任何右键打开）；</li>
 *   <li>{@link ClientEvents} —— 渲染层 / 方块实体渲染器 / 资源重载监听；</li>
 *   <li>{@link PsdLineColorUpdater} —— 客户端 tick（线路色 / 站名跟随）+ 世界渲染事件（推进门动画、
 *       释放本帧淘汰贴图）；</li>
 *   <li>{@link NcmPsdToneBridge} —— 石斧右键兜底打开 mzycBetterMTR 的提示音界面；</li>
 *   <li>{@link ClientPacketHandlers} —— S2C 包接收（PIDS 时间样式同步）。</li>
 * </ol>
 */
public final class NanchangMetroClient implements ClientModInitializer {

    private static final Logger LOGGER = LoggerFactory.getLogger("NanchangMetro");

    @Override
    public void onInitializeClient() {
        init();
    }

    /** 由 {@code MzycTransitClient} 调用一次；异常只让这一块内容缺席，不影响本体。 */
    public static void init() {
        try {
            ClientScreens.init();
            ClientEvents.init();
            PsdLineColorUpdater.init();
            NcmPsdToneBridge.init();
            ClientPacketHandlers.init();
        } catch (Throwable throwable) {
            LOGGER.error("[NanchangMetro] 合并内容的客户端初始化失败（通常是 MTR 版本不匹配），"
                    + "本部分内容将缺席，mzycTransit 本体继续运行", throwable);
        }
    }
}
