package me.cortex.voxy.commonImpl;

import me.cortex.voxy.common.config.Serialization;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;

@Mod("voxy")
public class NeoForgeVoxyCommon extends VoxyCommon {
    public NeoForgeVoxyCommon() {
        Serialization.init();
        // Sable 2.0.6 兼容：注入 NeoForge 侧追踪范围读取器（仅 1.21.1 变体有该兼容层；
        // 本入口只有 NeoForge 变体，仍用反射保持与 Fabric 侧一致、避免类加载顺序问题）
        try {
            Class<?> rangeClass = Class.forName("me.cortex.voxy.commonImpl.compat.sable.SableTrackingRange");
            Object impl = Class.forName("me.cortex.voxy.commonImpl.compat.sable.NeoForgeSableTrackingRange")
                    .getDeclaredConstructor().newInstance();
            rangeClass.getMethod("init", rangeClass).invoke(null, impl);
        } catch (ClassNotFoundException e) {
            // 无 Sable 兼容层时跳过
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Failed to init Sable tracking range reader", e);
        }
    }
}
