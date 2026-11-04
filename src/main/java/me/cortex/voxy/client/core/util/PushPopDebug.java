package me.cortex.voxy.client.core.util;

import me.cortex.voxy.common.Logger;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * push/pop 失衡诊断工具。
 *
 * <p>用于定位“每帧多 pop 一次”的来源。思路是给 {@code ActiveProfiler} 维护一份影子栈：
 * 每次 push 记录“段名 + 调用点”，每次 pop 检查弹出的段是否由同一个方法压入。
 * 第一个对不上的 pop 就是元凶（或紧挨着元凶的受害者）。
 *
 * <p>默认关闭，只有加 JVM 参数后才生效：
 * <pre>
 *   -Dvoxy.profilerDebug=true   // 启用调用点配对检测
 *   -Dvoxy.profilerTrace=true   // 额外打印 profiler 首次启用后前 5 个 tick 的完整操作轨迹
 *   -Dvoxy.glStackDebug=true    // 安装同步 GL 调试回调，打印 GL 错误的真实调用栈
 * </pre>
 *
 * <p>注意：调用点检测只对 {@code ActiveProfiler} 生效，也就是只有按下 F3 打开
 * profiler 饼图时才会产生数据；平时游戏用的是 {@code InactiveProfiler}。
 *
 * <p>同一个 tag 每秒最多打印一次，避免把日志刷爆。
 */
public final class PushPopDebug {
    /** ActiveProfiler 诊断开关。 */
    public static final boolean PROFILER_ENABLED = Boolean.getBoolean("voxy.profilerDebug");
    /** 是否打印前几个 tick 的完整 profiler 操作轨迹。 */
    public static final boolean PROFILER_TRACE = Boolean.getBoolean("voxy.profilerTrace");
    /** GL 调试回调开关。 */
    public static final boolean GL_ENABLED = Boolean.getBoolean("voxy.glStackDebug");

    private static final long COOLDOWN_NS = 1_000_000_000L;
    private static final int MAX_FRAMES = 40;
    private static final int MAX_TRACE_LINES = 400;
    private static final int TRACE_TICK_COUNT = 5;
    private static final String TRACE_TAG = "profiler op trace";

    // 这些类属于“profiler 基础设施”，取调用点时要跳过
    private static final Set<String> SKIPPED_CLASSES = Set.of(
            "net.minecraft.util.profiling.ActiveProfiler",
            PushPopDebug.class.getName()
    );

    private static final StackWalker WALKER = StackWalker.getInstance();
    private static final ConcurrentMap<String, Long> LAST_DUMP = new ConcurrentHashMap<>();

    // 每个 profiler 实例一份影子栈（WeakHashMap 防止饼图反复开关时泄漏）
    private static final ThreadLocal<Map<Object, ArrayDeque<Frame>>> SHADOWS =
            ThreadLocal.withInitial(WeakHashMap::new);
    // 当前 tick 的操作轨迹
    private static final ThreadLocal<List<String>> TRACE = ThreadLocal.withInitial(ArrayList::new);
    private static final ThreadLocal<Boolean> TRACING = ThreadLocal.withInitial(() -> false);
    private static final AtomicInteger TRACE_TICKS_LEFT = new AtomicInteger(TRACE_TICK_COUNT);

    private PushPopDebug() {}

    private record Frame(String name, String callerMethod, String callerLocation) {}

    private record CallSite(String method, String location) {}

    /** profiler tick 开始：清空影子栈并决定是否记录轨迹。 */
    public static void onTickStart(Object profiler) {
        shadow(profiler).clear();
        if (PROFILER_TRACE && TRACE_TICKS_LEFT.get() > 0) {
            TRACING.set(true);
            List<String> trace = TRACE.get();
            trace.clear();
            trace.add("=== tick START inst=#" + id(profiler));
        } else {
            TRACING.set(false);
        }
    }

    /** profiler tick 结束：按需输出轨迹。 */
    public static void onTickEnd(Object profiler) {
        ArrayDeque<Frame> shadow = shadow(profiler);
        if (TRACING.get()) {
            TRACING.set(false);
            int left = TRACE_TICKS_LEFT.getAndDecrement();
            if (left > 0) {
                List<String> trace = TRACE.get();
                trace.add("=== tick END inst=#" + id(profiler) + " depth=" + shadow.size());
                StringBuilder sb = new StringBuilder(8192);
                sb.append(TRACE_TAG).append(" (tick ").append(TRACE_TICK_COUNT - left + 1).append(")\n");
                int from = Math.max(0, trace.size() - MAX_TRACE_LINES);
                for (int i = from; i < trace.size(); i++) {
                    sb.append(trace.get(i)).append('\n');
                }
                Logger.warn(sb.toString());
            }
        }
        if (shadow.isEmpty()) {
            SHADOWS.get().remove(profiler);
        }
    }

