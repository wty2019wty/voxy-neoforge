package me.cortex.voxy.client.mixin.minecraft;

import it.unimi.dsi.fastutil.longs.LongList;
import me.cortex.voxy.client.core.util.PushPopDebug;
import net.minecraft.util.profiling.ActiveProfiler;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 定位“每帧多 pop 一次”的 profiler 侧元凶。
 *
 * <p>正常情况下，一个 profiler tick 内只有 {@code endTick()} 会把栈弹到只剩 root 之后再弹掉
 * root。如果其它代码在 tick 还没结束时就把 root 弹掉，说明它多 pop 了一次；此时打印调用栈
 * 即可定位到具体是哪个 mod/哪段渲染代码。
 *
 * <p>通过 {@code -Dvoxy.profilerDebug=true} 开启。
 */
@Mixin(ActiveProfiler.class)
public abstract class MixinActiveProfiler {
    @Shadow @Final private LongList startTimes;

    @Inject(method = "pop", at = @At("HEAD"))
    private void voxy$detectPrematureRootPop(CallbackInfo ci) {
        if (!PushPopDebug.PROFILER_ENABLED) {
            return;
        }
        // 只检查“即将弹掉 root”的那一次 pop
        if (this.startTimes.size() != 1) {
            return;
        }

        var trace = Thread.currentThread().getStackTrace();
        for (StackTraceElement frame : trace) {
            if ("net.minecraft.util.profiling.ActiveProfiler".equals(frame.getClassName())
                    && "endTick".equals(frame.getMethodName())) {
                return;// 正常的 tick 结束
            }
        }

        PushPopDebug.dump("ActiveProfiler 在 tick 结束前把 root 弹掉了（多 pop 一次）", trace);
    }
}
