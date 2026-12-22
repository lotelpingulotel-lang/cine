package com.cinematiccamera;

import com.cinematiccamera.recording.Mic;
import com.cinematiccamera.recording.MicMonitor;
import com.cinematiccamera.recording.Recorder;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.SliderWidget;
import net.minecraft.text.Text;
import net.minecraft.util.Util;

import java.nio.file.Files;
import java.nio.file.Path;

/** Aufnahme-Pult (F9) im Stil von OBS: Tabs Aufnahme, Audio, Video, Kamera, Szenen. */
public class RecordingScreen extends Screen {
    private static final int W = 300;
    private static final String[] TABS = {"Aufnahme", "Audio", "Video", "Kamera", "Szenen"};
    private static final int[] FPS_OPTIONS = {24, 30, 60};
    private static final float[] QUALITY_VALUES = {0.55f, 0.75f, 0.9f};
    private static final String[] QUALITY_NAMES = {"Niedrig", "Mittel", "Hoch"};
    private static final int[] RES_OPTIONS = {0, 1080, 720, 480};
    private static final int[] INTERVALS = {5, 8, 10, 15, 20, 30};

    private static int tab = 0;

    private ButtonWidget startStop, pause, mic, device, mute, res, fps, quality;
    private ButtonWidget interval, order, zoomBtn, effectBtn, shotsBtn;
    private final ButtonWidget[] sceneLoad = new ButtonWidget[Settings.SCENES];
    private int left, top, y0;

    public RecordingScreen() {
        super(Text.literal("Aufnahme"));
    }

    private static int nearestQuality() {
        int best = 1;
        float diff = Float.MAX_VALUE;
        for (int k = 0; k < QUALITY_VALUES.length; k++) {
            float d = Math.abs(QUALITY_VALUES[k] - Settings.quality);
            if (d < diff) { diff = d; best = k; }
        }
        return best;
    }

    private static int enabledCount() {
        int n = 0;
        for (int i = 0; i < CinematicCamera.SHOT_COUNT; i++) if (Settings.enabled[i]) n++;
        return n;
    }

    private ButtonWidget add(String label, int y, ButtonWidget.PressAction action) {
        return this.addDrawableChild(ButtonWidget.builder(Text.literal(label), action)
                .dimensions(left, y, W, 20).build());
    }

    @Override
    protected void init() {
        left = this.width / 2 - W / 2;
        top = this.height / 2 - 96;
        y0 = top + 26;

        for (int i = 0; i < TABS.length; i++) {
            final int idx = i;
            ButtonWidget b = this.addDrawableChild(ButtonWidget.builder(Text.literal(TABS[i]), x -> {
                tab = idx;
                this.init(this.client, this.width, this.height);
            }).dimensions(left + i * 61, top, 57, 20).build());
            b.active = tab != i;
        }

        switch (tab) {
            case 0 -> {
                startStop = add("", y0, b -> onStartStop());
                pause = add("", y0 + 24, b -> {
                    Recorder.togglePause(this.client);
                    refresh();
                });
                add("Ordner öffnen", y0 + 48, b -> openFolder());
            }
            case 1 -> {
                mic = add("", y0, b -> {
                    Settings.useMic = !Settings.useMic;
                    refresh();
                    restartMonitor();
                });
                device = add("", y0 + 24, b -> {
                    Settings.micIndex = Mic.next(Settings.micIndex);
                    refresh();
                    restartMonitor();
                });
                this.addDrawableChild(new SliderWidget(left, y0 + 48, W, 20, Text.empty(), Settings.gain / 2.0) {
                    {
                        updateMessage();
                    }

                    @Override
                    protected void updateMessage() {
                        setMessage(Text.literal("Lautstärke: " + (int) Math.round(this.value * 200) + "%"));
                    }

                    @Override
                    protected void applyValue() {
                        Settings.gain = this.value * 2.0;
                    }
                });
                mute = add("", y0 + 72, b -> {
                    Settings.muted = !Settings.muted;
                    refresh();
                });
            }
            case 2 -> {
                res = add("", y0, b -> {
                    int i = 0;
                    for (int k = 0; k < RES_OPTIONS.length; k++) if (RES_OPTIONS[k] == Settings.outHeight) i = k;
                    Settings.outHeight = RES_OPTIONS[(i + 1) % RES_OPTIONS.length];
                    refresh();
                });
                fps = add("", y0 + 24, b -> {
                    int i = 1;
                    for (int k = 0; k < FPS_OPTIONS.length; k++) if (FPS_OPTIONS[k] == Settings.fps) i = k;
                    Settings.fps = FPS_OPTIONS[(i + 1) % FPS_OPTIONS.length];
                    refresh();
                });
                quality = add("", y0 + 48, b -> {
                    Settings.quality = QUALITY_VALUES[(nearestQuality() + 1) % QUALITY_VALUES.length];
                    refresh();
                });
            }
            case 3 -> {
                interval = add("", y0, b -> {
                    int i = 2;
                    for (int k = 0; k < INTERVALS.length; k++) if (INTERVALS[k] == Settings.shotSeconds) i = k;
                    Settings.shotSeconds = INTERVALS[(i + 1) % INTERVALS.length];
                    refresh();
                });
                order = add("", y0 + 24, b -> {
                    Settings.randomOrder = !Settings.randomOrder;
                    refresh();
                });
                zoomBtn = add("", y0 + 48, b -> {
                    Settings.autoZoom = !Settings.autoZoom;
                    refresh();
                });
                effectBtn = add("", y0 + 72, b -> {
                    Effects.set(this.client, (Settings.effect + 1) % Effects.NAMES.length);
                    refresh();
                });
                shotsBtn = add("", y0 + 96, b -> this.client.setScreen(new CameraScreen(this)));
            }
            default -> {
                for (int i = 0; i < Settings.SCENES; i++) {
                    final int n = i;
                    sceneLoad[i] = this.addDrawableChild(ButtonWidget.builder(Text.empty(), b -> {
                        Settings.loadScene(n);
                        Effects.apply(this.client);
                        refresh();
                    }).dimensions(left, y0 + 24 * i, 204, 20).build());
                    this.addDrawableChild(ButtonWidget.builder(Text.literal("Speichern"), b -> {
                        Settings.saveScene(n);
                        refresh();
                    }).dimensions(left + 208, y0 + 24 * i, 92, 20).build());
                }
            }
        }

        this.addDrawableChild(ButtonWidget.builder(Text.literal("Schließen"), b -> this.close())
                .dimensions(left, top + 178, W, 20).build());
        refresh();
        restartMonitor();
    }

