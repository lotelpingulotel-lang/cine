package com.cinematiccamera;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.util.InputUtil;
import net.minecraft.entity.Entity;
import net.minecraft.text.Text;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.RaycastContext;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Random;

/** Automatische Cinematic-Kamera. Winkel in Grad. */
public final class CinematicCamera {
    public static boolean active = false;
    /** Aktuelles Sichtfeld (inkl. Zoom-Stoessen), wird vom GameRendererMixin verwendet. */
    public static double fov = 70.0;

    /**
     * theta: Winkel um den Spieler (0 = hinter ihm, +90 = links, -90 = rechts, 180 = vor ihm),
     *        gemessen von der Blickrichtung des Spielers zu Beginn der Einstellung
     * phi: Hoehenwinkel (89 = direkt von oben), dist: Abstand in Bloecken, fov: Sichtfeld,
     * orbit: Kreisen in Grad/s, dolly: Abstandsaenderung in Bloecken/s (ueber 10 s), shake: leichtes Wackeln,
     * phiRate: Hoehenwinkel-Aenderung in Grad/s, fovRate: Sichtfeld-Aenderung pro Sekunde,
     * cut: true = harter Schnitt in die Einstellung, false = weicher Kameraflug
     */
    private record Shot(double theta, double phi, double dist, double fov,
                        double orbit, double dolly, double shake,
                        double phiRate, double fovRate, boolean cut) {}

