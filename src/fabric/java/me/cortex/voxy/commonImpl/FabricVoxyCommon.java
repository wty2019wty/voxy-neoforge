package me.cortex.voxy.commonImpl;

import me.cortex.voxy.common.config.Serialization;
import net.fabricmc.api.ModInitializer;

public class FabricVoxyCommon extends VoxyCommon implements ModInitializer {
    @Override
    public void onInitialize() {
        Serialization.init();
        // Sable 2.0.6 兼容：注入 Fabric 侧追踪范围读取器。
        // 兼容层仅存在于 1.21.1 变体，这里用反射避免 1.20.1 编译期找不到类。
        try {
            Class<?> rangeClass = Class.forName("me.cortex.voxy.commonImpl.compat.sable.SableTrackingRange");
            Object impl = Class.forName("me.cortex.voxy.commonImpl.compat.sable.FabricSableTrackingRange")
                    .getDeclaredConstructor().newInstance();
            rangeClass.getMethod("init", rangeClass).invoke(null, impl);
        } catch (ClassNotFoundException e) {
            // 1.20.1 变体无 Sable 兼容层，跳过
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Failed to init Sable tracking range reader", e);
        }
    }
}
