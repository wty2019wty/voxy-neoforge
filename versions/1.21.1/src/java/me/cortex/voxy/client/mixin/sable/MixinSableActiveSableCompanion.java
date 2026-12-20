package me.cortex.voxy.client.mixin.sable;

import dev.ryanhcode.sable.ActiveSableCompanion;
import dev.ryanhcode.sable.sublevel.SubLevel;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = ActiveSableCompanion.class, remap = false)
public abstract class MixinSableActiveSableCompanion {
    // Sable 2.0.6 的 GameRenderer 钩子会直接用 Minecraft.player 调用此方法，
    // 登录阶段玩家还没创建时 player 为 null，这里兜底避免空指针崩溃
    @Inject(method = "getTrackingSubLevel", at = @At("HEAD"), cancellable = true)
    private void voxy$guardNullEntity(Entity entity, CallbackInfoReturnable<SubLevel> cir) {
        if (entity == null) {
            cir.setReturnValue(null);
        }
    }
}
