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
    public static final int SCENES = 4;
    public static final int MAX_SHOTS = 64;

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
    public static boolean autoZoom = true;
    /** 0 = aus, 1..9 = Effekt (Zahlentasten in der Kamerafahrt). */
    public static int effect = 0;
    public static final boolean[] enabled = new boolean[MAX_SHOTS];

    // Szenen: gespeicherte Kombinationen aus Fahrten, Wechselzeit, Zoom und Effekt
    public static final String[] sceneMask = new String[SCENES];
    public static final int[] sceneSecs = {10, 14, 7, 9};
    public static final boolean[] sceneRandom = {true, true, true, true};
    public static final boolean[] sceneZoom = {true, false, true, true};
    public static final int[] sceneEffect = new int[SCENES];

    static {
        Arrays.fill(enabled, true);
        sceneMask[0] = mask(range(0, 38));
        sceneMask[1] = mask(0, 1, 3, 4, 7, 13, 18, 20, 24, 25, 27, 28, 29, 35);                // Ruhig
        sceneMask[2] = mask(2, 5, 8, 9, 12, 14, 15, 16, 17, 19, 21, 23, 26, 32, 34, 36, 37);   // Action
        sceneMask[3] = mask(2, 8, 11, 14, 15, 18, 19, 30, 31, 33);                              // Zoom
    }

    private Settings() {}

    private static int[] range(int from, int to) {
        int[] r = new int[to - from];
        for (int i = 0; i < r.length; i++) r[i] = from + i;
        return r;
    }

    private static String mask(int... on) {
        char[] m = new char[MAX_SHOTS];
        Arrays.fill(m, '0');
        for (int i : on) m[i] = '1';
        return new String(m);
    }

    private static String currentMask() {
        char[] m = new char[MAX_SHOTS];
        for (int i = 0; i < MAX_SHOTS; i++) m[i] = enabled[i] ? '1' : '0';
        return new String(m);
    }

    public static int sceneCount(int scene) {
        int n = 0;
        String m = sceneMask[scene];
        for (int i = 0; i < CinematicCamera.SHOT_COUNT && i < m.length(); i++) if (m.charAt(i) == '1') n++;
        return n;
    }

    public static void loadScene(int scene) {
        String m = sceneMask[scene];
        for (int i = 0; i < MAX_SHOTS; i++) enabled[i] = i < m.length() && m.charAt(i) == '1';
        shotSeconds = sceneSecs[scene];
        randomOrder = sceneRandom[scene];
        autoZoom = sceneZoom[scene];
        effect = sceneEffect[scene];
        save();
    }

    public static void saveScene(int scene) {
        sceneMask[scene] = currentMask();
        sceneSecs[scene] = shotSeconds;
        sceneRandom[scene] = randomOrder;
        sceneZoom[scene] = autoZoom;
        sceneEffect[scene] = effect;
        save();
    }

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
            autoZoom = Boolean.parseBoolean(pr.getProperty("autoZoom", "true"));
            effect = Math.max(0, Math.min(9, Integer.parseInt(pr.getProperty("effect", "0"))));
            String shots = pr.getProperty("shots", "");
            for (int i = 0; i < shots.length() && i < MAX_SHOTS; i++) enabled[i] = shots.charAt(i) != '0';
            for (int s = 0; s < SCENES; s++) {
                sceneMask[s] = pr.getProperty("scene" + s + ".mask", sceneMask[s]);
                sceneSecs[s] = Integer.parseInt(pr.getProperty("scene" + s + ".secs", Integer.toString(sceneSecs[s])));
                sceneRandom[s] = Boolean.parseBoolean(pr.getProperty("scene" + s + ".random", Boolean.toString(sceneRandom[s])));
                sceneZoom[s] = Boolean.parseBoolean(pr.getProperty("scene" + s + ".zoom", Boolean.toString(sceneZoom[s])));
                sceneEffect[s] = Math.max(0, Math.min(9, Integer.parseInt(pr.getProperty("scene" + s + ".effect", "0"))));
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
            pr.setProperty("autoZoom", Boolean.toString(autoZoom));
            pr.setProperty("effect", Integer.toString(effect));
            pr.setProperty("shots", currentMask());
            for (int s = 0; s < SCENES; s++) {
                pr.setProperty("scene" + s + ".mask", sceneMask[s]);
                pr.setProperty("scene" + s + ".secs", Integer.toString(sceneSecs[s]));
                pr.setProperty("scene" + s + ".random", Boolean.toString(sceneRandom[s]));
                pr.setProperty("scene" + s + ".zoom", Boolean.toString(sceneZoom[s]));
                pr.setProperty("scene" + s + ".effect", Integer.toString(sceneEffect[s]));
            }
            try (OutputStream out = Files.newOutputStream(file())) {
                pr.store(out, "Cinematic Camera");
            }
        } catch (Exception ignored) {
        }
    }
}
