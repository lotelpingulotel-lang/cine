package com.cinematiccamera.recording;

import com.cinematiccamera.Settings;

import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.DataLine;
import javax.sound.sampled.Mixer;
import javax.sound.sampled.TargetDataLine;
import java.util.ArrayList;
import java.util.List;

/** Mikrofon-Geraete finden und oeffnen (44,1 kHz, 16 Bit, Mono). */
public final class Mic {
    static final AudioFormat FORMAT = new AudioFormat(44100f, 16, 1, true, false);

    private Mic() {}

    public static List<Mixer.Info> inputs() {
        List<Mixer.Info> result = new ArrayList<>();
        DataLine.Info info = new DataLine.Info(TargetDataLine.class, FORMAT);
        for (Mixer.Info mi : AudioSystem.getMixerInfo()) {
            try {
                if (AudioSystem.getMixer(mi).isLineSupported(info)) result.add(mi);
            } catch (Exception ignored) {
            }
        }
        return result;
    }

    /** Anzeigename: -1 = Standardgeraet. */
    public static String name(int index) {
        if (index < 0) return "Standard";
        List<Mixer.Info> list = inputs();
        if (index >= list.size()) return "Standard";
        String n = list.get(index).getName();
        return n.length() > 26 ? n.substring(0, 25) + "..." : n;
    }

    /** Naechstes Geraet: Standard -> Geraet 0 -> Geraet 1 ... -> Standard. */
    public static int next(int index) {
        int count = inputs().size();
        int n = index + 1;
        return n >= count ? -1 : n;
    }

    static TargetDataLine open(int index) throws Exception {
        DataLine.Info info = new DataLine.Info(TargetDataLine.class, FORMAT);
        TargetDataLine line;
        List<Mixer.Info> list = inputs();
        if (index >= 0 && index < list.size()) {
            line = (TargetDataLine) AudioSystem.getMixer(list.get(index)).getLine(info);
        } else {
            if (!AudioSystem.isLineSupported(info)) {
                throw new IllegalStateException("Kein Mikrofon gefunden");
            }
            line = (TargetDataLine) AudioSystem.getLine(info);
        }
        line.open(FORMAT);
        return line;
    }

    /** Wendet Lautstaerke und Stummschaltung auf 16-Bit-PCM an. */
    static void applyGain(byte[] buf, int n) {
        double g = Settings.muted ? 0.0 : Settings.gain;
        if (g == 1.0) return;
        for (int i = 0; i + 1 < n; i += 2) {
            int v = (short) ((buf[i + 1] << 8) | (buf[i] & 0xFF));
            v = (int) Math.max(-32768, Math.min(32767, Math.round(v * g)));
            buf[i] = (byte) v;
            buf[i + 1] = (byte) (v >> 8);
        }
    }
}