    private static final Shot[] SHOTS = {
        new Shot( 35, 40, 24, 60,  5,    0.6,  0.05, -1.5,  0.0, false), //  0 Drohne
        new Shot(-90,  9, 13, 62, -2.5, -0.25, 0.08,  0.0,  0.0, false), //  1 Seite rechts
        new Shot( 22,  7, 4.2, 84, -2,  -0.18, 0.25,  0.0, -1.0, false), //  2 Nah
        new Shot(  0, 84, 22, 68,  7,    0.5,  0.03,  0.0,  0.0, false), //  3 Von oben
        new Shot( 90,  9, 13, 62,  2.5, -0.25, 0.08,  0.0,  0.0, false), //  4 Seite links
        new Shot(165, -3,  6, 88, -4,    0.3,  0.15,  1.0, -1.5, true ), //  5 Held
        new Shot( 60,  5, 12, 66,  4,    0.2,  0.05,  5.0,  0.0, false), //  6 Kran
        new Shot(180, 14, 16, 58,  0,   -0.6,  0.10,  0.0,  0.0, false), //  7 Front
        new Shot(150,  8,  6, 90,  1.5,  0.8,  0.06,  0.0, -4.4, true ), //  8 Vertigo
        new Shot(  0, 12,  8, 68, 14,    0.8,  0.04,  4.5,  0.0, false), //  9 Spirale
        new Shot(-85,  2,  7, 76,  0,   -0.1,  0.12,  0.0,  0.0, false), // 10 Tiefe Fahrt
        new Shot( 25, 14, 3.2, 72, 0.6,  0.05, 0.18,  0.0,  0.0, true ), // 11 Schulter
        new Shot(  0,  8, 5.5, 78, 22,   0.0,  0.08,  0.0,  0.0, false), // 12 Wirbel
        new Shot(  0, 88, 45, 45,  3,    0.3,  0.02,  0.0,  0.0, false), // 13 Satellit
        new Shot(200, 70, 22, 60,  0,   -1.2,  0.10, -6.0,  1.5, true ), // 14 Sturzflug
        new Shot(180, 10,  3, 82,  0,    1.7,  0.06,  0.0, -2.7, true ), // 15 Rueckzug
        new Shot(120,-12,  5, 92, -3,    0.1,  0.10,  0.0,  0.0, false), // 16 Frosch
        new Shot(-60, 15, 12, 60, 35,    0.0,  0.05,  0.0,  0.0, false), // 17 Vorbeiflug
        new Shot( 70, 12, 32, 32,  2.5, -0.3,  0.02,  0.0, -0.3, false), // 18 Tele
        new Shot(-30,  5, 2.4, 105, 0,   0.0,  0.10,  0.0,  0.0, true ), // 19 Fischauge
        new Shot(  0, 40, 10, 70,  2,    1.8,  0.03,  5.0, -1.5, false), // 20 Aufstieg
        new Shot( 20, 89, 25, 55,  0,   -1.7,  0.05, -7.0,  2.3, true ), // 21 Landung
        new Shot(-120,10, 10, 64,  9,    0.0,  0.05,  0.0,  0.0, false), // 22 Schwenk
        new Shot(  0, 10, 3.5, 78, 0,    0.1,  0.14,  0.0,  0.0, true ), // 23 Von hinten nah
        new Shot(  0, 18, 14, 62,  0,   -0.4,  0.06,  0.0,  0.0, false), // 24 Von hinten weit
        new Shot(120, 50, 16, 64, -6,    0.0,  0.04,  0.0,  0.0, false), // 25 Diagonale
        new Shot( 90, -8, 3.5, 96, 4,    0.0,  0.10,  0.0,  0.0, true ), // 26 Bodenkamera
        new Shot( 45, 25, 60, 40,  1.5,  0.0,  0.01,  0.0,  0.0, false), // 27 Panorama
        new Shot(  0, 14,  9, 66,  8,    0.0,  0.05,  0.0,  0.0, false), // 28 Rundfahrt
        new Shot(180, 14,  9, 66, -8,    0.0,  0.05,  0.0,  0.0, false), // 29 Gegenrunde
        new Shot(160, 10, 20, 90,  0,    0.0,  0.04,  0.0, -5.5, true ), // 30 Heranzoomen
        new Shot( 20,  8, 20, 35,  0,    0.0,  0.04,  0.0,  5.5, true ), // 31 Wegzoomen
        new Shot(180, -5,  5, 85,  0,    0.3,  0.12,  4.0, -1.5, true ), // 32 Heldenaufstieg
        new Shot(-25, 16,  6, 68,  0,   -0.1,  0.12,  0.0,  0.0, true ), // 33 Schulter rechts
        new Shot(  0, 60, 20, 62, -12,  -1.0,  0.04, -4.5,  0.0, false), // 34 Spirale ab
        new Shot(100,  6, 15, 58, -4.5,  0.0,  0.02,  0.0,  0.0, false), // 35 Slider
        new Shot(135, 20,  8, 80,  3,    0.0,  0.12,  0.0,  0.0, false), // 36 Eckblick
        new Shot( 15,  4, 2.0, 70, -1,   0.0,  0.30,  0.0,  0.0, true ), // 37 Gesicht
    };
    public static final String[] SHOT_NAMES = {
        "Drohne", "Seite rechts", "Nah", "Von oben", "Seite links", "Held",
        "Kran", "Front", "Vertigo", "Spirale", "Tiefe Fahrt", "Schulter",
        "Wirbel", "Satellit", "Sturzflug", "Rückzug", "Frosch", "Vorbeiflug",
        "Tele", "Fischauge", "Aufstieg", "Landung", "Schwenk", "Von hinten nah",
        "Von hinten weit", "Diagonale", "Bodenkamera", "Panorama", "Rundfahrt", "Gegenrunde",
        "Heranzoomen", "Wegzoomen", "Heldenaufstieg", "Schulter rechts", "Spirale ab", "Slider",
        "Eckblick", "Gesicht"
    };
    public static final int SHOT_COUNT = SHOTS.length;

    private static final int SHOT_RIGHT = 1, SHOT_NEAR = 2, SHOT_TOP = 3, SHOT_LEFT = 4;
    private static final double TRANSITION = 1.1; // Sekunden fuer weiche Kamerafluege

    private static boolean init = false;
    private static boolean auto = true;
    private static boolean needRef = false;
    private static boolean snap = false;
    private static boolean intro = false;
    private static boolean prevHudHidden = false;
    private static int shot = 0;
    private static double shotTime = 0;
    private static double clock = 0;

    // Zoom-Stoesse (zufaellig oder per Taste Z)
    private static boolean zooming = false;
    private static double nextZoomAt = 3, zoomStartT, zoomDur, zoomDepth;

