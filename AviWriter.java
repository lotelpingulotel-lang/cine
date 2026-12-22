package com.cinematiccamera.recording;

import java.io.Closeable;
import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * Schreibt ein AVI: Motion-JPEG-Video und optional eine PCM-Tonspur
 * (laeuft in VLC, DaVinci Resolve, Premiere, CapCut, Shotcut).
 */
final class AviWriter implements Closeable {
    private static final long MAX_BYTES = 3_900_000_000L;

    private final RandomAccessFile f;
    private final int width, height;
    private final boolean audio;
    private final long riffSizePos, avihFramesPos, strhLengthPos, audioLengthPos, moviSizePos, moviTag;
    private final List<long[]> index = new ArrayList<>(); // {offset, size, stream}
    private int frames = 0;
    private long audioBytes = 0;

    AviWriter(File file, int w, int h, int fps, boolean audio) throws IOException {
        this.width = w;
        this.height = h;
        this.audio = audio;
        f = new RandomAccessFile(file, "rw");
        f.setLength(0);
        ByteBuffer b = ByteBuffer.allocate(4096).order(ByteOrder.LITTLE_ENDIAN);
        tag(b, "RIFF");
        riffSizePos = b.position();
        b.putInt(0);
        tag(b, "AVI ");
        tag(b, "LIST"); b.putInt(audio ? 294 : 192); tag(b, "hdrl");
        tag(b, "avih"); b.putInt(56);
        b.putInt(1_000_000 / fps);
        b.putInt(0);
        b.putInt(0);
        b.putInt(0x10);
        avihFramesPos = b.position();
        b.putInt(0);
        b.putInt(0);
        b.putInt(audio ? 2 : 1);
        b.putInt(0);
        b.putInt(w);
        b.putInt(h);
        b.putInt(0); b.putInt(0); b.putInt(0); b.putInt(0);
        // Videostream
        tag(b, "LIST"); b.putInt(116); tag(b, "strl");
        tag(b, "strh"); b.putInt(56);
        tag(b, "vids");
        tag(b, "MJPG");
        b.putInt(0);
        b.putShort((short) 0);
        b.putShort((short) 0);
        b.putInt(0);
        b.putInt(1);
        b.putInt(fps);
        b.putInt(0);
        strhLengthPos = b.position();
        b.putInt(0);
        b.putInt(0);
        b.putInt(-1);
        b.putInt(0);
        b.putShort((short) 0);
        b.putShort((short) 0);
        b.putShort((short) w);
        b.putShort((short) h);
        tag(b, "strf"); b.putInt(40);
        b.putInt(40);
        b.putInt(w);
        b.putInt(h);
        b.putShort((short) 1);
        b.putShort((short) 24);
        tag(b, "MJPG");
        b.putInt(w * h * 3);
        b.putInt(0); b.putInt(0); b.putInt(0); b.putInt(0);
        // Tonstream (PCM 44,1 kHz, 16 Bit, Mono)
        if (audio) {
            tag(b, "LIST"); b.putInt(94); tag(b, "strl");
            tag(b, "strh"); b.putInt(56);
            tag(b, "auds");
            b.putInt(0);
            b.putInt(0);
            b.putShort((short) 0);
            b.putShort((short) 0);
            b.putInt(0);
            b.putInt(2);
            b.putInt(88200);
            b.putInt(0);
            audioLengthPos = b.position();
            b.putInt(0);
            b.putInt(0);
            b.putInt(-1);
            b.putInt(2);
            b.putShort((short) 0);
            b.putShort((short) 0);
            b.putShort((short) 0);
            b.putShort((short) 0);
            tag(b, "strf"); b.putInt(18);
            b.putShort((short) 1);
            b.putShort((short) 1);
            b.putInt(44100);
            b.putInt(88200);
            b.putShort((short) 2);
            b.putShort((short) 16);
            b.putShort((short) 0);
        } else {
            audioLengthPos = -1;
        }
        tag(b, "LIST");
        moviSizePos = b.position();
        b.putInt(0);
        moviTag = b.position();
        tag(b, "movi");
        f.write(b.array(), 0, b.position());
    }

    int width() { return width; }
    int height() { return height; }

    private static void tag(ByteBuffer b, String s) {
        b.put(s.getBytes(StandardCharsets.US_ASCII));
    }

    private boolean writeChunk(String id, byte[] data, int len, int stream) throws IOException {
        long pos = f.getFilePointer();
        if (pos + len + 1_000_000L > MAX_BYTES) return false;
        int pad = len & 1;
        ByteBuffer b = ByteBuffer.allocate(8 + len + pad).order(ByteOrder.LITTLE_ENDIAN);
        tag(b, id);
        b.putInt(len);
        b.put(data, 0, len);
        f.write(b.array());
        index.add(new long[] {pos - moviTag, len, stream});
        return true;
    }

    /** @return false, wenn die maximale AVI-Dateigroesse erreicht ist. */
    boolean writeFrame(byte[] jpeg) throws IOException {
        if (!writeChunk("00dc", jpeg, jpeg.length, 0)) return false;
        frames++;
        return true;
    }

    boolean writeAudio(byte[] pcm) throws IOException {
        if (!audio) return true;
        if (!writeChunk("01wb", pcm, pcm.length, 1)) return false;
        audioBytes += pcm.length;
        return true;
    }

    private void patch(long pos, long value) throws IOException {
        f.seek(pos);
        f.write(ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt((int) value).array());
    }

    @Override
    public void close() throws IOException {
        try {
            long moviEnd = f.getFilePointer();
            ByteBuffer b = ByteBuffer.allocate(8 + index.size() * 16).order(ByteOrder.LITTLE_ENDIAN);
            tag(b, "idx1");
            b.putInt(index.size() * 16);
            for (long[] e : index) {
                tag(b, e[2] == 0 ? "00dc" : "01wb");
                b.putInt(0x10);
                b.putInt((int) e[0]);
                b.putInt((int) e[1]);
            }
            f.write(b.array());
            long end = f.getFilePointer();
            patch(riffSizePos, end - 8);
            patch(avihFramesPos, frames);
            patch(strhLengthPos, frames);
            if (audio && audioLengthPos >= 0) patch(audioLengthPos, audioBytes / 2);
            patch(moviSizePos, moviEnd - moviTag);
        } finally {
            f.close();
        }
    }
}
