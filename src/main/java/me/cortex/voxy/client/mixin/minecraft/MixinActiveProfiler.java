package me.cortex.voxy.client.mixin.minecraft;

import me.cortex.voxy.client.core.util.PushPopDebug;
import net.minecraft.util.profiling.ActiveProfiler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 定位“每帧多 pop 一次”的 profiler 侧元凶。
 *
 * <p>给 {@code ActiveProfiler} 的 push/pop 维护一份影子栈，记录每个段是由哪个方法压入的；
 * 如果某个 pop 弹出的段不是同一个方法压入的，就说明中间发生了不匹配的 pop，
 * 此时打印双方调用点和完整调用栈即可定位到具体 mod。
 *
 * <p>注意：{@code ActiveProfiler} 只在 F3 profiler 饼图打开时才会被使用，
 * 平时是 {@code InactiveProfiler}，所以复现时需要把饼图打开。
 *
 * <p>通过 {@code -Dvoxy.profilerDebug=true} 开启检测，
 * {@code -Dvoxy.profilerTrace=true} 额外输出前几个 tick 的完整操作轨迹。
 */
@Mixin(ActiveProfiler.class)
public abstract class MixinActiveProfiler {
    @Inject(method = "startTick", at = @At("HEAD"))
    private void voxy$tickStart(CallbackInfo ci) {
        if (!PushPopDebug.PROFILER_ENABLED) {
            return;
        }
        PushPopDebug.onTickStart(this);
    }

    @Inject(method = "endTick", at = @At("TAIL"))
    private void voxy$tickEnd(CallbackInfo ci) {
        if (!PushPopDebug.PROFILER_ENABLED) {
            return;
        }
        PushPopDebug.onTickEnd(this);
    }

    @Inject(method = "push(Ljava/lang/String;)V", at = @At("HEAD"))
    private void voxy$onPush(String name, CallbackInfo ci) {
        if (!PushPopDebug.PROFILER_ENABLED) {
            return;
        }
        PushPopDebug.onPush(this, name);
    }

    @Inject(method = "pop", at = @At("HEAD"))
    private void voxy$onPop(CallbackInfo ci) {
        if (!PushPopDebug.PROFILER_ENABLED) {
            return;
        }
        PushPopDebug.onPop(this);
    }
}