    private static double curTheta, curPhi, curDist, curShake, baseFov, refHeading, clip, lastYaw;
    private static double fx, fy, fz; // weich nachgefuehrter Blickpunkt
    private static double zoom = 1.0;
    private static long lastNanos = 0;
    private static final double[] vel = new double[5];  // Geschwindigkeiten der Federn
    private static final double[] fvel = new double[3];
    private static final boolean[] keyDown = new boolean[6];
    private static final ArrayList<Integer> bag = new ArrayList<>();
    private static final Random rng = new Random();

    private CinematicCamera() {}

    public static void toggle(MinecraftClient mc) {
        if (mc.player == null || mc.world == null) return;
        setActive(!active);
        mc.player.sendMessage(Text.literal(active ? "Cinematic Camera: AN" : "Cinematic Camera: AUS"), true);
    }

    public static void setActive(boolean value) {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (value && !active) {
            prevHudHidden = mc.options.hudHidden;
            mc.options.hudHidden = true;       // HUD aus fuer saubere Aufnahmen (F1 blendet es ein)
        } else if (!value && active) {
            mc.options.hudHidden = prevHudHidden;
        }
        active = value;
        init = false;
        Effects.apply(mc);                     // Effekt nur waehrend der Fahrt
    }

    public static void toggleAuto(MinecraftClient mc) {
        auto = !auto;
        shotTime = 0;
        if (mc.player != null) {
            mc.player.sendMessage(Text.literal(auto ? "Automatischer Wechsel: AN" : "Automatischer Wechsel: AUS"), true);
        }
    }

    public static void scroll(double amount) {
        zoom = MathHelper.clamp(zoom * Math.pow(0.9, amount), 0.4, 2.5);
    }

    /** Taste Z: sofort ein Zoom-Stoss. */
    public static void zoomNow() {
        if (active && init && !zooming) startZoom();
    }

    private static void startZoom() {
        boolean punch = rng.nextDouble() < 0.3;
        zoomDur = punch ? 0.7 + rng.nextDouble() * 0.5 : 1.8 + rng.nextDouble() * 2.4;
        zoomDepth = punch ? 0.62 : 0.45 + rng.nextDouble() * 0.25;
        zoomStartT = shotTime;
        zooming = true;
    }

    private static boolean down(long w, int key) {
        return InputUtil.isKeyPressed(w, key);
    }

    /** Kritisch gedaempfte Feder (wie SmoothDamp): sanftes Anfahren und Abbremsen. */
    private static double sd(double cur, double target, double[] v, int i, double smoothTime, double dt) {
        if (dt <= 0) return cur;
        double omega = 2.0 / smoothTime;
        double x = omega * dt;
        double ex = 1.0 / (1.0 + x + 0.48 * x * x + 0.235 * x * x * x);
        double change = cur - target;
        double temp = (v[i] + omega * change) * dt;
        v[i] = (v[i] - omega * temp) * ex;
        return target + (change + temp) * ex;
    }

    private static void select(int index) {
        shot = index;
        shotTime = 0;
        needRef = true;
        snap = SHOTS[index].cut();
        intro = false;
        zooming = false;
        nextZoomAt = 2.5 + rng.nextDouble() * 4.0;
    }

    private static int firstEnabled() {
        for (int i = 0; i < SHOTS.length; i++) if (Settings.enabled[i]) return i;
        return 0;
    }

    /** Naechste Einstellung aus den im Menue gewaehlten Fahrten (zufaellig oder der Reihe nach). */
    private static int nextShot() {
        ArrayList<Integer> pool = new ArrayList<>();
        for (int i = 0; i < SHOTS.length; i++) if (Settings.enabled[i]) pool.add(i);
        if (pool.isEmpty()) for (int i = 0; i < SHOTS.length; i++) pool.add(i);
        if (pool.size() == 1) return pool.get(0);
        if (!Settings.randomOrder) {
            for (int k = 1; k <= SHOTS.length; k++) {
                int c = (shot + k) % SHOTS.length;
                if (pool.contains(c)) return c;
            }
            return pool.get(0);
        }
        while (true) {
            if (bag.isEmpty()) {
                bag.addAll(pool);
                Collections.shuffle(bag, rng);
            }
            int next = bag.remove(bag.size() - 1);
            if (next != shot && pool.contains(next)) return next;
        }
    }

