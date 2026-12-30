package com.mcprofile.v262;

import com.mcprofile.ProfileScreen;
import com.mcprofile.Version;
import com.mojang.blaze3d.platform.NativeImage;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.renderer.texture.TextureManager;
import net.minecraft.resources.Identifier;

import java.util.function.Consumer;

/** Minecraft 26.2 and 26.3. */
public final class Game262 implements Version {
    @Override
    public ProfileScreen menu(Screen parent) { return new Menu(parent); }

    @Override
    public void hud(Identifier id, Consumer<GuiGraphicsExtractor> drawer) { HudElementRegistry.addLast(id, (g, delta) -> drawer.accept(g)); }

    @Override
    public void onTop(Screen screen, Consumer<GuiGraphicsExtractor> drawer) { ScreenEvents.afterExtract(screen).register((s, g, mouseX, mouseY, delta) -> drawer.accept(g)); }

    @Override
    public Picture picture(Identifier id, int size, int[] colors) {
        NativeImage image = new NativeImage(size, size, false);
        for (int i = 0; i < colors.length; i++) image.setPixel(i % size, i / size, colors[i]);
        TextureManager textures = Minecraft.getInstance().getTextureManager();
        textures.register(id, new DynamicTexture(id::toString, image));
        return new Picture() {
            @Override
            public void draw(GuiGraphicsExtractor g, int x, int y, int big) { g.blit(id, x, y, x + big, y + big, 0.0F, 1.0F, 0.0F, 1.0F); }

            @Override
            public void close() { textures.release(id); }
        };
    }

    private static final class Menu extends ProfileScreen {
        private Menu(Screen parent) { super(parent); }

        @Override
        public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
            if (this.hasBackground()) super.extractBackground(g, mouseX, mouseY, partialTick);
        }

        @Override
        public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
            this.draw(g, mouseX, mouseY);
            super.extractRenderState(g, mouseX, mouseY, partialTick);
        }
    }
}