    private void restartMonitor() {
        if (tab == 1 && Settings.useMic && Recorder.state == Recorder.State.IDLE) {
            MicMonitor.start(Settings.micIndex);
        } else if (Recorder.state == Recorder.State.IDLE) {
            MicMonitor.stop();
        }
    }

    @Override
    public void removed() {
        Settings.save();
        if (Recorder.state == Recorder.State.IDLE) MicMonitor.stop();
    }

    private void refresh() {
        boolean idle = Recorder.state == Recorder.State.IDLE;
        boolean busy = Recorder.state == Recorder.State.FINISHING;
        if (startStop != null) {
            startStop.setMessage(Text.literal(idle ? "\u25CF Aufnahme starten" : "\u25A0 Aufnahme beenden"));
            startStop.active = !busy;
        }
        if (pause != null) {
            pause.setMessage(Text.literal(Recorder.isPaused() ? "Fortsetzen (F10)" : "Pause (F10)"));
            pause.active = Recorder.state == Recorder.State.RECORDING;
        }
        if (mic != null) {
            mic.setMessage(Text.literal("Mikrofon: " + (Settings.useMic ? "AN" : "AUS")));
            mic.active = idle;
        }
        if (device != null) {
            device.setMessage(Text.literal("Gerät: " + Mic.name(Settings.micIndex)));
            device.active = idle && Settings.useMic;
        }
        if (mute != null) {
            mute.setMessage(Text.literal("Stumm: " + (Settings.muted ? "AN" : "AUS")));
        }
        if (res != null) {
            res.setMessage(Text.literal("Auflösung: " + (Settings.outHeight == 0 ? "Original" : Settings.outHeight + "p")));
            res.active = idle;
        }
        if (fps != null) {
            fps.setMessage(Text.literal("Bildrate: " + Settings.fps + " FPS"));
            fps.active = idle;
        }
        if (quality != null) {
            quality.setMessage(Text.literal("Qualität: " + QUALITY_NAMES[nearestQuality()]));
            quality.active = idle;
        }
        if (interval != null) {
            interval.setMessage(Text.literal("Perspektive wechselt alle " + Settings.shotSeconds + " s"));
        }
        if (order != null) {
            order.setMessage(Text.literal("Reihenfolge: " + (Settings.randomOrder ? "Zufall" : "Der Reihe nach")));
        }
        if (zoomBtn != null) {
            zoomBtn.setMessage(Text.literal("Zufälliges Heranzoomen: " + (Settings.autoZoom ? "AN" : "AUS")));
        }
        if (effectBtn != null) {
            effectBtn.setMessage(Text.literal("Effekt (Zahlentasten 1-9): " + Effects.NAMES[Settings.effect]));
        }
        if (shotsBtn != null) {
            shotsBtn.setMessage(Text.literal("Kamerafahrten wählen … (" + enabledCount() + " von " + CinematicCamera.SHOT_COUNT + ")"));
        }
        if (tab == 4) {
            for (int i = 0; i < Settings.SCENES; i++) {
                if (sceneLoad[i] != null) {
                    sceneLoad[i].setMessage(Text.literal("Szene " + (i + 1) + ": " + Settings.sceneCount(i) + " Fahrten, "
                            + Settings.sceneSecs[i] + " s, " + Effects.NAMES[Settings.sceneEffect[i]]));
                }
            }
        }
    }