    /** Liefert {x, y, z, yaw, pitch} der Renderkamera. */
    public static double[] compute(Entity e, float tickDelta) {
        MinecraftClient mc = MinecraftClient.getInstance();
        long now = System.nanoTime();
        double dt = init ? Math.min(0.1, (now - lastNanos) / 1.0e9) : 0.0;
        lastNanos = now;

        Vec3d p = e.getLerpedPos(tickDelta);
        double px = p.x, py = p.y + e.getHeight() * 0.6, pz = p.z;

        if (!init) {
            init = true;
            shot = firstEnabled();
            shotTime = 0;
            needRef = false;
            snap = false;
            zooming = false;
            nextZoomAt = 3.0 + rng.nextDouble() * 3.0;
            refHeading = e.getYaw();
            intro = true;               // Intro: Kamera faehrt aus der Naehe des Spielers heraus
            curTheta = refHeading;
            curPhi = 5;
            curDist = 1.2;
            curShake = 0;
            baseFov = 70;
            fov = 70;
            clip = 1.0;
            fx = px; fy = py; fz = pz;
            Arrays.fill(vel, 0);
            Arrays.fill(fvel, 0);
            bag.clear();
        }
        clock += dt;
        shotTime += dt;

        // Tasten waehlen eine feste Ansicht (einmal druecken, nicht halten)
        long w = mc.getWindow().getHandle();
        if (mc.currentScreen == null && mc.isWindowFocused()) {
            int[] keys = {GLFW.GLFW_KEY_UP, GLFW.GLFW_KEY_LEFT, GLFW.GLFW_KEY_RIGHT, GLFW.GLFW_KEY_DOWN,
                          GLFW.GLFW_KEY_PAGE_UP, GLFW.GLFW_KEY_PAGE_DOWN};
            int[] targets = {SHOT_TOP, SHOT_LEFT, SHOT_RIGHT, SHOT_NEAR};
            for (int i = 0; i < keys.length; i++) {
                boolean d = down(w, keys[i]);
                if (d && !keyDown[i]) {
                    if (i < 4) select(targets[i]);
                    else if (i == 4) select((shot + SHOTS.length - 1) % SHOTS.length);
                    else select((shot + 1) % SHOTS.length);
                }
                keyDown[i] = d;
            }
        }

        // Automatischer Wechsel nach der eingestellten Zeit
        double dur = Math.max(3, Settings.shotSeconds);
        if (auto && shotTime >= dur) {
            select(nextShot());
        }

        // Bezugsrichtung wird nur einmal zu Beginn jeder Einstellung festgelegt.
        // Danach laeuft die Kamera unabhaengig davon weiter, ob und wohin sich der Spieler bewegt.
        if (needRef) {
            needRef = false;
            Vec3d v = e.getVelocity();
            refHeading = (v.x * v.x + v.z * v.z > 0.0009)
                    ? Math.toDegrees(Math.atan2(-v.x, v.z))
                    : e.getYaw();
        }

        Shot s = SHOTS[shot];
        double pr = Math.min(shotTime, dur) / dur;
        double t = 10.0 * pr * pr * (3 - 2 * pr); // weiches Anfahren und Abbremsen, Bewegung ueber die ganze Einstellung
        double tgtTheta = refHeading + s.theta() + s.orbit() * shotTime;
        double tgtPhi = MathHelper.clamp(s.phi() + s.phiRate() * t, -15, 89);
        double tgtDist = Math.max(1.5, (s.dist() + s.dolly() * t) * zoom);
        double tgtFov = MathHelper.clamp(s.fov() + s.fovRate() * t, 30, 110);

        // Zoom-Stoesse: ab und zu schnell oder langsam hineinzoomen und wieder zurueck
        double zf = 1.0;
        if (zooming) {
            double u = (shotTime - zoomStartT) / zoomDur;
            if (u >= 1.0) {
                zooming = false;
                nextZoomAt = shotTime + 3.0 + rng.nextDouble() * 5.0;
            } else {
                double b = Math.sin(Math.PI * u);
                b = b * b * (3 - 2 * b);
                zf = 1.0 - (1.0 - zoomDepth) * b;
            }
        } else if (Settings.autoZoom && shotTime >= nextZoomAt && shotTime > 1.8
                && shotTime < dur - 1.0 && Math.abs(s.fovRate()) < 0.5) {
            startZoom();
        }

        if (intro && shotTime > 4.0) intro = false;
        double tt = intro ? 2.4 : TRANSITION;
        if (snap) {
            // Harter Schnitt: sofort in die neue Einstellung
            snap = false;
            curTheta = tgtTheta; curPhi = tgtPhi; curDist = tgtDist;
            baseFov = tgtFov; curShake = s.shake();
            Arrays.fill(vel, 0);
        } else {
            // Sanfter Kameraflug mit Ease-In/Ease-Out
            double tgtThetaNear = curTheta - MathHelper.wrapDegrees(curTheta - tgtTheta);
            curTheta = sd(curTheta, tgtThetaNear, vel, 0, tt, dt);
            curPhi = sd(curPhi, tgtPhi, vel, 1, tt, dt);
            curDist = sd(curDist, tgtDist, vel, 2, tt, dt);
            baseFov = sd(baseFov, tgtFov, vel, 3, tt, dt);
            curShake = sd(curShake, s.shake(), vel, 4, tt, dt);
        }
        fov = MathHelper.clamp(baseFov * zf, 15, 110);

        // Der Blick zielt etwas in Laufrichtung (Platz vor dem Spieler wie bei echten Kamerafahrten)
        Vec3d ev = e.getVelocity();
        double gx = px + MathHelper.clamp(ev.x * 6.0, -1.5, 1.5);
        double gz = pz + MathHelper.clamp(ev.z * 6.0, -1.5, 1.5);
        double ddx = gx - fx, ddy = py - fy, ddz = gz - fz;
        if (ddx * ddx + ddy * ddy + ddz * ddz > 100.0) {
            fx = gx; fy = py; fz = gz;
            Arrays.fill(fvel, 0);
        } else {
            fx = sd(fx, gx, fvel, 0, 0.25, dt);
            fy = sd(fy, py, fvel, 1, 0.25, dt);
            fz = sd(fz, gz, fvel, 2, 0.25, dt);
        }

        double tx = fx, ty = fy, tz = fz;
        double th = Math.toRadians(curTheta), ph = Math.toRadians(curPhi);
        double cx = tx + curDist * Math.sin(th) * Math.cos(ph);
        double cy = ty + curDist * Math.sin(ph);
        double cz = tz - curDist * Math.cos(th) * Math.cos(ph);

        // Nicht durch Bloecke filmen: Kamera heranziehen, wenn etwas im Weg ist
        Vec3d from = new Vec3d(tx, ty, tz);
        Vec3d to = new Vec3d(cx, cy, cz);
        double total = from.distanceTo(to);
        double f = 1.0;
        if (mc.world != null && total > 0.01) {
            BlockHitResult hit = mc.world.raycast(new RaycastContext(from, to,
                    RaycastContext.ShapeType.COLLIDER, RaycastContext.FluidHandling.NONE, e));
            if (hit.getType() != HitResult.Type.MISS) {
                double hd = from.distanceTo(hit.getPos());
                f = MathHelper.clamp((hd - 0.5) / total, 0.08, 1.0);
            }
        }
        if (f < clip) {
            clip = f;
        } else {
            clip += (f - clip) * (1 - Math.exp(-dt * 2.5));
        }
        cx = tx + (cx - tx) * clip;
        cy = ty + (cy - ty) * clip;
        cz = tz + (cz - tz) * clip;

        double dx = tx - cx, dy = ty - cy, dz = tz - cz;
        double hor = Math.sqrt(dx * dx + dz * dz);
        double yaw = hor < 1.0e-3 ? lastYaw : Math.toDegrees(Math.atan2(-dx, dz));
        double pitch = -Math.toDegrees(Math.atan2(dy, hor));
        lastYaw = yaw;

        // Leichtes Handkamera-Wackeln
        yaw += curShake * (Math.sin(clock * 1.3) + 0.6 * Math.sin(clock * 2.9));
        pitch += curShake * (Math.sin(clock * 1.7 + 1.0) + 0.6 * Math.sin(clock * 3.3));

        return new double[] {cx, cy, cz, yaw, pitch};
    }
}
