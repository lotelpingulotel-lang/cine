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

/** Schreibt ein AVI mit Motion-JPEG-Bildern (laeuft in VLC, DaVinci Resolve, Premiere, CapCut, Shotcut). */
final class AviWriter implements Closeable {
    private static final long MAX_BYTES = 3_900_000_000L;

    private final RandomAccessFile f;
    private final int width, height;
    private final long riffSizePos, avihFramesPos, strhLengthPos, moviSizePos, moviTag;
    private final List<long[]> index = new ArrayList<>();
    private int frames = 0;

    AviWriter(File file, int w, int h, int fps) throws IOException {
        this.width = w;
        this.height = h;
        f = new RandomAccessFile(file, "rw");
        f.setLength(0);
        ByteBuffer b = ByteBuffer.allocate(4096).order(ByteOrder.LITTLE_ENDIAN);
        tag(b, "RIFF");
        riffSizePos = b.position();
        b.putInt(0);
        tag(b, "AVI ");
        tag(b, "LIST"); b.putInt(192); tag(b, "hdrl");
        tag(b, "avih"); b.putInt(56);
        b.putInt(1_000_000 / fps);
        b.putInt(0);
        b.putInt(0);
        b.putInt(0x10);
        avihFramesPos = b.position();
        b.putInt(0);
        b.putInt(0);
        b.putInt(1);
        b.putInt(0);
        b.putInt(w);
        b.putInt(h);
        b.putInt(0); b.putInt(0); b.putInt(0); b.putInt(0);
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

    /** @return false, wenn die maximale AVI-Dateigroesse erreicht ist. */
    boolean writeFrame(byte[] jpeg) throws IOException {
        long pos = f.getFilePointer();
        if (pos + jpeg.length + 1_000_000L > MAX_BYTES) return false;
        int pad = jpeg.length & 1;
        ByteBuffer b = ByteBuffer.allocate(8 + jpeg.length + pad).order(ByteOrder.LITTLE_ENDIAN);
        tag(b, "00dc");
        b.putInt(jpeg.length);
        b.put(jpeg);
        f.write(b.array());
        index.add(new long[] {pos - moviTag, jpeg.length});
        frames++;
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
                tag(b, "00dc");
                b.putInt(0x10);
                b.putInt((int) e[0]);
                b.putInt((int) e[1]);
            }
            f.write(b.array());
            long end = f.getFilePointer();
            patch(riffSizePos, end - 8);
            patch(avihFramesPos, frames);
            patch(strhLengthPos, frames);
            patch(moviSizePos, moviEnd - moviTag);
        } finally {
            f.close();
        }
    }
}
