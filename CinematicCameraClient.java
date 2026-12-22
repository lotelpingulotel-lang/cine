package com.cinematiccamera;

import com.cinematiccamera.recording.Recorder;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import org.lwjgl.glfw.GLFW;

public class CinematicCameraClient implements ClientModInitializer {
    public static KeyBinding menuKey;
    private static boolean zeroDown = false;

    @Override
    public void onInitializeClient() {
        Settings.load();

        KeyBinding toggle = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                "key.cinematiccamera.toggle", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_F8,
                "key.categories.cinematiccamera"));
        KeyBinding auto = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                "key.cinematiccamera.auto", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_F6,
                "key.categories.cinematiccamera"));
        menuKey = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                "key.cinematiccamera.menu", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_F9,
                "key.categories.cinematiccamera"));
        KeyBinding pauseKey = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                "key.cinematiccamera.pause", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_F10,
                "key.categories.cinematiccamera"));
        KeyBinding zoomKey = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                "key.cinematiccamera.zoom", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_Z,
                "key.categories.cinematiccamera"));

        // Vor der normalen Tastenverarbeitung: Zahlentasten gehoeren in der Kamerafahrt den Effekten
        // (sie wechseln dann nicht den Hotbar-Platz).
        ClientTickEvents.START_CLIENT_TICK.register(client -> {
            if (client.options == null) return;
            if (CinematicCamera.active && client.currentScreen == null) {
                for (int i = 0; i < client.options.hotbarKeys.length; i++) {
                    while (client.options.hotbarKeys[i].wasPressed()) {
                        Effects.press(client, i + 1);
                    }
                }
                boolean zero = InputUtil.isKeyPressed(client.getWindow().getHandle(), GLFW.GLFW_KEY_0);
                if (zero && !zeroDown) Effects.set(client, 0);
                zeroDown = zero;
            } else {
                zeroDown = false;
            }
        });

        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            while (toggle.wasPressed()) {
                CinematicCamera.toggle(client);
            }
            while (auto.wasPressed()) {
                if (CinematicCamera.active) CinematicCamera.toggleAuto(client);
            }
            while (zoomKey.wasPressed()) {
                if (CinematicCamera.active) CinematicCamera.zoomNow();
            }
            while (menuKey.wasPressed()) {
                Recorder.State st = Recorder.state;
                if (CinematicCamera.active) {
                    // In der Kamerafahrt oeffnet sich kein Menue: F9 startet/stoppt die Aufnahme direkt.
                    if (st == Recorder.State.IDLE) {
                        Recorder.start(client);
                    } else if (st == Recorder.State.RECORDING || st == Recorder.State.COUNTDOWN) {
                        Recorder.stop(client);
                    }
                } else if (client.currentScreen == null && client.world != null
                        && st != Recorder.State.FINISHING) {
                    client.setScreen(new RecordingScreen());
                }
            }
            while (pauseKey.wasPressed()) {
                Recorder.togglePause(client);
            }
            Recorder.tick(client);
            if (CinematicCamera.active && (client.world == null || client.player == null)) {
                CinematicCamera.setActive(false);
            }
        });

        ClientLifecycleEvents.CLIENT_STOPPING.register(client -> {
            Recorder.stopBlocking();
            Settings.save();
        });
    }
}
