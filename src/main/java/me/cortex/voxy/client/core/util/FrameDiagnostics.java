package me.cortex.voxy.client.core.util;

import me.cortex.voxy.common.Logger;

/**
 * 帧诊断工具：用于定位“游戏运行中周期性卡一下”的来源。
 *
 * <p>默认关闭，只有加 JVM 参数后才会产生任何日志：
 * <pre>
 *   -Dvoxy.frameDiagnostics=true
 *   -Dvoxy.frameDiagnostics.gapMs=50      // 帧间隔超过多少毫秒算一次“卡顿”，默认 50
 *   -Dvoxy.frameDiagnostics.voxyMs=20     // voxy 自身渲染超过多少毫秒算一次“慢帧”，默认 20
 * </pre>
 *
 * <p>判读方式：
 * <ul>
 *   <li>帧间隔大、voxy 耗时小 =&gt; 卡顿来自 voxy 之外（主线程、区块上传、GC、其它 mod）</li>
 *   <li>帧间隔大、voxy 耗时也大 =&gt; 卡顿确实来自 voxy 的渲染路径</li>
 * </ul>
 *
 * <p>由于 voxy 每帧只在 Sodium 的 CUTOUT 阶段渲染一次，两次
 * {@link #onFrameStart} 之间的差值就是完整的帧间隔。
 */
public final class FrameDiagnostics {
    /** 总开关，仅通过 JVM 参数开启。 */
    public static final boolean ENABLED = Boolean.getBoolean("voxy.frameDiagnostics");

    // 帧间隔阈值（判断“卡顿”）与 voxy 自身耗时阈值（判断“慢帧”）
    private static final long GAP_THRESHOLD_NS = Long.getLong("voxy.frameDiagnostics.gapMs", 50L) * 1_000_000L;
    private static final long VOXY_THRESHOLD_NS = Long.getLong("voxy.frameDiagnostics.voxyMs", 20L) * 1_000_000L;

    // 同类事件日志的最小间隔，避免卡顿狂刷日志把磁盘拖爆
    private static final long EVENT_LOG_INTERVAL_NS = 250_000_000L;
    // 周期汇总间隔
    private static final long SUMMARY_INTERVAL_NS = 10_000_000_000L;

    private static long lastFrameStart = 0;
    private static long lastFrameVoxyNs = 0;
    private static long lastGapLogTime = 0;
    private static long lastSlowFrameLogTime = 0;

    private static long windowStart = 0;
    private static int windowFrames = 0;
    private static int windowGapCount = 0;
    private static int windowSlowFrameCount = 0;
    private static long windowMaxGapNs = 0;
    private static long windowMaxVoxyNs = 0;

    // 最近一次“慢帧”的细节，用于汇总时打印
    private static long lastBreakdownDynamic = 0;
    private static long lastBreakdownMain = 0;
    private static long lastBreakdownPost = 0;
    private static long lastBreakdownModel = 0;
    private static long lastBreakdownTransfer = 0;
    private static long lastBreakdownCleanup = 0;
    private static int lastMeshQueue = 0;
    private static int lastModelQueue = 0;
    private static long lastGeometryUsed = 0;
    private static long lastGeometryCapacity = 0;

    private FrameDiagnostics() {}

    /**
     * 每帧进入 voxy 渲染时调用。
     *
     * @param now 当前 {@link System#nanoTime()}
     */
    public static void onFrameStart(long now) {
        if (!ENABLED) {
            return;
        }
        if (windowStart == 0) {
            windowStart = now;
        }

        if (lastFrameStart != 0) {
            long interval = now - lastFrameStart;
            windowFrames++;
            if (interval > windowMaxGapNs) {
                windowMaxGapNs = interval;
            }
            if (interval > GAP_THRESHOLD_NS) {
                windowGapCount++;
                if (now - lastGapLogTime > EVENT_LOG_INTERVAL_NS) {
                    lastGapLogTime = now;
                    Logger.warn(String.format(
                            "FrameDiag: 帧间隔 %.1fms（上一帧 voxy 渲染 %.1fms）",
                            interval / 1_000_000.0, lastFrameVoxyNs / 1_000_000.0));
                }
            }
        }
        lastFrameStart = now;
    }

