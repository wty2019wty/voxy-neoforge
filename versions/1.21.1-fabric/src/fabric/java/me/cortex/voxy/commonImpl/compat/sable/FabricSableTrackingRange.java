package me.cortex.voxy.commonImpl.compat.sable;

import me.cortex.voxy.common.Logger;
import me.cortex.voxy.commonImpl.VoxyCommon;

import java.io.BufferedReader;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/** Fabric 侧实现：从 sable-common.toml 读取 sub_level_tracking_range。 */
public final class FabricSableTrackingRange implements SableTrackingRange {
    private static final double DEFAULT_BLOCKS = 2048.0;

    @Override
    public double readDedicatedServerRangeBlocks() {
        Path configPath = VoxyCommon.getPlatformUtil().getConfigDir().resolve("sable-common.toml");
        if (!Files.exists(configPath)) {
            return DEFAULT_BLOCKS;
        }

        try (BufferedReader reader = Files.newBufferedReader(configPath)) {
            String line;
            while ((line = reader.readLine()) != null) {
                int commentStart = line.indexOf('#');
                if (commentStart >= 0) {
                    line = line.substring(0, commentStart);
                }

                line = line.trim();
                if (!line.startsWith("sub_level_tracking_range")) {
                    continue;
                }

                int assignment = line.indexOf('=');
                if (assignment < 0) {
                    continue;
                }

                double value = Double.parseDouble(line.substring(assignment + 1).trim());
                return Double.isFinite(value) && value > 0.0 ? value : DEFAULT_BLOCKS;
            }
        } catch (IOException | RuntimeException e) {
            Logger.error("Failed to load Sable sub_level_tracking_range for Voxy Sable LOD compatibility", e);
        }
        return DEFAULT_BLOCKS;
    }
}
