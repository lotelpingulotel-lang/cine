package com.cinematiccamera.mixin;

import com.cinematiccamera.CinematicCamera;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.DeathScreen;
import net.minecraft.client.gui.screen.DisconnectedScreen;
import net.minecraft.client.gui.screen.DownloadingTerrainScreen;
import net.minecraft.client.gui.screen.ProgressScreen;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.TitleScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(MinecraftClient.class)
public abstract class MinecraftClientMixin {
    // Waehrend der Cinematic Camera keine GUIs (Inventar, Chat, ESC-Menue ...).
    // Ausnahmen: Todesbildschirm und Bildschirme beim Verlassen/Laden der Welt, damit man nie festhaengt.
    @Inject(method = "setScreen", at = @At("HEAD"), cancellable = true)
    private void ccam$blockScreens(Screen screen, CallbackInfo ci) {
        if (!CinematicCamera.active || screen == null) return;
        MinecraftClient mc = (MinecraftClient) (Object) this;
        if (mc.world == null || mc.player == null) return;
        if (screen instanceof DeathScreen
                || screen instanceof TitleScreen
                || screen instanceof DisconnectedScreen
                || screen instanceof ProgressScreen
                || screen instanceof DownloadingTerrainScreen) {
            return;
        }
        ci.cancel();
    }
}
