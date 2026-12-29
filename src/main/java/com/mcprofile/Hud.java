package com.mcprofile;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.resources.language.I18n;

/** The small box at the top while you play: which profile you use now, and how far the mods are. */
final class Hud {
    private static Profile shown;
    private static long until;

    private Hud() {}

    static void profile(Profile p) {
        shown = p;
        until = System.currentTimeMillis() + (Switcher.problems.isEmpty() && Switcher.needWorld.isEmpty() ? 2500 : 5000);
    }

    private static String stayed(int mods) {
        String key = McProfile.openKey.getTranslatedKeyMessage().getString();
        return mods == 1 ? I18n.get("gui.mcprofile.hud_one_stayed", key) : I18n.get("gui.mcprofile.hud_stayed", mods, key);
    }

    static void draw(GuiGraphicsExtractor g) {
        Minecraft mc = Minecraft.getInstance();
        boolean working = Switcher.changingMods();
        if (mc.gui.screen() instanceof ProfileScreen || !working && System.currentTimeMillis() > until) return;
        Profile p = working ? Store.active() : shown;
        if (p == null) return;
        Font font = mc.font;
        String small = working ? I18n.get("gui.mcprofile.mods_change") : Switcher.problems.isEmpty() && Switcher.needWorld.isEmpty() || Switcher.busy() ? "" : stayed(Switcher.problems.size() + Switcher.needWorld.size());
        int w = Math.min(g.guiWidth() - 8, Math.max(font.width(p.name), font.width(small)) + 38), h = small.isEmpty() ? 24 : 28, x = (g.guiWidth() - w) / 2, y = 6;
        Ui.box(g, x, y, w, h, 0xC0101318);
        Ui.icon(g, p.icon, x + 5, y + (h - 16) / 2, 16);
        Ui.text(g, font, p.name, x + 27, y + (small.isEmpty() ? 8 : 5), w - 32, Icons.color(p.icon));
        if (!small.isEmpty()) Ui.text(g, font, small, x + 27, y + 16, w - 32, Ui.GREY);
        if (working) Ui.bar(g, x + 2, y + h, w - 4, 2, Mods.progress(), Icons.color(p.icon));
    }
}
