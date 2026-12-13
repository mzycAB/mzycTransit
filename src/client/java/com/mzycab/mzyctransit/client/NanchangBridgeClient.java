package com.mzycab.mzyctransit.client;

import com.mojang.logging.LogUtils;
import com.mzycab.mzyctransit.mtr.NanchangBridge;
import org.slf4j.Logger;

/**
 * 南昌地铁内容的客户端分流（与主源码集的 {@link NanchangBridge} 配套）。
 *
 * <p>客户端类在 split source sets 的 {@code src/client} 里，主源码集看不见，
 * 所以「选哪一套客户端入口」这件事必须由客户端侧自己判断一次。</p>
 */
public final class NanchangBridgeClient {

    private static final Logger LOGGER = LogUtils.getLogger();

    private NanchangBridgeClient() {
    }

    /** 初始化被选中那一套的客户端部分（界面注入、渲染层、tick、包接收）。 */
    public static void init() {
        if (!NanchangBridge.installed()) {
            return;
        }
        boolean four = NanchangBridge.mtr4();
        try {
            if (four) {
                Mtr4.init();
            } else {
                Mtr3.init();
            }
            LOGGER.info("[NanchangMetro] {} 线客户端内容已初始化", four ? "MTR4" : "MTR3");
        } catch (Throwable throwable) {
            LOGGER.error("[NanchangMetro] 南昌地铁客户端内容初始化失败，本部分内容将缺席", throwable);
        }
    }

    private static final class Mtr4 {
        private static void init() {
            com.nanchangmetro.client.NanchangMetroClient.init();
        }
    }

    private static final class Mtr3 {
        private static void init() {
            com.nanchangmetro.mtr3.client.NanchangMetroClient.init();
        }
    }
}
