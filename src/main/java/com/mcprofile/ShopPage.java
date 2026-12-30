package com.mcprofile;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.ConfirmLinkScreen;

import java.net.URI;
import java.util.ArrayList;
import java.util.List;

import static com.mcprofile.ProfileScreen.tr;

/** The page where you get new mods, and the question before one comes into the game. */
final class ShopPage {
    private static final int ROW = 32, PICTURE = 24;

    private final ProfileScreen screen;
    private final Font font = Minecraft.getInstance().font;
    private Shop.Warning warning;
    private long looked, warnedAt, pointedSince;
    private String pointed = "";

    ShopPage(ProfileScreen screen) { this.screen = screen; }

    /** Something has to happen before you can search. */
    boolean closed() { return Mods.state() == Mods.State.NONE || Mods.state() == Mods.State.STARTING || Mods.state() == Mods.State.BROKEN || Shop.tooOld() || Mods.needsPrompt() || this.warning != null; }

    /** You open the page. */
    void open() {
        this.looked = 0;
        this.look();
        if (Mods.needsPrompt()) Mods.showPrompt();
    }

    private void look() {
        long time = System.currentTimeMillis();
        if (time - this.looked < 500) return;
        this.looked = time;
        boolean before = this.warning != null;
        this.warning = Mods.state() == Mods.State.NONE || Mods.needsPrompt() ? null : Shop.warning();
        if (this.warning != null && !before) this.warnedAt = time;
    }

    /** Draws the page and gives back how far it is scrolled. */
    double draw(GuiGraphicsExtractor g, Profile profile, int x, int y, int w, int h, double scroll) {
        this.look();
        Ui.box(g, x, y, w, h, Ui.PANEL);
        Mods.State state = Mods.state();
        String why = state == Mods.State.STARTING ? tr("hotwire_starts") : Shop.tooOld() || Mods.wrongHotwire() ? tr("hotwire_old") : state == Mods.State.BROKEN || state == Mods.State.NONE ? tr("hotwire_broken") : "";
        if (Shop.tooOld() || Mods.wrongHotwire()) return this.empty(g, why, x, y, w, tr("get_it"), () -> ConfirmLinkScreen.confirmLinkNow(this.screen, URI.create(Mods.LINK)));
        if (!why.isEmpty()) return this.empty(g, why, x, y, w, null, null);
        if (Mods.needsPrompt()) return this.empty(g, tr("shop_prompt"), x, y, w, tr("read_it"), Mods::showPrompt);
        if (this.warning != null) return this.warning(g, x, y, w, h, scroll);
        List<Shop.Item> items = Shop.items;
        if (items.isEmpty()) {
            if (Shop.failed()) return this.empty(g, tr("shop_offline"), x, y, w, tr("again"), Shop::searchAgain);
            return this.empty(g, tr(Shop.loading() ? "shop_loading" : "shop_nothing"), x, y, w, null, null);
        }
        double most = Math.max(0, items.size() * ROW + 2 - h);
        scroll = Math.clamp(scroll, 0.0, most);
        if (scroll > most - ROW * 3) Shop.more();
        g.enableScissor(x, y, x + w, y + h);
        for (int i = 0; i < items.size(); i++) {
            int ry = y + 2 + i * ROW - (int) scroll;
            if (ry + ROW > y && ry < y + h) this.row(g, items.get(i), profile, x + 2, ry, w - 7, Math.max(y, ry), Math.min(y + h, ry + ROW - 2));
        }
        g.disableScissor();
        Ui.scroll(g, x + w - 4, y + 2, h - 4, h, items.size() * ROW + 2, scroll);
        return scroll;
    }

    private double empty(GuiGraphicsExtractor g, String text, int x, int y, int w, String button, Runnable action) {
        int ty = y + 8;
        for (String line : Ui.wrap(this.font, text, w - 16)) {
            Ui.text(g, this.font, line, x + 8, ty, w - 16, Ui.GREY);
            ty += 11;
        }
        if (button != null) this.screen.button(g, button, x + 8 + this.font.width(button) + 14, ty + 4, Ui.YELLOW, action);
        return 0.0;
    }

