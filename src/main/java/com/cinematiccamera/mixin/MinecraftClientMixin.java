package com.cinematiccamera.mixin;

import com.cinematiccamera.CinematicCamera;
import com.cinematiccamera.RecordingScreen;
import com.cinematiccamera.recording.Recorder;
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
    // Ausnahmen: Aufnahme-Menue (F9), Todesbildschirm und Bildschirme beim Verlassen/Laden der Welt.
    @Inject(method = "setScreen", at = @At("HEAD"), cancellable = true)
    private void ccam$blockScreens(Screen screen, CallbackInfo ci) {
        if (!CinematicCamera.active || screen == null) return;
        MinecraftClient mc = (MinecraftClient) (Object) this;
        if (mc.world == null || mc.player == null) return;
        if (screen instanceof RecordingScreen
                || screen instanceof DeathScreen
                || screen instanceof TitleScreen
                || screen instanceof DisconnectedScreen
                || screen instanceof ProgressScreen
                || screen instanceof DownloadingTerrainScreen) {
            return;
        }
        ci.cancel();
    }

    // Nach jedem fertig gerenderten Bild: Aufnahme-Frame abgreifen.
    @Inject(method = "render", at = @At("TAIL"))
    private void ccam$frame(boolean tick, CallbackInfo ci) {
        Recorder.onFrame((MinecraftClient) (Object) this);
    }
}