    /**
     * 每帧 voxy 渲染结束时调用，附带各分段耗时（单位纳秒）。
     *
     * @param voxyNs     本帧 voxy 自身的总耗时
     * @param now        当前 {@link System#nanoTime()}
     * @param dynamicNs  动态同步段（下载流/节点同步/清理）
     * @param mainNs     主渲染段（剔除包围盒+管线）
     * @param postNs     后处理段（上传流/渲染距离/模型烘焙）
     * @param modelNs    模型烘焙段
     * @param transferNs 几何上传段
     * @param cleanupNs  清理操作段
     */
    public static void onFrameEnd(long now, long voxyNs, long dynamicNs, long mainNs, long postNs,
                                  long modelNs, long transferNs, long cleanupNs,
                                  int meshQueue, int modelQueue, long geometryUsed, long geometryCapacity) {
        if (!ENABLED) {
            return;
        }

        if (voxyNs > windowMaxVoxyNs) {
            windowMaxVoxyNs = voxyNs;
        }
        lastFrameVoxyNs = voxyNs;

        lastBreakdownDynamic = dynamicNs;
        lastBreakdownMain = mainNs;
        lastBreakdownPost = postNs;
        lastBreakdownModel = modelNs;
        lastBreakdownTransfer = transferNs;
        lastBreakdownCleanup = cleanupNs;
        lastMeshQueue = meshQueue;
        lastModelQueue = modelQueue;
        lastGeometryUsed = geometryUsed;
        lastGeometryCapacity = geometryCapacity;

        if (voxyNs > VOXY_THRESHOLD_NS) {
            windowSlowFrameCount++;
            if (now - lastSlowFrameLogTime > EVENT_LOG_INTERVAL_NS) {
                lastSlowFrameLogTime = now;
                Logger.warn(String.format(
                        "FrameDiag: voxy 渲染耗时 %.1fms [dynamic=%.1f, main=%.1f, post=%.1f, model=%.1f, upload=%.1f, cleanup=%.1f]"
                                + " meshQueue=%d modelQueue=%d geometry=%d/%dMB",
                        voxyNs / 1_000_000.0,
                        dynamicNs / 1_000_000.0, mainNs / 1_000_000.0, postNs / 1_000_000.0,
                        modelNs / 1_000_000.0, transferNs / 1_000_000.0, cleanupNs / 1_000_000.0,
                        meshQueue, modelQueue,
                        geometryUsed >> 20, geometryCapacity >> 20));
            }
        }

        if (now - windowStart >= SUMMARY_INTERVAL_NS) {
            logSummary(now);
        }
    }

    private static void logSummary(long now) {
        double seconds = (now - windowStart) / 1_000_000_000.0;
        Logger.info(String.format(
                "FrameDiag: %.1fs 汇总 frames=%d fps=%.1f | 帧间隔>%.0fms 次数=%d 最大=%.1fms | "
                        + "voxy>%.0fms 次数=%d 最大=%.1fms | 最近慢帧 [dynamic=%.1f main=%.1f post=%.1f model=%.1f "
                        + "upload=%.1f cleanup=%.1f] meshQueue=%d modelQueue=%d geometry=%d/%dMB",
                seconds, windowFrames, windowFrames / Math.max(seconds, 1.0e-6),
                GAP_THRESHOLD_NS / 1_000_000.0, windowGapCount, windowMaxGapNs / 1_000_000.0,
                VOXY_THRESHOLD_NS / 1_000_000.0, windowSlowFrameCount, windowMaxVoxyNs / 1_000_000.0,
                lastBreakdownDynamic / 1_000_000.0, lastBreakdownMain / 1_000_000.0,
                lastBreakdownPost / 1_000_000.0, lastBreakdownModel / 1_000_000.0,
                lastBreakdownTransfer / 1_000_000.0, lastBreakdownCleanup / 1_000_000.0,
                lastMeshQueue, lastModelQueue, lastGeometryUsed >> 20, lastGeometryCapacity >> 20));

        windowStart = now;
        windowFrames = 0;
        windowGapCount = 0;
        windowSlowFrameCount = 0;
        windowMaxGapNs = 0;
        windowMaxVoxyNs = 0;
    }
}
