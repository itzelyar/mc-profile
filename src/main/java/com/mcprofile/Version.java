package com.mcprofile;

import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.SemanticVersion;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.resources.Identifier;

import java.util.function.Consumer;

/** The few things that are not the same in all versions of the game. */
public interface Version {
    ProfileScreen menu(Screen parent);

    /** Draws something on the screen while you play. */
    void hud(Identifier id, Consumer<GuiGraphicsExtractor> drawer);

    /** Draws something on top of one of the game's menus. */
    void onTop(Screen screen, Consumer<GuiGraphicsExtractor> drawer);

    /** Gives a square picture to the graphics card. Only call this on the main thread of the game. */
    Picture picture(Identifier id, int size, int[] colors);

    interface Picture {
        void draw(GuiGraphicsExtractor g, int x, int y, int size);

        void close();
    }

    static Version find() {
        var minecraft = FabricLoader.getInstance().getModContainer("minecraft").orElseThrow().getMetadata().getVersion();
        boolean isNew = minecraft instanceof SemanticVersion v && (v.getVersionComponent(0) > 26 || v.getVersionComponent(0) == 26 && v.getVersionComponent(1) >= 4);
        try {
            return (Version) Class.forName("com.mcprofile." + (isNew ? "v264.Game264" : "v262.Game262")).getDeclaredConstructor().newInstance();
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("MC Profile doesn't know Minecraft " + minecraft.getFriendlyString(), e);
        }
    }
}
