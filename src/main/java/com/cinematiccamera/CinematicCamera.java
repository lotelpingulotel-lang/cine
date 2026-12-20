package com.cinematiccamera;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.util.InputUtil;
import net.minecraft.entity.Entity;
import net.minecraft.text.Text;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import org.lwjgl.glfw.GLFW;

/** Zustand und Berechnung der Cinematic Camera. Winkel in Grad. */
public final class CinematicCamera {
    public static boolean active = false;

    private static boolean init = false;
    private static boolean follow = false;
    private static boolean autoOrbit = false;

    // Aktuelle (geglaettete) und Ziel-Werte
    private static double curTheta, curPhi, curDist, curH;
    private static double offset, tgtPhi, tgtDist, tgtH;
    private static double heading;
    private static double lastYaw = 0;
    private static long lastNanos = 0;
    private static final boolean[] kpDown = new boolean[6];

    private CinematicCamera() {}

    public static void toggle(MinecraftClient mc) {
        if (mc.player == null || mc.world == null) return;
        setActive(!active);
        mc.player.sendMessage(Text.literal(active ? "Cinematic Camera: AN" : "Cinematic Camera: AUS"), true);
    }

    public static void setActive(boolean value) {
        active = value;
        init = false;
        if (!value) {
            follow = false;
            autoOrbit = false;
        }
    }

    public static void toggleOrbit(MinecraftClient mc) {
        autoOrbit = !autoOrbit;
        if (mc.player != null) {
            mc.player.sendMessage(Text.literal(autoOrbit ? "Auto-Orbit: AN" : "Auto-Orbit: AUS"), true);
        }
    }

    public static void toggleFollow(MinecraftClient mc) {
        if (mc.player == null) return;
        double oldBase = follow ? heading : 0;
        follow = !follow;
        if (follow) heading = mc.player.getYaw();
        double newBase = follow ? heading : 0;
        offset += oldBase - newBase;
        mc.player.sendMessage(Text.literal(follow ? "Folgemodus: AN" : "Folgemodus: AUS"), true);
    }

    public static void scroll(double amount) {
        tgtDist = MathHelper.clamp(tgtDist * Math.pow(0.88, amount), 0.6, 80.0);
    }

    private static boolean down(long w, int key) {
        return InputUtil.isKeyPressed(w, key);
    }

    private static double lerpAngle(double cur, double tgt, double a) {
        return cur + MathHelper.wrapDegrees(tgt - cur) * a;
    }

    private static void preset(Entity e, int idx, double delta, double phi, double dist) {
        double base = follow ? heading : 0;
        offset = (e.getYaw() + delta) - base;
        tgtPhi = phi;
        tgtDist = dist;
        tgtH = 0;
    }

    /** Liefert {x, y, z, yaw, pitch} der Renderkamera oder null. */
    public static double[] compute(Entity e, float tickDelta) {
        MinecraftClient mc = MinecraftClient.getInstance();
        long now = System.nanoTime();
        double dt = init ? Math.min(0.1, (now - lastNanos) / 1.0e9) : 0.0;
        lastNanos = now;

        if (!init) {
            init = true;
            offset = e.getYaw();            // Start: hinter dem Spieler
            tgtPhi = 20; tgtDist = 5; tgtH = 0;
            curTheta = offset; curPhi = tgtPhi; curDist = tgtDist; curH = tgtH;
            heading = e.getYaw();
        }

        long w = mc.getWindow().getHandle();
        boolean input = mc.currentScreen == null && mc.isWindowFocused();

        if (input) {
            if (down(w, GLFW.GLFW_KEY_LEFT))  offset += 90 * dt;
            if (down(w, GLFW.GLFW_KEY_RIGHT)) offset -= 90 * dt;
            if (down(w, GLFW.GLFW_KEY_UP))    tgtPhi += 45 * dt;
            if (down(w, GLFW.GLFW_KEY_DOWN))  tgtPhi -= 45 * dt;
            if (down(w, GLFW.GLFW_KEY_PAGE_UP))   tgtH += 8 * dt;
            if (down(w, GLFW.GLFW_KEY_PAGE_DOWN)) tgtH -= 8 * dt;

            int[] keys = {GLFW.GLFW_KEY_KP_1, GLFW.GLFW_KEY_KP_2, GLFW.GLFW_KEY_KP_3,
                          GLFW.GLFW_KEY_KP_4, GLFW.GLFW_KEY_KP_5, GLFW.GLFW_KEY_KP_6};
            for (int i = 0; i < keys.length; i++) {
                boolean d = down(w, keys[i]);
                if (d && !kpDown[i]) {
                    switch (i) {
                        case 0 -> preset(e, i, 0, 89, 8);      // von oben
                        case 1 -> preset(e, i, 90, 8, 5);      // seitlich
                        case 2 -> preset(e, i, 180, 10, 5);    // von vorne
                        case 3 -> preset(e, i, 0, 12, 5);      // von hinten
                        case 4 -> preset(e, i, 135, 40, 9);    // schraeg von oben
                        default -> preset(e, i, 0, 20, 5);     // Reset
                    }
                }
                kpDown[i] = d;
            }
        }

        if (autoOrbit) offset += 25 * dt;

        if (follow) {
            Vec3d v = e.getVelocity();
            if (v.x * v.x + v.z * v.z > 0.0009) {
                double motionYaw = Math.toDegrees(Math.atan2(-v.x, v.z));
                heading = lerpAngle(heading, motionYaw, 1 - Math.exp(-dt * 1.5));
            }
        }

        tgtPhi = MathHelper.clamp(tgtPhi, -15, 89);
        tgtH = MathHelper.clamp(tgtH, -8, 64);
        double tgtTheta = (follow ? heading : 0) + offset;

        double a = 1 - Math.exp(-dt * 10);
        curTheta = lerpAngle(curTheta, tgtTheta, a);
        curPhi += (tgtPhi - curPhi) * a;
        curDist += (tgtDist - curDist) * a;
        curH += (tgtH - curH) * a;

        Vec3d p = e.getLerpedPos(tickDelta);
        double tx = p.x, ty = p.y + e.getHeight() * 0.6, tz = p.z;
        double th = Math.toRadians(curTheta), ph = Math.toRadians(curPhi);
        double cx = tx + curDist * Math.sin(th) * Math.cos(ph);
        double cy = ty + curDist * Math.sin(ph) + curH;
        double cz = tz - curDist * Math.cos(th) * Math.cos(ph);

        double dx = tx - cx, dy = ty - cy, dz = tz - cz;
        double hor = Math.sqrt(dx * dx + dz * dz);
        double yaw = hor < 1.0e-3 ? lastYaw : Math.toDegrees(Math.atan2(-dx, dz));
        double pitch = -Math.toDegrees(Math.atan2(dy, hor));
        lastYaw = yaw;
        return new double[] {cx, cy, cz, yaw, pitch};
    }
}