    private void onStartStop() {
        if (Recorder.state == Recorder.State.IDLE) {
            Recorder.start(this.client);
            this.close();
        } else {
            Recorder.stop(this.client);
            refresh();
        }
    }

    private void openFolder() {
        try {
            Path base = this.client.runDirectory.toPath().resolve("cinematic-recordings");
            Files.createDirectories(base);
            Util.getOperatingSystem().open(base.toFile());
        } catch (Exception ignored) {
        }
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (CinematicCameraClient.menuKey != null && CinematicCameraClient.menuKey.matchesKey(keyCode, scanCode)) {
            this.close();
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public boolean shouldPause() {
        return false;
    }

    private void line(DrawContext context, String text, int y, int color) {
        context.drawTextWithShadow(this.textRenderer, Text.literal(text), left, y, color);
    }

    @Override
    public void render(DrawContext context, int mouseX, int mouseY, float delta) {
        this.renderBackground(context);
        if (startStop != null || pause != null) refresh();

        switch (tab) {
            case 0 -> {
                Recorder.State st = Recorder.state;
                String status = switch (st) {
                    case IDLE -> "Bereit";
                    case COUNTDOWN -> "Startet ...";
                    case FINISHING -> "Wird gespeichert ...";
                    default -> Recorder.isPaused() ? "Pausiert" : "\u25CF Aufnahme läuft";
                };
                long cap = Recorder.capturedFrames(), skip = Recorder.skippedFrames();
                double pct = cap + skip > 0 ? 100.0 * skip / (cap + skip) : 0;
                int y = y0 + 76;
                line(context, "Status: " + status + "     Zeit: " + Recorder.timeString(Recorder.elapsedSeconds()), y,
                        st == Recorder.State.RECORDING ? 0xFF6060 : 0xFFFFFF);
                line(context, String.format("Datei: %.1f MB     Wiederholte Bilder: %d (%.1f%%)",
                        Recorder.fileBytes() / 1048576.0, skip, pct), y + 12, pct > 5 ? 0xFFB060 : 0xFFFFFF);
                line(context, "Spiel-FPS: " + this.client.getCurrentFps() + "     Warteschlange: "
                        + Recorder.queueSize() + "/" + Recorder.MAX_PENDING, y + 24, 0xAAAAAA);
                line(context, "Quellen: Spielbild, Mikrofon "
                        + (!Settings.useMic ? "(aus)" : Settings.muted ? "(stumm)" : "(an)"), y + 36, 0xAAAAAA);
                line(context, "Während dieses Menü offen ist, wird pausiert.", y + 48, 0x888888);
            }
            case 1 -> {
                int bx = left, by = y0 + 98;
                context.fill(bx, by, bx + W, by + 8, 0xFF303030);
                if (Settings.useMic && MicMonitor.error == null) {
                    double lv = Math.min(1.0, Math.sqrt(MicMonitor.level) * 1.2);
                    int color = lv > 0.9 ? 0xFFE04040 : 0xFF40D060;
                    context.fill(bx, by, bx + (int) (W * lv), by + 8, color);
                }
                String label = !Settings.useMic ? "Mikrofon aus"
                        : MicMonitor.error != null ? MicMonitor.error
                        : "Pegel: sprich etwas, der Balken muss ausschlagen";
                context.drawCenteredTextWithShadow(this.textRenderer, Text.literal(label),
                        this.width / 2, by + 12, 0xAAAAAA);
            }
            case 2 -> {
                line(context, "Kleinere Auflösung = kleinere Datei, weniger Last.", y0 + 76, 0x888888);
                line(context, "Spielsound wird nicht aufgenommen.", y0 + 88, 0x888888);
            }
            case 3 -> {
                line(context, "In der Fahrt: Zahlen 1-9 = Effekt, 0 = aus, Z = Zoom-Stoß", y0 + 124, 0x888888);
                line(context, "Pfeile = Ansicht, Bild hoch/runter = Fahrt wechseln", y0 + 136, 0x888888);
            }
            default -> {
                line(context, "Laden übernimmt Fahrten, Wechselzeit, Zoom und Effekt.", y0 + 102, 0x888888);
                line(context, "Speichern überschreibt die Szene mit den aktuellen Einstellungen.", y0 + 114, 0x888888);
            }
        }
        super.render(context, mouseX, mouseY, delta);
    }
}
