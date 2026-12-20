package com.cinematiccamera;

import com.cinematiccamera.recording.Recorder;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.text.Text;
import net.minecraft.util.Util;

import java.nio.file.Files;
import java.nio.file.Path;

/** Aufnahme-Menue (F9): Start/Stopp, Mikrofon, Bildrate, Qualitaet, Ordner oeffnen. */
public class RecordingScreen extends Screen {
    private static final int[] FPS_OPTIONS = {24, 30, 60};
    private static final float[] QUALITY_VALUES = {0.55f, 0.75f, 0.9f};
    private static final String[] QUALITY_NAMES = {"Niedrig", "Mittel", "Hoch"};

    private ButtonWidget startStop, mic, fpsButton, qualityButton;

    public RecordingScreen() {
        super(Text.literal("Aufnahme"));
    }

    @Override
    protected void init() {
        int x = this.width / 2 - 100;
        int y = this.height / 2 - 70;
        startStop = this.addDrawableChild(ButtonWidget.builder(Text.empty(), b -> onStartStop())
                .dimensions(x, y, 200, 20).build());
        mic = this.addDrawableChild(ButtonWidget.builder(Text.empty(), b -> {
            Recorder.useMic = !Recorder.useMic;
            refresh();
        }).dimensions(x, y + 26, 200, 20).build());
        fpsButton = this.addDrawableChild(ButtonWidget.builder(Text.empty(), b -> {
            int i = 0;
            for (int k = 0; k < FPS_OPTIONS.length; k++) if (FPS_OPTIONS[k] == Recorder.fps) i = k;
            Recorder.fps = FPS_OPTIONS[(i + 1) % FPS_OPTIONS.length];
            refresh();
        }).dimensions(x, y + 52, 200, 20).build());
        qualityButton = this.addDrawableChild(ButtonWidget.builder(Text.empty(), b -> {
            int i = 1;
            for (int k = 0; k < QUALITY_VALUES.length; k++) if (QUALITY_VALUES[k] == Recorder.quality) i = k;
            Recorder.quality = QUALITY_VALUES[(i + 1) % QUALITY_VALUES.length];
            refresh();
        }).dimensions(x, y + 78, 200, 20).build());
        this.addDrawableChild(ButtonWidget.builder(Text.literal("Ordner öffnen"), b -> openFolder())
                .dimensions(x, y + 104, 200, 20).build());
        this.addDrawableChild(ButtonWidget.builder(Text.literal("Schließen"), b -> this.close())
                .dimensions(x, y + 130, 200, 20).build());
        refresh();
    }

    private void refresh() {
        boolean idle = Recorder.state == Recorder.State.IDLE;
        boolean busy = Recorder.state == Recorder.State.FINISHING;
        startStop.setMessage(Text.literal(idle ? "Aufnahme starten" : "Aufnahme beenden"));
        startStop.active = !busy;
        mic.setMessage(Text.literal("Mikrofon: " + (Recorder.useMic ? "AN" : "AUS")));
        mic.active = idle;
        fpsButton.setMessage(Text.literal("Bildrate: " + Recorder.fps + " FPS"));
        fpsButton.active = idle;
        int qi = 1;
        for (int k = 0; k < QUALITY_VALUES.length; k++) if (QUALITY_VALUES[k] == Recorder.quality) qi = k;
        qualityButton.setMessage(Text.literal("Qualität: " + QUALITY_NAMES[qi]));
        qualityButton.active = idle;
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

    @Override
    public void render(DrawContext context, int mouseX, int mouseY, float delta) {
        this.renderBackground(context);
        context.drawCenteredTextWithShadow(this.textRenderer, Text.literal("Aufnahme-Menü"),
                this.width / 2, this.height / 2 - 92, 0xFFFFFF);
        context.drawCenteredTextWithShadow(this.textRenderer,
                Text.literal("Speichert video.avi und voice.wav in .minecraft/cinematic-recordings"),
                this.width / 2, this.height / 2 + 86, 0xAAAAAA);
        context.drawCenteredTextWithShadow(this.textRenderer,
                Text.literal("Spielsound wird nicht aufgenommen. F9 beendet die Aufnahme."),
                this.width / 2, this.height / 2 + 98, 0xAAAAAA);
        super.render(context, mouseX, mouseY, delta);
    }
}
