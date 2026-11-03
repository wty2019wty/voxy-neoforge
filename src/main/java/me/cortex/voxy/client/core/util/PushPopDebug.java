package me.cortex.voxy.client.core.util;

import me.cortex.voxy.common.Logger;

import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

/**
 * push/pop 失衡诊断工具。
 *
 * <p>用于定位“每帧多 pop 一次”的来源：GL 栈下溢（{@code GL_STACK_UNDERFLOW}）和
 * {@code ActiveProfiler} 的 pop 越界，通常来自同一段渲染代码。
 *
 * <p>默认关闭，只有加 JVM 参数后才生效：
 * <pre>
 *   -Dvoxy.profilerDebug=true   // 监听 ActiveProfiler 在 tick 结束前把 root 弹掉
 *   -Dvoxy.glStackDebug=true    // 安装同步 GL 调试回调，打印 GL 错误的真实调用栈
 * </pre>
 *
 * <p>同一个 tag 每秒最多打印一次，避免把日志刷爆。
 */
public final class PushPopDebug {
    /** ActiveProfiler 诊断开关。 */
    public static final boolean PROFILER_ENABLED = Boolean.getBoolean("voxy.profilerDebug");
    /** GL 调试回调开关。 */
    public static final boolean GL_ENABLED = Boolean.getBoolean("voxy.glStackDebug");

    private static final long COOLDOWN_NS = 1_000_000_000L;
    private static final int MAX_FRAMES = 40;
    private static final ConcurrentMap<String, Long> LAST_DUMP = new ConcurrentHashMap<>();

    private PushPopDebug() {}

    /**
     * 打印当前线程调用栈（带限流）。
     *
     * @param tag   事件标签，同时作为限流键
     * @param trace 预先捕获的调用栈；为 {@code null} 时现场捕获
     */
    public static void dump(String tag, StackTraceElement[] trace) {
        long now = System.nanoTime();
        Long last = LAST_DUMP.get(tag);
        if (last != null && now - last < COOLDOWN_NS) {
            return;
        }
        LAST_DUMP.put(tag, now);

        StackTraceElement[] frames = trace == null ? Thread.currentThread().getStackTrace() : trace;
        StringBuilder sb = new StringBuilder(1024);
        sb.append("push/pop 诊断 [").append(tag).append("] 线程=").append(Thread.currentThread().getName()).append('\n');

        boolean started = false;
        int printed = 0;
        for (StackTraceElement frame : frames) {
            String cls = frame.getClassName();
            if (!started) {
                // 跳过工具自身/Thread.getStackTrace 的帧，从第一个业务帧开始打印
                if (cls.equals(PushPopDebug.class.getName()) || cls.equals(Thread.class.getName())) {
                    continue;
                }
                started = true;
            }
            sb.append("    at ").append(frame).append('\n');
            if (++printed >= MAX_FRAMES) {
                sb.append("    ...(已截断)\n");
                break;
            }
        }
        Logger.warn(sb.toString());
    }
}
