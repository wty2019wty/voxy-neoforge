package me.cortex.voxy.commonImpl.compat.sable;

/**
 * 读取 Sable 专用服追踪范围的加载器无关接口。
 *
 * <p>Sable 2.0.6 在 NeoForge 侧经 {@code ModConfigSpec} 暴露该值，
 * 在 Fabric 侧写入 {@code sable-common.toml}，故实现按加载器拆分。</p>
 */
public interface SableTrackingRange {
    double readDedicatedServerRangeBlocks();

    /** 由各加载器入口在初始化时注入对应实现（见 FabricVoxyCommon / NeoForgeVoxyCommon）。 */
    static void init(SableTrackingRange impl) {
        SableContraptionRenderDistance.setTrackingRange(impl);
    }
}
