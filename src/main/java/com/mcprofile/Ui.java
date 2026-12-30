package com.mcprofile;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;

import java.util.ArrayList;
import java.util.List;

/** Small helpers for drawing. */
final class Ui {
    static final int WINDOW = 0x78101318, PANEL = 0x70101318, CARD = 0x9A1B2027, HOVER = 0xC0343D49, HOLE = 0x70000000, BAR = 0xE0101318, WHITE = 0xFFFFFFFF, GREY = 0xFFB9C3CE, DARK = 0xFF5B6672, SOFT = 0xFF95A1AE, YELLOW = 0xFFFFDD5C, RED = 0xFFFF7A6E, GREEN = 0xFF6FE08A;

    private Ui() {}

    /** A box with soft corners. */
    static void box(GuiGraphicsExtractor g, int x, int y, int w, int h, int color) {
        g.fill(x + 1, y, x + w - 1, y + 1, color);
        g.fill(x, y + 1, x + w, y + h - 1, color);
        g.fill(x + 1, y + h - 1, x + w - 1, y + h, color);
    }

    static void frame(GuiGraphicsExtractor g, int x, int y, int w, int h, int color) {
        g.fill(x + 1, y, x + w - 1, y + 1, color);
        g.fill(x + 1, y + h - 1, x + w - 1, y + h, color);
        g.fill(x, y + 1, x + 1, y + h - 1, color);
        g.fill(x + w - 1, y + 1, x + w, y + h - 1, color);
    }

    /** The picture of a profile, 16 or 32 big. */
    static void icon(GuiGraphicsExtractor g, String name, int x, int y, int size) { Pixels.of("icon/" + name).draw(g, x, y, size / 16); }

    /** A small sign, 12 big. */
    static void sign(GuiGraphicsExtractor g, String name, int x, int y) { Pixels.of(name).draw(g, x, y, 1); }

    static String cut(Font font, String text, int width) { return font.width(text) <= width ? text : font.plainSubstrByWidth(text, Math.max(0, width - font.width("..."))) + "..."; }

    static void text(GuiGraphicsExtractor g, Font font, String text, int x, int y, int width, int color) { g.text(font, cut(font, text, width), x, y, color, true); }

    static void bar(GuiGraphicsExtractor g, int x, int y, int width, int height, double part, int color) {
        g.fill(x, y, x + width, y + height, 0xA0000000);
        g.fill(x, y, x + (int) Math.round(width * Math.clamp(part, 0.0, 1.0)), y + height, color);
    }

    /** On or off. */
    static void toggle(GuiGraphicsExtractor g, int x, int y, boolean on, boolean usable) {
        box(g, x, y, 22, 12, on ? usable ? 0xFF3FB35C : 0xFF4B6B54 : usable ? 0xFF6A7582 : 0xFF454D57);
        box(g, on ? x + 11 : x + 1, y + 1, 10, 10, usable ? WHITE : 0xFF8D97A3);
    }

    /** Shows that there is more above or below. */
    static void scroll(GuiGraphicsExtractor g, int x, int y, int height, int seen, int all, double scroll) {
        if (all <= seen) return;
        int size = Math.max(12, height * seen / all), at = (int) Math.round((height - size) * Math.clamp(scroll / (all - seen), 0.0, 1.0));
        g.fill(x, y, x + 2, y + height, 0x50000000);
        g.fill(x, y + at, x + 2, y + at + size, 0xFF6A7582);
    }

    /** Cuts a long text into lines that aren't wider than this. */
    static List<String> wrap(Font font, String text, int width) {
        List<String> lines = new ArrayList<>();
        String line = "";
        for (String word : text.strip().split("\\s+")) {
            String longer = line.isEmpty() ? word : line + " " + word;
            if (!line.isEmpty() && font.width(longer) > width) {
                lines.add(line);
                line = word;
            } else line = longer;
        }
        lines.add(line);
        return lines;
    }

    static void click() { AbstractWidget.playButtonClickSound(Minecraft.getInstance().getSoundManager()); }
}
