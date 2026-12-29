package com.mcprofile;

import net.minecraft.client.Minecraft;

import javax.imageio.ImageIO;
import java.awt.Graphics2D;
import java.awt.Image;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

/** The pictures of the mods, made small. */
final class ModIcons {
    /** Drawn half as big, so 13 in the menu. */
    private static final int SIZE = 26;
    private static final Map<String, Pixels> READY = new HashMap<>();

    private ModIcons() {}

    /** The picture of this mod, or null when it has none or isn't loaded yet. */
    static Pixels of(String mod) {
        if (READY.containsKey(mod)) return READY.get(mod);
        READY.put(mod, null);
        byte[] data = Mods.icon(mod);
        if (data != null) CompletableFuture.supplyAsync(() -> small(data)).thenAccept(picture -> { if (picture != null) Minecraft.getInstance().execute(() -> READY.put(mod, picture)); });
        return null;
    }

    private static Pixels small(byte[] data) {
        try {
            BufferedImage image = ImageIO.read(new ByteArrayInputStream(data));
            if (image == null) return null;
            BufferedImage small = new BufferedImage(SIZE, SIZE, BufferedImage.TYPE_INT_ARGB);
            Graphics2D g = small.createGraphics();
            g.drawImage(image.getScaledInstance(SIZE, SIZE, image.getWidth() < SIZE ? Image.SCALE_REPLICATE : Image.SCALE_AREA_AVERAGING), 0, 0, null);
            g.dispose();
            return Pixels.of(small);
        } catch (Exception e) {
            McProfile.LOGGER.debug("Can't read a picture", e);
            return null;
        }
    }
}
