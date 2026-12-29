package com.mcprofile.v264;

import com.mcprofile.ProfileScreen;
import com.mcprofile.Version;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.resources.Identifier;

import java.util.function.Consumer;

/** Minecraft 26.4. The place of the mouse is in the graphics there. */
public final class Game264 implements Version {
    @Override
    public ProfileScreen menu(Screen parent) { return new Menu(parent); }

    @Override
    public void hud(Identifier id, Consumer<GuiGraphicsExtractor> drawer) { HudElementRegistry.addLast(id, g -> drawer.accept(g)); }

    @Override
    public void onTop(Screen screen, Consumer<GuiGraphicsExtractor> drawer) { ScreenEvents.afterExtract(screen).register((s, g) -> drawer.accept(g)); }

    private static final class Menu extends ProfileScreen {
        private Menu(Screen parent) { super(parent); }

        @Override
        public void extractBackground(GuiGraphicsExtractor g) {
            if (this.hasBackground()) super.extractBackground(g);
        }

        @Override
        public void extractRenderState(GuiGraphicsExtractor g) {
            this.draw(g, g.mouseX(), g.mouseY());
            super.extractRenderState(g);
        }
    }
}
