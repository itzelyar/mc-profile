package com.mcprofile.v264;

import com.mcprofile.ProfileScreen;
import com.mcprofile.Version;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.textures.AddressMode;
import com.mojang.renderpearl.api.textures.FilterMode;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.texture.ExternalTextureProvider;
import net.minecraft.client.renderer.texture.TextureManager;
import net.minecraft.client.renderer.texture.TextureResources;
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

    @Override
    public Picture picture(Identifier id, int size, int[] colors) {
        TextureManager textures = Minecraft.getInstance().getTextureManager();
        TextureResources texture;
        try (NativeImage image = new NativeImage(size, size, false)) {
            for (int i = 0; i < colors.length; i++) image.setPixel(i % size, i / size, colors[i]);
            texture = TextureResources.from2dImage(id::toString, image, RenderSystem.getSamplerCache().getSampler(AddressMode.CLAMP_TO_EDGE, AddressMode.CLAMP_TO_EDGE, FilterMode.NEAREST, FilterMode.NEAREST, false));
        }
        textures.registerProvider(id, new ExternalTextureProvider(texture));
        return new Picture() {
            @Override
            public void draw(GuiGraphicsExtractor g, int x, int y, int big) { g.blit(id, x, y, x + big, y + big, 0.0F, 1.0F, 0.0F, 1.0F); }

            @Override
            public void close() {
                textures.release(id);
                texture.close();
            }
        };
    }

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
