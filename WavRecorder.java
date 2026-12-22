package com.cinematiccamera.recording;

import javax.sound.sampled.TargetDataLine;
import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.function.BiConsumer;

/** Nimmt das Mikrofon als WAV auf und gibt die Daten zusaetzlich an das Video weiter. */
final class WavRecorder {
    private static final int RATE = 44100;

    private final TargetDataLine line;
    private final RandomAccessFile file;
    private final BiConsumer<byte[], Long> sink;
    private final Thread thread;
    private volatile boolean running = true;
    private long bytes = 0;

    private WavRecorder(TargetDataLine line, RandomAccessFile file, BiConsumer<byte[], Long> sink) {
        this.line = line;
        this.file = file;
        this.sink = sink;
        this.thread = new Thread(this::loop, "ccam-mic");
        this.thread.setDaemon(true);
        this.thread.start();
    }

    static WavRecorder start(File out, int device, BiConsumer<byte[], Long> sink) throws Exception {
        TargetDataLine line = Mic.open(device);
        RandomAccessFile f = new RandomAccessFile(out, "rw");
        f.setLength(0);
        f.write(new byte[44]);
        line.start();
        return new WavRecorder(line, f, sink);
    }

    private void loop() {
        byte[] buf = new byte[4096];
        try {
            while (running) {
                int n = line.read(buf, 0, buf.length);
                if (n > 0) {
                    Mic.applyGain(buf, n);
                    MicMonitor.feed(buf, n);
                    file.write(buf, 0, n);
                    bytes += n;
                    if (sink != null) sink.accept(Arrays.copyOf(buf, n), System.nanoTime());
                }
            }
        } catch (IOException ex) {
            ex.printStackTrace();
        }
    }

    void stop() throws IOException {
        running = false;
        line.stop();
        line.close();
        try {
            thread.join(2000);
        } catch (InterruptedException ignored) {
            Thread.currentThread().interrupt();
        }
        ByteBuffer b = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN);
        b.put("RIFF".getBytes(StandardCharsets.US_ASCII));
        b.putInt((int) (36 + bytes));
        b.put("WAVE".getBytes(StandardCharsets.US_ASCII));
        b.put("fmt ".getBytes(StandardCharsets.US_ASCII));
        b.putInt(16);
        b.putShort((short) 1);
        b.putShort((short) 1);
        b.putInt(RATE);
        b.putInt(RATE * 2);
        b.putShort((short) 2);
        b.putShort((short) 16);
        b.put("data".getBytes(StandardCharsets.US_ASCII));
        b.putInt((int) bytes);
        file.seek(0);
        file.write(b.array());
        file.close();
    }
}