    /** What Hotwire wants you to know before the first download. */
    private double warning(GuiGraphicsExtractor g, int x, int y, int w, int h, double scroll) {
        List<String> lines = new ArrayList<>();
        for (String part : this.warning.lines()) {
            if (!lines.isEmpty()) lines.add("");
            lines.addAll(Ui.wrap(this.font, part, w - 20));
        }
        int high = 18;
        for (String line : lines) high += line.isEmpty() ? 4 : 10;
        scroll = Math.clamp(scroll, 0.0, Math.max(0, high + 4 - h));
        g.enableScissor(x, y, x + w, y + h);
        int ty = y + 6 - (int) scroll;
        g.text(this.font, this.warning.title(), x + 8, ty, Ui.YELLOW, true);
        ty += 13;
        for (String line : lines) {
            if (!line.isEmpty()) g.text(this.font, line, x + 8, ty, Ui.WHITE, true);
            ty += line.isEmpty() ? 4 : 10;
        }
        g.disableScissor();
        Ui.scroll(g, x + w - 4, y + 2, h - 4, h, high + 4, scroll);
        return scroll;
    }

    /** The button under the warning. Hotwire wants that you have a few seconds to read. Returns how wide it is, or 0. */
    int foot(GuiGraphicsExtractor g, int right, int y) {
        if (this.warning == null || this.closedForOther()) return 0;
        long left = this.warning.seconds() - (System.currentTimeMillis() - this.warnedAt) / 1000;
        Shop.Warning warning = this.warning;
        return this.screen.button(g, left > 0 ? warning.accept() + " (" + left + ")" : warning.accept(), right, y, left > 0 ? Ui.DARK : Ui.YELLOW, () -> {
            if (left > 0) return;
            warning.read().run();
            this.looked = 0;
            this.look();
        });
    }

    private boolean closedForOther() { return Mods.needsPrompt() || Shop.tooOld() || Mods.state() == Mods.State.STARTING || Mods.state() == Mods.State.BROKEN; }

    /** The text at the bottom. */
    String hint(Profile profile) {
        Shop.Job job = Shop.working();
        if (job != null) return tr(job.step == Shop.Step.LOADS ? "shop_loads" : "shop_adds", job.item.name());
        return this.warning != null ? tr("shop_read") : this.closed() ? "" : tr("hint_shop", profile.name);
    }

    private void row(GuiGraphicsExtractor g, Shop.Item item, Profile profile, int x, int y, int w, int from, int to) {
        boolean over = this.screen.over(x, from, w, to - from);
        Ui.box(g, x, y, w, ROW - 2, over ? Ui.HOVER : Ui.CARD);
        this.picture(g, item, x + 4, y + 3);
        Shop.Job job = Shop.job(item);
        int right = x + w - 6;
        if (job != null && job.step != Shop.Step.ASKS) {
            if (job.step != Shop.Step.ADDS) {
                this.screen.sign(g, "close", right - 18, y + 6, tr("stop"), () -> Shop.cancel(job));
                right -= 22;
            }
            Ui.bar(g, right - 60, y + 19, 60, 3, job.progress(), Icons.color(profile.icon));
            Ui.text(g, this.font, tr(job.step == Shop.Step.WAITS ? "shop_waits" : job.step == Shop.Step.LOADS ? "shop_loading_one" : "shop_adding_one"), right - 60, y + 8, 60, Ui.GREY);
            right -= 66;
        } else if (item.here() || item.comes()) {
            String text = tr(item.comes() ? "shop_comes" : "shop_here");
            g.text(this.font, text, right - this.font.width(text), y + 11, item.comes() ? Ui.YELLOW : Ui.GREEN, true);
            right -= this.font.width(text) + 6;
        } else right -= this.screen.button(g, tr("get"), right, y + 7, Icons.color(profile.icon), () -> Shop.get(item, profile)) + 4;
        if (over && job == null) {
            this.screen.sign(g, "link", right - 18, y + 6, tr("shop_page"), () -> ConfirmLinkScreen.confirmLinkNow(this.screen, URI.create("https://modrinth.com/mod/" + item.slug())));
            right -= 22;
        }
        int left = x + 33, room = right - left - 4;
        String by = tr("shop_by", item.author()) + "  ", number = Shop.number(item.downloads()), more = by + tr("shop_downloads", number);
        String name = Ui.cut(this.font, item.name(), room);
        g.text(this.font, name, left, y + 6, Ui.WHITE, true);
        int used = this.font.width(name) + 6;
        if (room - used > 40) Ui.text(g, this.font, this.font.width(more) <= room - used ? more : by + number, left + used, y + 6, room - used, Ui.DARK);
        Ui.text(g, this.font, item.text(), left, y + 17, room, Ui.GREY);
        if (!over) return;
        long time = System.currentTimeMillis();
        if (!item.id().equals(this.pointed)) {
            this.pointed = item.id();
            this.pointedSince = time;
        }
        if (time - this.pointedSince > 600 && this.screen.over(x, from, right - x, to - from) && this.font.width(item.text()) > room) this.screen.tooltip(g, item.text());
    }

