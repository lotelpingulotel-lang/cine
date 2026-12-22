package com.cinematiccamera.recording;

import javax.sound.sampled.TargetDataLine;

/** Pegelanzeige: im Menue am Mikrofon mithoeren (nichts wird gespeichert) oder waehrend der Aufnahme. */
public final class MicMonitor {
    /** 0..1 */
    public static volatile double level = 0;
    public static volatile String error = null;

    private static TargetDataLine line;
    private static Thread thread;
    private static volatile boolean running = false;

    private MicMonitor() {}

    /** Berechnet den Pegel aus bereits bearbeiteten Daten. */
    static void feed(byte[] buf, int n) {
        int peak = 0;
        for (int i = 0; i + 1 < n; i += 2) {
            int s = Math.abs((short) ((buf[i + 1] << 8) | (buf[i] & 0xFF)));
            if (s > peak) peak = s;
        }
        level = Math.max(peak / 32768.0, level * 0.8);
    }

    public static synchronized void start(int device) {
        stop();
        error = null;
        try {
            TargetDataLine l = Mic.open(device);
            l.start();
            line = l;
            running = true;
            thread = new Thread(() -> loop(l), "ccam-micmonitor");
            thread.setDaemon(true);
            thread.start();
        } catch (Exception ex) {
            line = null;
            error = "Mikrofon nicht verfügbar";
        }
    }

    public static synchronized void stop() {
        running = false;
        if (line != null) {
            line.stop();
            line.close();
            line = null;
        }
        if (thread != null) {
            try {
                thread.join(500);
            } catch (InterruptedException ignored) {
                Thread.currentThread().interrupt();
            }
            thread = null;
        }
        level = 0;
    }

    private static void loop(TargetDataLine l) {
        byte[] buf = new byte[2048];
        while (running) {
            int n = l.read(buf, 0, buf.length);
            if (n <= 0) {
                if (!running) break;
                continue;
            }
            Mic.applyGain(buf, n);
            feed(buf, n);
        }
    }
}
