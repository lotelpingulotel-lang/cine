package com.cinematiccamera.recording;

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
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.LinkedBlockingQueue;

/**
 * Nimmt das fertig gerenderte Spielbild (wie auf dem Bildschirm) als Video auf
 * und optional das Mikrofon als separate WAV-Datei.
 */
public final class Recorder {
    public enum State { IDLE, COUNTDOWN, RECORDING, FINISHING }

    public static volatile State state = State.IDLE;
    public static int fps = 30;
    public static float quality = 0.75f;
    public static boolean useMic = true;

    private static final int MAX_PENDING = 6;

    private record Frame(byte[] jpeg, int width, int height) {}
    private record Job(long index, Future<Frame> frame) {}
    private static final Job POISON = new Job(-1, null);

    private static int countdown;
    private static int recFps;
    private static Path dir;
    private static ExecutorService encoders;
    private static LinkedBlockingQueue<Job> queue;
    private static Thread writerThread;
    private static WavRecorder wav;
    private static long startNanos;
    private static long lastIndex;
    private static boolean firstFrame;
    private static volatile boolean limitReached;

    static {
        ImageIO.setUseCache(false);
    }

    private Recorder() {}

    private static void send(MinecraftClient mc, String msg) {
        if (mc.player != null) mc.player.sendMessage(Text.literal(msg), true);
    }

    /** Startet mit 3 Sekunden Vorlauf, damit die Einblendung nicht im Video landet. */
    public static void start(MinecraftClient mc) {
        if (state != State.IDLE) return;
        state = State.COUNTDOWN;
        countdown = 64;
        send(mc, "Aufnahme startet in 3 Sekunden (F9 beendet sie)");
    }

    public static void tick(MinecraftClient mc) {
        if (state == State.COUNTDOWN && --countdown <= 0) {
            beginCapture(mc);
        }
        if (state == State.RECORDING && limitReached) {
            limitReached = false;
            stop(mc);
        }
    }

    private static void beginCapture(MinecraftClient mc) {
        try {
            String ts = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd_HH-mm-ss"));
            dir = mc.runDirectory.toPath().resolve("cinematic-recordings").resolve(ts);
            Files.createDirectories(dir);
            queue = new LinkedBlockingQueue<>();
            int n = Math.max(2, Math.min(4, Runtime.getRuntime().availableProcessors() / 2));
            encoders = Executors.newFixedThreadPool(n, r -> {
                Thread t = new Thread(r, "ccam-encoder");
                t.setDaemon(true);
                return t;
            });
            recFps = fps;
            wav = null;
            if (useMic) {
                try {
                    wav = WavRecorder.start(dir.resolve("voice.wav").toFile());
                } catch (Exception ex) {
                    wav = null;
                    send(mc, "Mikrofon nicht verfuegbar, Aufnahme ohne Ton");
                }
            }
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
        if (firstFrame) {
            startNanos = now;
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
        lastIndex = idx;
        final float q = quality;
        Future<Frame> fut = encoders.submit(() -> {
            try {
                return encode(img, q);
            } finally {
                img.close();
            }
        });
        queue.add(new Job(idx, fut));
    }

    private static Frame encode(NativeImage image, float q) throws IOException {
        int w = image.getWidth(), h = image.getHeight();
        BufferedImage bi = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        int[] px = ((DataBufferInt) bi.getRaster().getDataBuffer()).getData();
        for (int y = 0; y < h; y++) {
            int row = y * w;
            for (int x = 0; x < w; x++) {
                int c = image.getColor(x, y); // ABGR
                px[row + x] = ((c & 0xFF) << 16) | (c & 0xFF00) | ((c >> 16) & 0xFF);
            }
        }
        ByteArrayOutputStream bos = new ByteArrayOutputStream(Math.max(1024, w * h / 8));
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
        return new Frame(bos.toByteArray(), w, h);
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
                        avi = new AviWriter(dir.resolve("video.avi").toFile(), f.width(), f.height(), recFps);
                    }
                    if (f.width() != avi.width() || f.height() != avi.height()) continue;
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
                    avi.close();
                } catch (IOException ex) {
                    ex.printStackTrace();
                }
            }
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
