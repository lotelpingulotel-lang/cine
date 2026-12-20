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

    @Override
    public void onInitializeClient() {
        KeyBinding toggle = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                "key.cinematiccamera.toggle", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_F8,
                "key.categories.cinematiccamera"));
        KeyBinding auto = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                "key.cinematiccamera.auto", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_F6,
                "key.categories.cinematiccamera"));
        menuKey = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                "key.cinematiccamera.menu", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_F9,
                "key.categories.cinematiccamera"));

        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            while (toggle.wasPressed()) {
                CinematicCamera.toggle(client);
            }
            while (auto.wasPressed()) {
                if (CinematicCamera.active) CinematicCamera.toggleAuto(client);
            }
            while (menuKey.wasPressed()) {
                Recorder.State st = Recorder.state;
                if (st == Recorder.State.RECORDING || st == Recorder.State.COUNTDOWN) {
                    Recorder.stop(client);
                } else if (st == Recorder.State.IDLE && client.currentScreen == null && client.world != null) {
                    client.setScreen(new RecordingScreen());
                }
            }
            Recorder.tick(client);
            if (CinematicCamera.active && (client.world == null || client.player == null)) {
                CinematicCamera.setActive(false);
            }
        });

        ClientLifecycleEvents.CLIENT_STOPPING.register(client -> Recorder.stopBlocking());
    }
}