    /** profiler push。 */
    public static void onPush(Object profiler, String name) {
        ArrayDeque<Frame> shadow = shadow(profiler);
        CallSite caller = callSite();
        shadow.push(new Frame(name, caller.method(), caller.location()));
        if (TRACING.get()) {
            TRACE.get().add(indent(shadow.size()) + "push \"" + name + "\"  @" + caller.location());
        }
    }

    /** profiler pop。 */
    public static void onPop(Object profiler) {
        ArrayDeque<Frame> shadow = shadow(profiler);
        CallSite caller = callSite();
        if (shadow.isEmpty()) {
            report("pop on empty shadow stack", profiler, null, caller, 0);
            return;
        }
        Frame top = shadow.pop();
        if (TRACING.get()) {
            TRACE.get().add(indent(shadow.size()) + "pop  \"" + top.name + "\"  @" + caller.location());
        }
        if (!top.callerMethod.equals(caller.method)) {
            report("push/pop callsite mismatch", profiler, top, caller, shadow.size());
        }
    }

    private static void report(String tag, Object profiler, Frame popped, CallSite popCaller, int depthAfterPop) {
        long now = System.nanoTime();
        Long last = LAST_DUMP.get(tag);
        if (last != null && now - last < COOLDOWN_NS) {
            return;
        }
        LAST_DUMP.put(tag, now);

        StringBuilder sb = new StringBuilder(2048);
        sb.append("push/pop diag [").append(tag).append("] thread=").append(Thread.currentThread().getName())
                .append(" inst=#").append(id(profiler)).append('\n');
        sb.append("  depth after pop: ").append(depthAfterPop).append('\n');
        if (popped != null) {
            sb.append("  popped section: \"").append(popped.name).append("\"\n");
            sb.append("    pushed at: ").append(popped.callerLocation).append('\n');
        }
        sb.append("    popped at: ").append(popCaller.location).append('\n');

        List<String> trace = TRACE.get();
        if (!trace.isEmpty()) {
            sb.append("  recent ops (tail):\n");
            int from = Math.max(0, trace.size() - 60);
            for (int i = from; i < trace.size(); i++) {
                sb.append("    ").append(trace.get(i)).append('\n');
            }
        }
        appendStackTrace(sb, Thread.currentThread().getStackTrace());
        Logger.warn(sb.toString());
    }

    private static void appendStackTrace(StringBuilder sb, StackTraceElement[] frames) {
        sb.append("  --- stack ---\n");
        boolean started = false;
        int printed = 0;
        for (StackTraceElement frame : frames) {
            String cls = frame.getClassName();
            if (!started) {
                if (cls.equals(PushPopDebug.class.getName()) || cls.equals(Thread.class.getName())) {
                    continue;
                }
                started = true;
            }
            sb.append("    at ").append(frame).append('\n');
            if (++printed >= MAX_FRAMES) {
                sb.append("    ...(truncated)\n");
                break;
            }
        }
    }

    /**
     * 打印当前线程调用栈（带限流），供 GL 回调使用。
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
        sb.append("push/pop diag [").append(tag).append("] thread=").append(Thread.currentThread().getName()).append('\n');
        appendStackTrace(sb, frames);
        Logger.warn(sb.toString());
    }

    private static ArrayDeque<Frame> shadow(Object profiler) {
        return SHADOWS.get().computeIfAbsent(profiler, ignored -> new ArrayDeque<>());
    }

    private static CallSite callSite() {
        return WALKER.walk(frames -> frames
                .filter(frame -> !SKIPPED_CLASSES.contains(frame.getClassName()))
                .findFirst()
                .map(frame -> new CallSite(
                        frame.getClassName() + "#" + frame.getMethodName(),
                        frame.getClassName() + "#" + frame.getMethodName() + ":" + frame.getLineNumber()))
                .orElse(new CallSite("<unknown>", "<unknown>")));
    }

    private static String indent(int depth) {
        int n = Math.min(depth, 24);
        return "  ".repeat(n);
    }

    private static String id(Object profiler) {
        return Integer.toHexString(System.identityHashCode(profiler));
    }
}
