package com.mzycab.mzyctransit.mtr;

import com.mojang.logging.LogUtils;
import net.fabricmc.loader.api.FabricLoader;
import org.slf4j.Logger;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 南昌地铁内容（原 Crab Mzyc Transit）在 1.20.1 Fabric 单 jar 里的分流。
 *
 * <p>和 Forge 版同一个思路：MTR 3.2.2 的包名是 {@code mtr.*}，MTR 4.0.5 是 {@code org.mtr.*}，
 * 方块 / 方块实体基类不同，一份代码不可能同时继承，所以 jar 里放两套完整内容：</p>
 * <ul>
 *   <li>{@code com.nanchangmetro.*} —— MTR 4 版（org.mtr.*）；</li>
 *   <li>{@code com.nanchangmetro.mtr3.*} —— MTR 3 版（mtr.*），只多一层包名后缀。</li>
 * </ul>
 *
 * <p>两套注册名（{@code nanchangmetro:xxx}）完全一样，运行期只初始化其中一套，
 * 另一套的类不会被加载，不会重复注册。</p>
 *
 * <p>MTR 仍然是可选依赖：没装 MTR 时两套都不初始化，mzycTransit 本体照常运行。</p>
 */
public final class NanchangBridge {

    private static final Logger LOGGER = LogUtils.getLogger();

    /**
     * 版本串里的 {@code x.y[.z]} 段，取<b>最后一个</b>的主版本号。
     *
     * <p>MTR4 是 {@code 4.0.5}，MTR3 是 {@code 1.20-3.2.2-hotfix-1}（前面挂着 Minecraft 版本），
     * 所以不能取第一个数字。</p>
     */
    private static final Pattern SEGMENT = Pattern.compile("(?<!\\d)(\\d+)\\.\\d+(?:\\.\\d+)?");

    /** MTR3 的模组主类，加载时不需要 Minecraft 类，可以安全探测。 */
    private static final String MTR3_PROBE = "mtr.MTR";
    /** MTR4 的模组主类。 */
    private static final String MTR4_PROBE = "org.mtr.mod.Init";

    private static Boolean mtr4;

    private NanchangBridge() {
    }

    /** 没装 MTR 时整块内容缺席。 */
    public static boolean installed() {
        return FabricLoader.getInstance().isModLoaded("mtr");
    }

    /** 已安装的 MTR 是不是 4.x。 */
    public static boolean mtr4() {
        Boolean cached = mtr4;
        if (cached != null) {
            return cached;
        }
        boolean result = detectMtr4();
        mtr4 = result;
        LOGGER.info("[NanchangMetro] 检测到 MTR {}，使用 {} 版南昌地铁内容",
                installed() ? version() : "(未安装)", result ? "MTR4 / org.mtr" : "MTR3 / mtr");
        return result;
    }

    /** 初始化服务端 / 公共部分（方块、物品、方块实体、创造标签、网络、事件）。 */
    public static void init() {
        if (!installed()) {
            LOGGER.info("[NanchangMetro] 未安装 MTR，南昌地铁内容不注册（mzycTransit 本体不受影响）");
            return;
        }
        boolean four = mtr4();
        try {
            if (four) {
                Mtr4.init();
            } else {
                Mtr3.init();
            }
            LOGGER.info("[NanchangMetro] {} 线内容已初始化", four ? "MTR4" : "MTR3");
        } catch (Throwable throwable) {
            LOGGER.error("[NanchangMetro] 南昌地铁内容初始化失败（通常是 MTR 版本不匹配），"
                    + "本部分内容将缺席，mzycTransit 本体继续运行", throwable);
        }
    }

    private static String version() {
        return FabricLoader.getInstance().getModContainer("mtr")
                .map(container -> container.getMetadata().getVersion().getFriendlyString())
                .orElse("");
    }

    /**
     * 先读版本号（{@code 1.20-3.2.2-hotfix-1} → 3、{@code 4.0.5} → 4），并用类探测交叉校验；
     * 版本号读不出 3 / 4 时纯按类探测。
     */
    private static boolean detectMtr4() {
        String version = version();
        Integer major = majorOf(version);
        if (major != null && (major == 3 || major == 4)) {
            boolean four = major == 4;
            if (!hasClass(four ? MTR4_PROBE : MTR3_PROBE) && hasClass(four ? MTR3_PROBE : MTR4_PROBE)) {
                LOGGER.warn("[NanchangMetro] 版本号 \"{}\" 指向 {} 线，但类探测相反，改按类探测走",
                        version, four ? "MTR4" : "MTR3");
                four = !four;
            }
            return four;
        }
        boolean hasMtr4 = hasClass(MTR4_PROBE);
        boolean hasMtr3 = hasClass(MTR3_PROBE);
        LOGGER.info("[NanchangMetro] MTR 版本号 \"{}\" 判定不了主版本，改按包名探测：{}={}，{}={}",
                version, MTR4_PROBE, hasMtr4, MTR3_PROBE, hasMtr3);
        if (hasMtr4 != hasMtr3) {
            return hasMtr4;
        }
        LOGGER.warn("[NanchangMetro] 无法判定 MTR 版本（版本号 \"{}\"），按 MTR 4 处理", version);
        return true;
    }

    private static Integer majorOf(String version) {
        if (version == null || version.isEmpty()) {
            return null;
        }
        Matcher matcher = SEGMENT.matcher(version);
        Integer last = null;
        while (matcher.find()) {
            try {
                last = Integer.parseInt(matcher.group(1));
            } catch (NumberFormatException ignored) {
                // 超长数字串，忽略
            }
        }
        return last;
    }

    private static boolean hasClass(String name) {
        try {
            Class.forName(name, false, NanchangBridge.class.getClassLoader());
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    /** 延迟解析，避免另一套 MTR 的基类被提前加载。 */
    private static final class Mtr4 {
        private static void init() {
            com.nanchangmetro.NanchangMetro.init();
        }
    }

    private static final class Mtr3 {
        private static void init() {
            com.nanchangmetro.mtr3.NanchangMetro.init();
        }
    }
}
