package com.mcprofile;

import net.fabricmc.fabric.api.client.screen.v1.ScreenKeyboardEvents;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.network.chat.Component;

/** The button with the name of your profile at the top right of the title screen and the pause menu. */
final class MenuButton {
    private MenuButton() {}

    static void add(Minecraft mc, Screen screen, int width, int height) {
        if (!(screen instanceof TitleScreen) && !(screen instanceof PauseScreen pause && pause.showsPauseMenu())) return;
        if (!Store.ready() || !Store.data.menuButton) return;
        String name = Ui.cut(mc.font, Store.active().name, 100);
        int w = mc.font.width(name) + 32;
        Button button = Button.builder(Component.literal("    " + name), b -> mc.gui.setScreen(McProfile.version.menu(screen))).bounds(width - w - 4, 4, w, 20)
                .tooltip(Tooltip.create(Component.translatable("gui.mcprofile.menu_button"))).build();
        Screens.getWidgets(screen).add(button);
        McProfile.version.onTop(screen, g -> {
            Ui.icon(g, Store.active().icon, button.getX() + 5, button.getY() + 2, 16);
            if (Switcher.changingMods()) Ui.bar(g, button.getX() + 1, button.getY() + 21, w - 2, 2, Mods.progress(), Icons.color(Store.active().icon));
        });
        ScreenKeyboardEvents.afterKeyPress(screen).register((s, event) -> {
            if (McProfile.openKey.matches(event) && mc.gui.screen() == s) mc.gui.setScreen(McProfile.version.menu(s));
        });
    }
}
