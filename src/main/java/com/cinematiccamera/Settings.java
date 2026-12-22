package com.cinematiccamera;

import net.fabricmc.loader.api.FabricLoader;

import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Properties;

/** Einstellungen, gespeichert in config/cinematiccamera.properties. */
public final class Settings {
    public static int fps = 30;
    public static float quality = 0.75f;
    /** 0 = Original, sonst maximale Bildhoehe (1080, 720, 480). */
    public static int outHeight = 0;
    public static boolean useMic = true;
    public static int micIndex = -1;
    public static volatile double gain = 1.0;
    public static volatile boolean muted = false;
    public static int shotSeconds = 10;
    public static boolean randomOrder = true;
    public static final boolean[] enabled = new boolean[32];

    static {
        Arrays.fill(enabled, true);
    }

    private Settings() {}

    private static Path file() {
        return FabricLoader.getInstance().getConfigDir().resolve("cinematiccamera.properties");
    }

    public static void load() {
        try {
            Path p = file();
            if (!Files.exists(p)) return;
            Properties pr = new Properties();
            try (InputStream in = Files.newInputStream(p)) {
                pr.load(in);
            }
            fps = Integer.parseInt(pr.getProperty("fps", "30"));
            quality = Float.parseFloat(pr.getProperty("quality", "0.75"));
            outHeight = Integer.parseInt(pr.getProperty("outHeight", "0"));
            useMic = Boolean.parseBoolean(pr.getProperty("useMic", "true"));
            micIndex = Integer.parseInt(pr.getProperty("micIndex", "-1"));
            gain = Math.max(0.0, Math.min(2.0, Double.parseDouble(pr.getProperty("gain", "1.0"))));
            shotSeconds = Math.max(3, Math.min(60, Integer.parseInt(pr.getProperty("shotSeconds", "10"))));
            randomOrder = Boolean.parseBoolean(pr.getProperty("randomOrder", "true"));
            String shots = pr.getProperty("shots", "");
            for (int i = 0; i < shots.length() && i < enabled.length; i++) {
                enabled[i] = shots.charAt(i) != '0';
            }
        } catch (Exception ignored) {
        }
    }

    public static void save() {
        try {
            Properties pr = new Properties();
            pr.setProperty("fps", Integer.toString(fps));
            pr.setProperty("quality", Float.toString(quality));
            pr.setProperty("outHeight", Integer.toString(outHeight));
            pr.setProperty("useMic", Boolean.toString(useMic));
            pr.setProperty("micIndex", Integer.toString(micIndex));
            pr.setProperty("gain", Double.toString(gain));
            pr.setProperty("shotSeconds", Integer.toString(shotSeconds));
            pr.setProperty("randomOrder", Boolean.toString(randomOrder));
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < CinematicCamera.SHOT_COUNT; i++) sb.append(enabled[i] ? '1' : '0');
            pr.setProperty("shots", sb.toString());
            try (OutputStream out = Files.newOutputStream(file())) {
                pr.store(out, "Cinematic Camera");
            }
        } catch (Exception ignored) {
        }
    }
}
