package com.cinematiccamera;

import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.text.Text;

/** Auswahl, welche Kamerafahrten im automatischen Wechsel vorkommen. */
public class CameraScreen extends Screen {
    private final Screen parent;
    private final ButtonWidget[] buttons = new ButtonWidget[CinematicCamera.SHOT_COUNT];
    private int top;

    public CameraScreen(Screen parent) {
        super(Text.literal("Kamerafahrten"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        int cols = this.width >= 320 ? 3 : 2;
        int bw = 96, gap = 4;
        int total = cols * bw + (cols - 1) * gap;
        int x0 = this.width / 2 - total / 2;
        int rows = (CinematicCamera.SHOT_COUNT + cols - 1) / cols;
        top = this.height / 2 - (rows * 22 + 50) / 2;
        for (int i = 0; i < CinematicCamera.SHOT_COUNT; i++) {
            final int idx = i;
            int col = i % cols, row = i / cols;
            buttons[i] = this.addDrawableChild(ButtonWidget.builder(Text.empty(), b -> {
                Settings.enabled[idx] = !Settings.enabled[idx];
                refresh();
            }).dimensions(x0 + col * (bw + gap), top + 14 + row * 22, bw, 20).build());
        }
        int y = top + 14 + rows * 22 + 6;
        this.addDrawableChild(ButtonWidget.builder(Text.literal("Alle an"), b -> setAll(true))
                .dimensions(x0, y, 96, 20).build());
        this.addDrawableChild(ButtonWidget.builder(Text.literal("Alle aus"), b -> setAll(false))
                .dimensions(x0 + 100, y, 96, 20).build());
        this.addDrawableChild(ButtonWidget.builder(Text.literal("Fertig"), b -> this.close())
                .dimensions(x0 + 200 > x0 + total - 96 ? x0 + total - 96 : x0 + 200, y, 96, 20).build());
        refresh();
    }

    private void setAll(boolean value) {
        for (int i = 0; i < CinematicCamera.SHOT_COUNT; i++) Settings.enabled[i] = value;
        refresh();
    }

    private void refresh() {
        for (int i = 0; i < CinematicCamera.SHOT_COUNT; i++) {
            String name = CinematicCamera.SHOT_NAMES[i];
            buttons[i].setMessage(Text.literal(Settings.enabled[i] ? "\u00A7a" + name : "\u00A78" + name));
        }
    }

    @Override
    public void close() {
        Settings.save();
        this.client.setScreen(parent);
    }

    @Override
    public boolean shouldPause() {
        return false;
    }

    @Override
    public void render(DrawContext context, int mouseX, int mouseY, float delta) {
        this.renderBackground(context);
        context.drawCenteredTextWithShadow(this.textRenderer,
                Text.literal("Kamerafahrten (grün = im Wechsel dabei)"), this.width / 2, top, 0xFFFFFF);
        super.render(context, mouseX, mouseY, delta);
    }
}
