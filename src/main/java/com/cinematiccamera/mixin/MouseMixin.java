package com.cinematiccamera.mixin;

import com.cinematiccamera.CinematicCamera;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.Mouse;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Mouse.class)
public abstract class MouseMixin {
    // Mausrad = Zoom/Abstand statt Hotbar-Wechsel.
    @Inject(method = "onMouseScroll", at = @At("HEAD"), cancellable = true)
    private void ccam$scroll(long window, double horizontal, double vertical, CallbackInfo ci) {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (CinematicCamera.active && mc.currentScreen == null && window == mc.getWindow().getHandle()) {
            CinematicCamera.scroll(vertical);
            ci.cancel();
        }
    }
}
