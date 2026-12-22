package com.cinematiccamera;

import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.text.Text;

/** Auswahl, welche Kamerafahrten im automatischen Wechsel vorkommen (mit Seiten). */
public class CameraScreen extends Screen {
    private static final int ROWS = 6;

    private final Screen parent;
    private ButtonWidget[] buttons = new ButtonWidget[0];
    private int[] indices = new int[0];
    private int page = 0, pages = 1, top;

    public CameraScreen(Screen parent) {
        super(Text.literal("Kamerafahrten"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        int cols = this.width >= 320 ? 3 : 2;
        int perPage = cols * ROWS;
        pages = (CinematicCamera.SHOT_COUNT + perPage - 1) / perPage;
        if (page >= pages) page = 0;
        int bw = 96, gap = 4;
        int total = cols * bw + (cols - 1) * gap;
        int x0 = this.width / 2 - total / 2;
        top = this.height / 2 - (ROWS * 22 + 52) / 2;

        int first = page * perPage;
        int n = Math.min(perPage, CinematicCamera.SHOT_COUNT - first);
        buttons = new ButtonWidget[n];
        indices = new int[n];
        for (int k = 0; k < n; k++) {
            final int idx = first + k;
            int col = k % cols, row = k / cols;
            indices[k] = idx;
            buttons[k] = this.addDrawableChild(ButtonWidget.builder(Text.empty(), b -> {
                Settings.enabled[idx] = !Settings.enabled[idx];
                refresh();
            }).dimensions(x0 + col * (bw + gap), top + 14 + row * 22, bw, 20).build());
        }

        int y = top + 14 + ROWS * 22 + 6;
        int aw = 24;
        int w3 = (total - 2 * aw - 4 * 4) / 3;
        int x = x0;
        this.addDrawableChild(ButtonWidget.builder(Text.literal("<"), b -> {
            page = (page + pages - 1) % pages;
            this.init(this.client, this.width, this.height);
        }).dimensions(x, y, aw, 20).build());
        x += aw + 4;
        this.addDrawableChild(ButtonWidget.builder(Text.literal(">"), b -> {
            page = (page + 1) % pages;
            this.init(this.client, this.width, this.height);
        }).dimensions(x, y, aw, 20).build());
        x += aw + 4;
        this.addDrawableChild(ButtonWidget.builder(Text.literal("Alle an"), b -> setAll(true))
                .dimensions(x, y, w3, 20).build());
        x += w3 + 4;
        this.addDrawableChild(ButtonWidget.builder(Text.literal("Alle aus"), b -> setAll(false))
                .dimensions(x, y, w3, 20).build());
        x += w3 + 4;
        this.addDrawableChild(ButtonWidget.builder(Text.literal("Fertig"), b -> this.close())
                .dimensions(x, y, w3, 20).build());
        refresh();
    }

    private void setAll(boolean value) {
        for (int i = 0; i < CinematicCamera.SHOT_COUNT; i++) Settings.enabled[i] = value;
        refresh();
    }

    private void refresh() {
        for (int k = 0; k < buttons.length; k++) {
            int i = indices[k];
            String name = CinematicCamera.SHOT_NAMES[i];
            buttons[k].setMessage(Text.literal(Settings.enabled[i] ? "\u00A7a" + name : "\u00A78" + name));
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
                Text.literal("Kamerafahrten (grün = im Wechsel dabei) - Seite " + (page + 1) + "/" + pages),
                this.width / 2, top, 0xFFFFFF);
        super.render(context, mouseX, mouseY, delta);
    }
}
