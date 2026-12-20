package com.cinematiccamera.recording;

import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.DataLine;
import javax.sound.sampled.TargetDataLine;
import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;

/** Nimmt das Standard-Mikrofon als WAV (44,1 kHz, 16 Bit, Mono) auf. */
final class WavRecorder {
    private static final int RATE = 44100;

    private final TargetDataLine line;
    private final RandomAccessFile file;
    private final Thread thread;
    private volatile boolean running = true;
    private long bytes = 0;

    private WavRecorder(TargetDataLine line, RandomAccessFile file) {
        this.line = line;
        this.file = file;
        this.thread = new Thread(this::loop, "ccam-mic");
        this.thread.setDaemon(true);
        this.thread.start();
    }

    static WavRecorder start(File out) throws Exception {
        AudioFormat fmt = new AudioFormat(RATE, 16, 1, true, false);
        DataLine.Info info = new DataLine.Info(TargetDataLine.class, fmt);
        if (!AudioSystem.isLineSupported(info)) {
            throw new IllegalStateException("Kein Mikrofon gefunden");
        }
        TargetDataLine line = (TargetDataLine) AudioSystem.getLine(info);
        line.open(fmt);
        RandomAccessFile f = new RandomAccessFile(out, "rw");
        f.setLength(0);
        f.write(new byte[44]);
        line.start();
        return new WavRecorder(line, f);
    }

    private void loop() {
        byte[] buf = new byte[4096];
        try {
            while (running) {
                int n = line.read(buf, 0, buf.length);
                if (n > 0) {
                    file.write(buf, 0, n);
                    bytes += n;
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
