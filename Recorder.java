package com.cinematiccamera.recording;

import com.cinematiccamera.CameraScreen;
import com.cinematiccamera.CinematicCamera;
import com.cinematiccamera.RecordingScreen;
import com.cinematiccamera.Settings;
import net.minecraft.SharedConstants;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gl.Framebuffer;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.client.util.ScreenshotRecorder;
import net.minecraft.text.Text;

import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.ImageOutputStream;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.LinkedBlockingQueue;

/**
 * Nimmt das fertig gerenderte Spielbild (wie auf dem Bildschirm) als Video auf
 * und optional das Mikrofon (im Video und als separate WAV-Datei).
 * Waehrend die Aufnahme-Menues offen sind, wird automatisch pausiert.
 */
public final class Recorder {
    public enum State { IDLE, COUNTDOWN, RECORDING, FINISHING }

    public static volatile State state = State.IDLE;

    public static final int MAX_PENDING = 6;

    private record Frame(byte[] jpeg, int width, int height) {}
    private record Job(long index, Future<Frame> frame) {}
    private record AudioChunk(byte[] data, long endNanos) {}
    private static final Job POISON = new Job(-1, null);

    private static int countdown, recFps, recOutHeight, titleTicks;
    private static Path dir, videoFile;
    private static ExecutorService encoders;
    private static LinkedBlockingQueue<Job> queue;
    private static Thread writerThread;
    private static WavRecorder wav;
    private static final ConcurrentLinkedQueue<AudioChunk> audioQueue = new ConcurrentLinkedQueue<>();
    private static boolean recAudio;
    private static volatile long startNanos, cutoffNanos;
    private static volatile long lastIndex = -1;
    private static long pauseStart;
    private static boolean firstFrame, titleSet;
    private static volatile boolean limitReached, userPaused, audioPaused;
    private static volatile long skipped, captured;

    static {
        ImageIO.setUseCache(false);
    }

    private Recorder() {}

    private static void send(MinecraftClient mc, String msg) {
        if (mc.player != null) mc.player.sendMessage(Text.literal(msg), true);
    }

    // ---------- Status fuer das Menue ----------
    public static boolean isPaused() { return userPaused; }
    public static long elapsedSeconds() {
        return recFps > 0 && lastIndex >= 0 ? (lastIndex + 1) / recFps : 0;
    }
    public static long fileBytes() {
        Path f = videoFile;
        return f != null ? f.toFile().length() : 0;
    }
    public static long skippedFrames() { return skipped; }
    public static int queueSize() { LinkedBlockingQueue<Job> q = queue; return q != null ? q.size() : 0; }
    public static long capturedFrames() { return captured; }

    public static String timeString(long sec) {
        return String.format("%02d:%02d:%02d", sec / 3600, (sec / 60) % 60, sec % 60);
    }

    // ---------- Steuerung ----------
    /** Normal: 3 Sekunden Vorlauf. In der Kamerafahrt (keine Einblendungen sichtbar): fast sofort. */
    public static void start(MinecraftClient mc) {
        if (state != State.IDLE) return;
        Settings.save();
        state = State.COUNTDOWN;
        boolean ride = CinematicCamera.active;
        countdown = ride ? 5 : 64;
        if (!ride) send(mc, "Aufnahme startet in 3 Sekunden (F9: Menü, F10: Pause)");
    }

    public static void togglePause(MinecraftClient mc) {
        if (state != State.RECORDING) return;
        userPaused = !userPaused;
        send(mc, userPaused ? "Aufnahme pausiert" : "Aufnahme läuft weiter");
    }

    public static void tick(MinecraftClient mc) {
        if (state == State.COUNTDOWN && --countdown <= 0) {
            beginCapture(mc);
        }
        if (state == State.RECORDING && limitReached) {
            limitReached = false;
            stop(mc);
        }
        if (state == State.RECORDING) {
            // Anzeige in der Fensterleiste (nicht im Video sichtbar)
            if (++titleTicks >= 20) {
                titleTicks = 0;
                mc.getWindow().setTitle("Minecraft  \u25CF REC " + timeString(elapsedSeconds())
                        + (userPaused ? "  (Pause)" : ""));
                titleSet = true;
            }
        } else if (titleSet && state == State.IDLE) {
            titleSet = false;
            mc.getWindow().setTitle("Minecraft " + SharedConstants.getGameVersion().getName());
        }
    }

