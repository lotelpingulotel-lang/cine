package com.cinematiccamera.mixin;

import com.cinematiccamera.CinematicCamera;
import net.minecraft.client.render.Camera;
import net.minecraft.client.render.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(GameRenderer.class)
public abstract class GameRendererMixin {
    // Sichtfeld pro Kameraeinstellung (Weitwinkel nah, Tele weit weg).
    @Inject(method = "getFov", at = @At("RETURN"), cancellable = true)
    private void ccam$fov(Camera camera, float tickDelta, boolean changingFov,
                          CallbackInfoReturnable<Double> cir) {
        if (CinematicCamera.active) {
            cir.setReturnValue(CinematicCamera.fov);
        }
    }
}
