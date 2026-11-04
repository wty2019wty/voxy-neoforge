package me.cortex.voxy.client.core.gl;

import me.cortex.voxy.client.core.util.PushPopDebug;
import me.cortex.voxy.common.Logger;
import org.lwjgl.opengl.GL;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL43;
import org.lwjgl.opengl.GLDebugMessageCallback;

/**
 * 同步 GL 调试回调：GL 错误发生时立刻打印调用栈。
 *
 * <p>Minecraft 自带的 {@code GlDebug} 是先把消息塞进队列、之后才统一打印，所以拿到的
 * 不是出错的那次 GL 调用。这里使用 {@code GL_DEBUG_OUTPUT_SYNCHRONOUS} 加自建回调，
 * 回调会在真正执行 GL 调用的线程上同步触发，因此 {@link Thread#getStackTrace()} 能直接
 * 看到是谁多调了一次 {@code glPopMatrix/glPopAttrib/glPopDebugGroup} 之类的函数。
 *
 * <p>通过 {@code -Dvoxy.glStackDebug=true} 开启；开启后会接管 Minecraft 的调试回调，
 * 非错误类型的消息会被忽略（避免刷屏）。
 */
public final class GlStackDebug {
    // 必须持有强引用，否则回调对象会被 GC 掉
    private static GLDebugMessageCallback callback;
    private static boolean installed;

    private GlStackDebug() {}

    public static void install() {
        if (!PushPopDebug.GL_ENABLED || installed) {
            return;
        }
        installed = true;

        var cap = GL.getCapabilities();
        if (cap.glDebugMessageCallback == 0) {
            Logger.warn("[GlStackDebug] KHR_debug is not available, cannot install the debug callback");
            return;
        }

        callback = GLDebugMessageCallback.create(GlStackDebug::onMessage);

        GL11.glEnable(GL43.GL_DEBUG_OUTPUT);
        GL11.glEnable(GL43.GL_DEBUG_OUTPUT_SYNCHRONOUS);
        // 打开全部消息，避免继承 Minecraft 已有的过滤规则
        GL43.glDebugMessageControl(GL43.GL_DONT_CARE, GL43.GL_DONT_CARE, GL43.GL_DONT_CARE, 0, true);
        GL43.glDebugMessageCallback(callback, 0L);

        Logger.info("[GlStackDebug] installed synchronous GL debug callback; GL errors will print caller stacks");
    }

    private static void onMessage(int source, int type, int id, int severity, int length, long message, long userParam) {
        // 只关心错误，通知类消息（例如缓冲重分配）直接忽略
        if (type != GL43.GL_DEBUG_TYPE_ERROR) {
            return;
        }

        String msg;
        try {
            msg = GLDebugMessageCallback.getMessage(length, message);
        } catch (Throwable t) {
            msg = "<failed to read GL debug message>";
        }

        PushPopDebug.dump("GL " + glErrorName(id) + " (" + id + "): " + msg, null);
    }

    private static String glErrorName(int id) {
        return switch (id) {
            case 0x0500 -> "GL_INVALID_ENUM";
            case 0x0501 -> "GL_INVALID_VALUE";
            case 0x0502 -> "GL_INVALID_OPERATION";
            case 0x0503 -> "GL_STACK_OVERFLOW";
            case 0x0504 -> "GL_STACK_UNDERFLOW";
            case 0x0505 -> "GL_OUT_OF_MEMORY";
            case 0x0506 -> "GL_INVALID_FRAMEBUFFER_OPERATION";
            default -> "GL_UNKNOWN_ERROR";
        };
    }
}