    private static void beginCapture(MinecraftClient mc) {
        try {
            String ts = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd_HH-mm-ss"));
            dir = mc.runDirectory.toPath().resolve("cinematic-recordings").resolve(ts);
            Files.createDirectories(dir);
            videoFile = dir.resolve("video.avi");
            queue = new LinkedBlockingQueue<>();
            int n = Math.max(2, Math.min(4, Runtime.getRuntime().availableProcessors() / 2));
            encoders = Executors.newFixedThreadPool(n, r -> {
                Thread t = new Thread(r, "ccam-encoder");
                t.setDaemon(true);
                return t;
            });
            recFps = Settings.fps;
            recOutHeight = Settings.outHeight;
            wav = null;
            audioQueue.clear();
            userPaused = false;
            audioPaused = false;
            pauseStart = 0;
            skipped = 0;
            captured = 0;
            if (Settings.useMic) {
                try {
                    wav = WavRecorder.start(dir.resolve("voice.wav").toFile(), Settings.micIndex,
                            (d, t) -> {
                                if (!audioPaused) audioQueue.add(new AudioChunk(d, t));
                            });
                } catch (Exception ex) {
                    wav = null;
                    send(mc, "Mikrofon nicht verfügbar, Aufnahme ohne Ton");
                }
            }
            recAudio = wav != null;
            firstFrame = true;
            lastIndex = -1;
            limitReached = false;
            writerThread = new Thread(Recorder::writerLoop, "ccam-writer");
            writerThread.setDaemon(true);
            writerThread.start();
            state = State.RECORDING;
        } catch (Exception ex) {
            ex.printStackTrace();
            state = State.IDLE;
            send(mc, "Aufnahme konnte nicht gestartet werden");
        }
    }

    /** Wird nach jedem fertig gerenderten Bild aufgerufen (Render-Thread). */
    public static void onFrame(MinecraftClient mc) {
        if (state != State.RECORDING) return;
        long now = System.nanoTime();

        // Pause (Taste F10) oder geoeffnetes Aufnahme-Menue: nichts aufnehmen, Zeitachse anhalten
        boolean pausedNow = userPaused
                || mc.currentScreen instanceof RecordingScreen
                || mc.currentScreen instanceof CameraScreen;
        audioPaused = pausedNow;
        if (pausedNow) {
            if (pauseStart == 0) pauseStart = now;
            return;
        }
        if (pauseStart != 0) {
            startNanos += now - pauseStart;
            pauseStart = 0;
        }

        if (firstFrame) {
            startNanos = now;
            cutoffNanos = now;
            firstFrame = false;
        }
        long idx = (now - startNanos) * recFps / 1_000_000_000L;
        if (idx <= lastIndex) return;
        if (queue.size() >= MAX_PENDING) return;
        Framebuffer fb = mc.getFramebuffer();
        if (fb == null || fb.textureWidth <= 0 || fb.textureHeight <= 0) return;
        NativeImage img;
        try {
            img = ScreenshotRecorder.takeScreenshot(fb);
        } catch (Exception ex) {
            return;
        }
        if (lastIndex >= 0 && idx > lastIndex + 1) skipped += idx - lastIndex - 1;
        captured++;
        lastIndex = idx;
        final float q = Settings.quality;
        final int outH = recOutHeight;
        Future<Frame> fut = encoders.submit(() -> {
            try {
                return encode(img, q, outH);
            } finally {
                img.close();
            }
        });
        queue.add(new Job(idx, fut));
    }

