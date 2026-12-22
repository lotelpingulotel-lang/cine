package com.cinematiccamera;

import com.cinematiccamera.mixin.GameRendererAccessor;
import net.minecraft.client.MinecraftClient;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;

/** Bildeffekte ueber die Post-Shader von Minecraft. Zahlentasten 1-9 in der Kamerafahrt, 0 = aus. */
public final class Effects {
    public static final String[] NAMES = {
        "Aus", "Schwarzweiß", "Weichzeichner", "Retro-TV", "Röhrenmonitor",
        "Pixel", "Bleistift", "Glitch", "Nachleuchten", "Invertiert"
    };
    private static final String[] IDS = {
        null, "desaturate", "blur", "ntsc", "scan_pincushion",
        "bits", "pencil", "deconverge", "phosphor", "invert"
    };
    private static boolean loaded = false;

    private Effects() {}

    /** Gleiche Taste nochmal = Effekt aus. */
    public static void press(MinecraftClient mc, int n) {
        set(mc, Settings.effect == n ? 0 : n);
    }

    public static void set(MinecraftClient mc, int n) {
        Settings.effect = Math.max(0, Math.min(NAMES.length - 1, n));
        apply(mc);
        if (mc.player != null && CinematicCamera.active) {
            mc.player.sendMessage(Text.literal("Effekt: " + NAMES[Settings.effect]), true);
        }
    }

    /** Der Effekt ist nur waehrend der Kamerafahrt aktiv. */
    public static void apply(MinecraftClient mc) {
        if (mc.gameRenderer == null) return;
        if (CinematicCamera.active && Settings.effect > 0) {
            ((GameRendererAccessor) mc.gameRenderer).ccam$loadPostProcessor(
                    new Identifier("minecraft", "shaders/post/" + IDS[Settings.effect] + ".json"));
            loaded = true;
        } else if (loaded) {
            mc.gameRenderer.disablePostProcessor();
            loaded = false;
        }
    }
}
