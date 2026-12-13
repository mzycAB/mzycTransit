package com.mzycab.mzyctransit.mtr;

import com.mojang.logging.LogUtils;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.ModList;
import org.slf4j.Logger;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 南昌地铁内容（原 Crab Mzyc Transit）在 1.20.1 Forge 单 jar 里的分流。
 *
 * <p>Forge 1.20.1 有两条并行的 MTR 线：MTR 3.2.2（包名 {@code mtr.*}）与 MTR 4.0.5
 * （包名 {@code org.mtr.*}）。两者的方块 / 方块实体基类不同，同一份代码不可能同时继承，
 * 所以 jar 里放了两套完整的南昌地铁内容：</p>
 * <ul>
 *   <li>{@code com.nanchangmetro.*} —— MTR 4 版（org.mtr.*），原样；</li>
 *   <li>{@code com.nanchangmetro.mtr3.*} —— MTR 3 版（mtr.*），只把包名加了一层后缀，其余不动。</li>
 * </ul>
 *
 * <p>两套的注册名（{@code nanchangmetro:xxx}）完全一样，所以<b>运行期只初始化其中一套</b>：
 * 先按已安装 MTR 的主版本号二选一，版本号读不出来时再按包名探测；另一套的类根本不会被加载，
 * 方块 / 物品 / 方块实体 / 创造标签也就不会重复注册。</p>
 *
 * <p>这也是「本模组不是 MTR 附属模组」的延续：没装 MTR 时两套都不初始化，
 * mzycTransit 本体照常运行。</p>
 */
public final class NanchangBridge {

    private static final Logger LOGGER = LogUtils.getLogger();

    /**
     * 版本串里的 {@code x.y[.z]} 段，用来取主版本号。
     *
     * <p>MTR 的版本写法两种都有：MTR4 是 {@code 4.0.5}，MTR3 是 {@code 1.20.1-3.2.2-hotfix-2}
     * ——前面挂着 Minecraft 版本。所以不能取第一个数字，要取<b>最后一段</b> {@code x.y[.z]} 的 x。</p>
     */
    private static final Pattern SEGMENT = Pattern.compile("(?<!\\d)(\\d+)\\.\\d+(?:\\.\\d+)?");

    /** MTR3 的模组主类（{@code mtr.MTR}），加载时不需要 Minecraft 类，可以安全探测。 */
    private static final String MTR3_PROBE = "mtr.MTR";
    /** MTR4 的模组主类（{@code org.mtr.mod.Init}），同上。 */
    private static final String MTR4_PROBE = "org.mtr.mod.Init";

    private static Boolean mtr4;

    private NanchangBridge() {
    }

    /** 没装 MTR 时整块内容缺席。 */
    public static boolean installed() {
        return ModList.get().isLoaded("mtr");
    }

    /** 已安装的 MTR 是不是 4.x；判定失败时按 4 处理并打一行警告。 */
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

    /**
     * 初始化被选中的那一套内容。
     *
     * <p>必须在 mod 构造阶段调用：方块 / 物品走 {@code DeferredRegister}，
     * 注册动作要赶在 {@code RegisterEvent} 之前挂上 mod 总线。</p>
     */
    public static void init(IEventBus modBus) {
        if (!installed()) {
            LOGGER.info("[NanchangMetro] 未安装 MTR，南昌地铁内容不注册（mzycTransit 本体不受影响）");
            return;
        }
        boolean four = mtr4();
        try {
            if (four) {
                Mtr4.init(modBus);
            } else {
                Mtr3.init(modBus);
            }
            LOGGER.info("[NanchangMetro] {} 线内容已挂上注册总线", four ? "MTR4" : "MTR3");
        } catch (Throwable throwable) {
            LOGGER.error("[NanchangMetro] 南昌地铁内容初始化失败（通常是 MTR 版本不匹配），"
                    + "本部分内容将缺席，mzycTransit 本体继续运行", throwable);
        }
    }

    private static String version() {
        return ModList.get().getModContainerById("mtr")
                .map(container -> container.getModInfo().getVersion().toString())
                .orElse("");
    }

    /**
     * 判定已安装的 MTR 是哪条线。
     *
     * <p>先读版本号：{@code 1.20.1-3.2.2-hotfix-2} → 3，{@code 4.0.5} → 4，{@code 1.20.1-4.0.5} → 4。
     * 版本号里读不出 3 / 4 时（第三方整合包经常改版本串）退回包名探测：
     * MTR3 有 {@code mtr.MTR}，MTR4 有 {@code org.mtr.mod.Init}。</p>
     */
    private static boolean detectMtr4() {
        String version = version();
        Integer major = majorOf(version);
        if (major != null && (major == 3 || major == 4)) {
            boolean four = major == 4;
            // 交叉校验：整合包会改版本串，真正的类在不在才是硬事实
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

    /** 取版本串里最后一个 {@code x.y[.z]} 段的 x；读不出来返回 {@code null}。 */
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
                // 超长数字串，忽略这一段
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

    /** 延迟到真正调用时才解析类，避免另一套 MTR 的基类被提前加载。 */
    private static final class Mtr4 {
        private static void init(IEventBus modBus) {
            com.nanchangmetro.NanchangMetro.init(modBus);
        }
    }

    private static final class Mtr3 {
        private static void init(IEventBus modBus) {
            com.nanchangmetro.mtr3.NanchangMetro.init(modBus);
        }
    }
}