    private static Frame encode(NativeImage image, float q, int outHeight) throws IOException {
        int w = image.getWidth(), h = image.getHeight();
        int tw = w, th = h;
        if (outHeight > 0 && h > outHeight) {
            th = outHeight & ~1;
            tw = Math.max(2, (int) Math.round(w * (double) th / h)) & ~1;
        }
        BufferedImage bi = new BufferedImage(tw, th, BufferedImage.TYPE_INT_RGB);
        int[] px = ((DataBufferInt) bi.getRaster().getDataBuffer()).getData();
        if (tw == w && th == h) {
            for (int y = 0; y < h; y++) {
                int row = y * w;
                for (int x = 0; x < w; x++) {
                    int c = image.getColor(x, y); // ABGR
                    px[row + x] = ((c & 0xFF) << 16) | (c & 0xFF00) | ((c >> 16) & 0xFF);
                }
            }
        } else {
            // Verkleinern mit 2x2-Mittelung (weniger Treppenstufen)
            for (int y = 0; y < th; y++) {
                int sy = (int) ((long) y * h / th);
                int sy2 = Math.min(h - 1, sy + 1);
                for (int x = 0; x < tw; x++) {
                    int sx = (int) ((long) x * w / tw);
                    int sx2 = Math.min(w - 1, sx + 1);
                    int c0 = image.getColor(sx, sy), c1 = image.getColor(sx2, sy);
                    int c2 = image.getColor(sx, sy2), c3 = image.getColor(sx2, sy2);
                    int r = ((c0 & 0xFF) + (c1 & 0xFF) + (c2 & 0xFF) + (c3 & 0xFF)) >> 2;
                    int g = (((c0 >> 8) & 0xFF) + ((c1 >> 8) & 0xFF) + ((c2 >> 8) & 0xFF) + ((c3 >> 8) & 0xFF)) >> 2;
                    int b = (((c0 >> 16) & 0xFF) + ((c1 >> 16) & 0xFF) + ((c2 >> 16) & 0xFF) + ((c3 >> 16) & 0xFF)) >> 2;
                    px[y * tw + x] = (r << 16) | (g << 8) | b;
                }
            }
        }
        ByteArrayOutputStream bos = new ByteArrayOutputStream(Math.max(1024, tw * th / 8));
        ImageWriter wr = ImageIO.getImageWritersByFormatName("jpeg").next();
        try (ImageOutputStream ios = ImageIO.createImageOutputStream(bos)) {
            ImageWriteParam p = wr.getDefaultWriteParam();
            p.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
            p.setCompressionQuality(q);
            wr.setOutput(ios);
            wr.write(null, new IIOImage(bi, null, null), p);
        } finally {
            wr.dispose();
        }
        return new Frame(bos.toByteArray(), tw, th);
    }

    /** Schreibt die kodierten Bilder der Reihe nach; verpasste Bilder werden wiederholt, damit das Tempo stimmt. */
    private static void writerLoop() {
        AviWriter avi = null;
        byte[] last = null;
        long next = 0;
        boolean full = false;
        try {
            while (true) {
                Job j = queue.take();
                if (j == POISON) break;
                if (full) continue;
                Frame f;
                try {
                    f = j.frame().get();
                } catch (Exception ex) {
                    continue;
                }
                try {
                    if (avi == null) {
                        avi = new AviWriter(videoFile.toFile(), f.width(), f.height(), recFps, recAudio);
                    }
                    if (f.width() != avi.width() || f.height() != avi.height()) continue;
                    drainAudio(avi);
                    if (last == null) next = j.index();
                    while (next < j.index()) {
                        if (!avi.writeFrame(last)) { full = true; break; }
                        next++;
                    }
                    if (full || !avi.writeFrame(f.jpeg())) {
                        full = true;
                        limitReached = true;
                        continue;
                    }
                    next = j.index() + 1;
                    last = f.jpeg();
                } catch (IOException ex) {
                    ex.printStackTrace();
                }
            }
        } catch (InterruptedException ignored) {
            Thread.currentThread().interrupt();
        } finally {
            if (avi != null) {
                try {
                    drainAudio(avi);
                } catch (IOException ex) {
                    ex.printStackTrace();
                }
                try {
                    avi.close();
                } catch (IOException ex) {
                    ex.printStackTrace();
                }
            }
        }
    }

    /** Schreibt aufgelaufene Tonstuecke in das AVI (Ton vor dem ersten Videobild wird verworfen). */
    private static void drainAudio(AviWriter avi) throws IOException {
        AudioChunk c;
        while ((c = audioQueue.poll()) != null) {
            if (c.endNanos() <= cutoffNanos) continue;
            avi.writeAudio(c.data());
        }
    }

    private static void finish() {
        try {
            if (wav != null) wav.stop();
        } catch (Exception ex) {
            ex.printStackTrace();
        }
        wav = null;
        try {
            queue.add(POISON);
            writerThread.join();
        } catch (InterruptedException ignored) {
            Thread.currentThread().interrupt();
        }
        encoders.shutdown();
    }

    public static void stop(MinecraftClient mc) {
        if (state == State.COUNTDOWN) {
            state = State.IDLE;
            send(mc, "Aufnahme abgebrochen");
            return;
        }
        if (state != State.RECORDING) return;
        state = State.FINISHING;
        userPaused = false;
        final Path d = dir;
        Thread t = new Thread(() -> {
            finish();
            mc.execute(() -> {
                state = State.IDLE;
                send(mc, "Aufnahme gespeichert: cinematic-recordings/" + d.getFileName());
            });
        }, "ccam-finish");
        t.start();
    }

    /** Beim Beenden des Spiels: Aufnahme sauber abschliessen, damit die Dateien nicht kaputt sind. */
    public static void stopBlocking() {
        if (state == State.RECORDING) {
            state = State.FINISHING;
            finish();
            state = State.IDLE;
        }
    }
}
