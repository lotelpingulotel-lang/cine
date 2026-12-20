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

/** Automatische Cinematic-Kamera. Winkel in Grad. */
public final class CinematicCamera {
    public static boolean active = false;
    /** Aktuelles Sichtfeld, wird vom GameRendererMixin verwendet. */
    public static double fov = 70.0;

    /**
     * theta: Winkel um den Spieler (0 = hinter ihm, +90 = links, -90 = rechts, 180 = vor ihm),
     *        gemessen von der Blickrichtung des Spielers zu Beginn der Einstellung
     * phi: Hoehenwinkel (89 = direkt von oben), dist: Abstand in Bloecken, fov: Sichtfeld,
     * orbit: Kreisen in Grad/s, dolly: Abstandsaenderung in Bloecken/s, shake: leichtes Wackeln,
     * phiRate: Hoehenwinkel-Aenderung in Grad/s (Kamerakran), fovRate: Sichtfeld-Aenderung pro Sekunde
     */
    private record Shot(double theta, double phi, double dist, double fov,
                        double orbit, double dolly, double shake,
                        double phiRate, double fovRate) {}

    private static final Shot[] SHOTS = {
        new Shot( 35, 40, 24, 60,  5,    0.6,  0.05, -1.5,  0.0), // 0 Drohne, hoch und weit, sinkt langsam
        new Shot(-90,  9, 13, 62, -2.5, -0.25, 0.08,  0.0,  0.0), // 1 Seite rechts
        new Shot( 22,  7, 4.2, 84, -2,  -0.18, 0.25,  0.0, -1.0), // 2 Nah am Spieler, Weitwinkel
        new Shot(  0, 84, 22, 68,  7,    0.5,  0.03,  0.0,  0.0), // 3 Von oben
        new Shot( 90,  9, 13, 62,  2.5, -0.25, 0.08,  0.0,  0.0), // 4 Seite links
        new Shot(165, -3,  6, 88, -4,    0.3,  0.15,  1.0, -1.5), // 5 Heldenperspektive, tief von vorne
        new Shot( 60,  5, 12, 66,  4,    0.2,  0.05,  5.0,  0.0), // 6 Kamerakran, steigt auf
        new Shot(180, 14, 16, 58,  0,   -0.6,  0.10,  0.0,  0.0), // 7 Von vorne, faehrt heran
    };
    private static final int SHOT_RIGHT = 1, SHOT_NEAR = 2, SHOT_TOP = 3, SHOT_LEFT = 4;
    private static final double SHOT_SECONDS = 10.0;

    private static boolean init = false;
    private static boolean auto = true;
    private static boolean needRef = false;
    private static boolean prevHudHidden = false;
    private static int shot = 0;
    private static double shotTime = 0;
    private static double clock = 0;

    private static double curTheta, curPhi, curDist, curShake, refHeading, clip, lastYaw;
    private static double fx, fy, fz; // weich nachgefuehrter Blickpunkt
    private static double zoom = 1.0;
    private static long lastNanos = 0;
    private static final boolean[] arrowDown = new boolean[4];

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
            mc.options.hudHidden = true;       // HUD aus fuer saubere Aufnahmen (F1 blendet es wieder ein)
        } else if (!value && active) {
            mc.options.hudHidden = prevHudHidden;
        }
        active = value;
        init = false;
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

    private static boolean down(long w, int key) {
        return InputUtil.isKeyPressed(w, key);
    }

    private static double lerpAngle(double cur, double tgt, double a) {
        return cur + MathHelper.wrapDegrees(tgt - cur) * a;
    }

    private static void select(int index) {
        shot = index;
        shotTime = 0;
        needRef = true;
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
            shot = 0;
            shotTime = 0;
            needRef = false;
            refHeading = e.getYaw();
            Shot s = SHOTS[0];
            curTheta = refHeading + s.theta();
            curPhi = s.phi();
            curDist = s.dist() * zoom;
            curShake = s.shake();
            fov = s.fov();
            clip = 1.0;
            fx = px; fy = py; fz = pz;
        }
        clock += dt;
        shotTime += dt;

        // Pfeiltasten waehlen eine feste Ansicht (einmal druecken, nicht halten)
        long w = mc.getWindow().getHandle();
        if (mc.currentScreen == null && mc.isWindowFocused()) {
            int[] keys = {GLFW.GLFW_KEY_UP, GLFW.GLFW_KEY_LEFT, GLFW.GLFW_KEY_RIGHT, GLFW.GLFW_KEY_DOWN};
            int[] targets = {SHOT_TOP, SHOT_LEFT, SHOT_RIGHT, SHOT_NEAR};
            for (int i = 0; i < keys.length; i++) {
                boolean d = down(w, keys[i]);
                if (d && !arrowDown[i]) select(targets[i]);
                arrowDown[i] = d;
            }
        }

        // Automatischer Wechsel nach 10 Sekunden
        if (auto && shotTime >= SHOT_SECONDS) {
            select((shot + 1) % SHOTS.length);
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
        double t = Math.min(shotTime, SHOT_SECONDS);
        double tgtTheta = refHeading + s.theta() + s.orbit() * shotTime;
        double tgtPhi = MathHelper.clamp(s.phi() + s.phiRate() * t, -15, 89);
        double tgtDist = Math.max(1.5, (s.dist() + s.dolly() * t) * zoom);
        double tgtFov = MathHelper.clamp(s.fov() + s.fovRate() * t, 30, 110);

        // Weiche Uebergaenge zwischen den Ansichten (ca. 1,5 Sekunden Kamerafahrt)
        double a = 1 - Math.exp(-dt * 2.2);
        curTheta = lerpAngle(curTheta, tgtTheta, a);
        curPhi += (tgtPhi - curPhi) * a;
        curDist += (tgtDist - curDist) * a;
        curShake += (s.shake() - curShake) * a;
        fov += (tgtFov - fov) * a;

        // Blickpunkt folgt dem Spieler mit leichter Traegheit (wirkt wie eine gefuehrte Kamera)
        double ddx = px - fx, ddy = py - fy, ddz = pz - fz;
        if (ddx * ddx + ddy * ddy + ddz * ddz > 100.0) {
            fx = px; fy = py; fz = pz;
        } else {
            double fa = 1 - Math.exp(-dt * 7.0);
            fx += ddx * fa; fy += ddy * fa; fz += ddz * fa;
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
