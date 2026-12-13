package com.nanchangmetro.mtr3.client;

import com.nanchangmetro.mtr3.client.ClientEvents;
import com.nanchangmetro.mtr3.client.NcmPsdToneBridge;
import com.nanchangmetro.mtr3.client.PsdLineColorUpdater;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.eventbus.api.IEventBus;

/**
 * 客户端事件装配。
 * <p>
 * 合并进 mzycTransit 后，两代 MTR 的南昌地铁内容同处一个 jar：{@code @Mod.EventBusSubscriber}
 * 会按 {@code modid} 自动扫描，一份 modid 只能挂一份，而两份类都要能被「按 MTR 版本二选一」。
 * 因此注解已去掉，改成由被选中的那一份在自己的 {@code NanchangMetro.init} 里调用本类注册。
 * <p>
 * 本类只在客户端被加载（调用点包在 {@code DistExecutor.unsafeRunWhenOn(Dist.CLIENT, ...)} 里），
 * 专用服务端不会解析这里的任何客户端类型。
 */
public final class ClientBootstrap {

    private ClientBootstrap() {
    }

    public static void register(IEventBus modBus) {
        // 渲染层 / 方块实体渲染器 / 资源重载监听（原 Bus.MOD + Dist.CLIENT）
        modBus.register(ClientEvents.class);
        // 石斧右键兜底打开提示音界面、客户端 tick 与门动画推进（原 Bus.FORGE + Dist.CLIENT）
        MinecraftForge.EVENT_BUS.register(NcmPsdToneBridge.class);
        MinecraftForge.EVENT_BUS.register(PsdLineColorUpdater.class);
    }
}