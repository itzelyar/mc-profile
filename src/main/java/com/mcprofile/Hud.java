package com.mcprofile;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.resources.language.I18n;

/** The small box at the top while you play: which profile you use now, and how far the mods are. */
final class Hud {
    private static Profile shown;
    private static long until, sayUntil;
    private static String title = "", text = "";

    private Hud() {}

    static void profile(Profile p) {
        shown = p;
        until = System.currentTimeMillis() + (Switcher.problems.isEmpty() && Switcher.needWorld.isEmpty() ? 2500 : 5000);
    }

    /** Tells you something while the menu is closed. */
    static void say(String what, String more) {
        title = what;
        text = more;
        sayUntil = System.currentTimeMillis() + 6000;
    }

    /** You have seen it: the menu is open. */
    static void quiet() { sayUntil = 0; }

    private static String stayed(int mods) {
        String key = McProfile.openKey.getTranslatedKeyMessage().getString();
        return mods == 1 ? I18n.get("gui.mcprofile.hud_one_stayed", key) : I18n.get("gui.mcprofile.hud_stayed", mods, key);
    }

    static void draw(GuiGraphicsExtractor g) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.gui.screen() instanceof ProfileScreen) return;
        Shop.Job job = Shop.working();
        long time = System.currentTimeMillis();
        if (Switcher.changingMods()) box(g, Store.active(), Store.active().name, I18n.get("gui.mcprofile.mods_change"), Mods.progress());
        else if (time < sayUntil) box(g, Store.active(), title, text, -1.0);
        else if (job != null) box(g, job.profile, job.item.name(), I18n.get(job.step == Shop.Step.LOADS ? "gui.mcprofile.shop_loading_one" : "gui.mcprofile.shop_adding_one"), job.progress());
        else if (time < until && shown != null) box(g, shown, shown.name, Switcher.problems.isEmpty() && Switcher.needWorld.isEmpty() || Switcher.busy() ? "" : stayed(Switcher.problems.size() + Switcher.needWorld.size()), -1.0);
    }

    /** @param progress from 0 to 1, or less than 0 for no bar */
    private static void box(GuiGraphicsExtractor g, Profile p, String title, String small, double progress) {
        Font font = Minecraft.getInstance().font;
        int w = Math.min(g.guiWidth() - 8, Math.max(font.width(title), font.width(small)) + 38), h = small.isEmpty() ? 24 : 28, x = (g.guiWidth() - w) / 2, y = 6;
        Ui.box(g, x, y, w, h, 0xC0101318);
        Ui.icon(g, p.icon, x + 5, y + (h - 16) / 2, 16);
        Ui.text(g, font, title, x + 27, y + (small.isEmpty() ? 8 : 5), w - 32, Icons.color(p.icon));
        if (!small.isEmpty()) Ui.text(g, font, small, x + 27, y + 16, w - 32, Ui.GREY);
        if (progress >= 0.0) Ui.bar(g, x + 2, y + h, w - 4, 2, progress, Icons.color(p.icon));
    }
}
