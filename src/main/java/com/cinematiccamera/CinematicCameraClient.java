package com.cinematiccamera;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import org.lwjgl.glfw.GLFW;

public class CinematicCameraClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        KeyBinding toggle = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                "key.cinematiccamera.toggle", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_F8,
                "key.categories.cinematiccamera"));
        KeyBinding orbit = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                "key.cinematiccamera.orbit", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_F6,
                "key.categories.cinematiccamera"));
        KeyBinding follow = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                "key.cinematiccamera.follow", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_F7,
                "key.categories.cinematiccamera"));

        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            while (toggle.wasPressed()) {
                CinematicCamera.toggle(client);
            }
            while (orbit.wasPressed()) {
                if (CinematicCamera.active) CinematicCamera.toggleOrbit(client);
            }
            while (follow.wasPressed()) {
                if (CinematicCamera.active) CinematicCamera.toggleFollow(client);
            }
            if (CinematicCamera.active && (client.world == null || client.player == null)) {
                CinematicCamera.setActive(false);
            }
        });
    }
}
