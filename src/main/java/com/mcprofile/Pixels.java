package com.mcprofile;

import net.minecraft.client.gui.GuiGraphicsExtractor;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.InputStream;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;

/** A small picture that is drawn as coloured boxes. It doesn't need the game's textures, so it also works while the game loads them again. */
final class Pixels {
    private static final Pixels EMPTY = new Pixels(new int[0]);
    private static final Map<String, Pixels> READY = new HashMap<>();

    /** Pieces of a line with one colour: x, y, width, colour. */
    private final int[] pieces;

    private Pixels(int[] pieces) { this.pieces = pieces; }

    static Pixels of(BufferedImage image) {
        int[] pieces = new int[image.getWidth() * image.getHeight() * 4];
        int n = 0;
        for (int y = 0; y < image.getHeight(); y++) {
            for (int x = 0; x < image.getWidth(); ) {
                int color = image.getRGB(x, y), from = x;
                do x++; while (x < image.getWidth() && image.getRGB(x, y) == color);
                if (color >>> 24 < 8) continue; // you can see through here
                pieces[n++] = from;
                pieces[n++] = y;
                pieces[n++] = x - from;
                pieces[n++] = color;
            }
        }
        return new Pixels(Arrays.copyOf(pieces, n));
    }

    /** One of our own pictures: "icon/home" or "pencil". */
    static Pixels of(String name) {
        return READY.computeIfAbsent(name, n -> {
            try (InputStream in = Pixels.class.getResourceAsStream("/assets/mcprofile/textures/gui/" + n + ".png")) {
                if (in != null) return of(ImageIO.read(in));
            } catch (Exception e) {
                McProfile.LOGGER.warn("Can't read the picture {}", n, e);
            }
            return EMPTY;
        });
    }

    void draw(GuiGraphicsExtractor g, int x, int y, int scale) {
        for (int i = 0; i < this.pieces.length; i += 4) {
            int px = x + this.pieces[i] * scale, py = y + this.pieces[i + 1] * scale;
            g.fill(px, py, px + this.pieces[i + 2] * scale, py + scale, this.pieces[i + 3]);
        }
    }

    /** Twice as fine as the other things in the menu. */
    void drawHalf(GuiGraphicsExtractor g, int x, int y) {
        g.pose().pushMatrix();
        g.pose().translate(x, y);
        g.pose().scale(0.5F, 0.5F);
        this.draw(g, 0, 0, 1);
        g.pose().popMatrix();
    }
}
