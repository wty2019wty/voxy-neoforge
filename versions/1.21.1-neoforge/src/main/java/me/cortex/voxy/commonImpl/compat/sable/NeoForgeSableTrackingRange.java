package me.cortex.voxy.commonImpl.compat.sable;

import me.cortex.voxy.common.Logger;

/** NeoForge 侧实现：经 Sable 的 ModConfigSpec 读取追踪范围。 */
public final class NeoForgeSableTrackingRange implements SableTrackingRange {
    private static final double DEFAULT_BLOCKS = 2048.0;

    @Override
    public double readDedicatedServerRangeBlocks() {
        try {
            double value = dev.ryanhcode.sable.SableConfig.SUB_LEVEL_TRACKING_RANGE.getAsDouble();
            return Double.isFinite(value) && value > 0.0 ? value : DEFAULT_BLOCKS;
        } catch (RuntimeException | LinkageError e) {
            Logger.error("Failed to read Sable tracking range for Voxy Sable LOD compatibility", e);
            return DEFAULT_BLOCKS;
        }
    }
}