    /** The picture of the mod, or its first letter. */
    private void picture(GuiGraphicsExtractor g, Shop.Item item, int x, int y) {
        Version.Picture picture = Pictures.ofLink(item.icon(), PICTURE);
        if (picture != null) {
            picture.draw(g, x, y, PICTURE);
            return;
        }
        int[] colors = {0xFF8A4B52, 0xFF4B6E8A, 0xFF4E7D55, 0xFF7D6A45, 0xFF6A5490, 0xFF3F7D7A};
        Ui.box(g, x, y, PICTURE, PICTURE, colors[Math.floorMod(item.id().hashCode(), colors.length)]);
        String letter = item.name().isEmpty() ? "?" : item.name().substring(0, 1).toUpperCase(java.util.Locale.ROOT);
        g.pose().pushMatrix();
        g.pose().translate(x + 12 - this.font.width(letter) + 1, y + 5);
        g.pose().scale(2.0F, 2.0F);
        g.text(this.font, letter, 0, 0, 0xFFFFFFFF, true);
        g.pose().popMatrix();
    }

    // ------------------------------------------------------------------ the question

    /** The mod is downloaded. Should it really come into the game? Nothing behind this box can be clicked. */
    void question(GuiGraphicsExtractor g, int x, int y, int w, int h) {
        Shop.Job job = Shop.asking();
        if (job == null) return;
        Shop.Offer offer = job.offer;
        Minecraft mc = Minecraft.getInstance();
        boolean start = offer.needsStart(), reopens = offer.reopens() && !start && mc.level != null, server = mc.level != null && !mc.hasSingleplayerServer();
        List<String> texts = new ArrayList<>();
        if (!job.brings().isEmpty()) texts.add(tr("add_brings", String.join(", ", job.brings())));
        if (start) texts.add(tr("add_start"));
        else if (reopens) texts.add(tr(server ? "add_server" : "add_world"));
        texts.add(tr(Store.data.profiles.size() == 1 ? "add_on_only" : start ? "add_on_all" : "add_on", job.profile.name));
        int bw = Math.min(250, w - 20), bh = 66;
        List<List<String>> parts = texts.stream().map(text -> Ui.wrap(this.font, text, bw - 20)).toList();
        for (List<String> part : parts) bh += part.size() * 10 + 4;
        int bx = x + (w - bw) / 2, by = Math.max(y + 2, y + (h - bh) / 2), color = Icons.color(job.profile.icon);
        Ui.box(g, x, y, w, h, 0xB0080A0D);
        this.screen.spot(x, y, w, h, null);
        Ui.box(g, bx, by, bw, bh, 0xFF1B2027);
        Ui.frame(g, bx, by, bw, bh, color);
        this.picture(g, job.item, bx + 9, by + 9);
        Ui.text(g, this.font, tr("add", job.item.name()), bx + 41, by + 12, bw - 50, Ui.WHITE);
        Ui.text(g, this.font, tr("shop_by", job.item.author()), bx + 41, by + 23, bw - 50, Ui.GREY);
        int ty = by + 40;
        for (List<String> part : parts) {
            for (String line : part) {
                g.text(this.font, line, bx + 10, ty, Ui.GREY, true);
                ty += 10;
            }
            ty += 4;
        }
        int right = bx + bw - 9, line = by + bh - 24;
        right -= this.screen.button(g, tr(start ? "add_next" : "add_yes"), right, line, color, () -> answer(job, () -> Shop.accept(job, false))) + 5;
        if (reopens && offer.canWait()) right -= this.screen.button(g, tr("add_next"), right, line, Ui.GREY, () -> answer(job, () -> Shop.accept(job, true))) + 5;
        this.screen.button(g, tr("no"), right, line, Ui.GREY, () -> answer(job, () -> Shop.cancel(job)));
    }

    static void answer(Shop.Job job, Runnable answer) { if (job.canAnswer()) answer.run(); }
}
