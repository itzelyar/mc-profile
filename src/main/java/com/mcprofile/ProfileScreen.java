package com.mcprofile;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Options;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.ConfirmLinkScreen;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.options.OptionsScreen;
import net.minecraft.client.gui.screens.options.controls.KeyBindsScreen;
import net.minecraft.client.gui.screens.packs.PackSelectionScreen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.Component;

import java.net.URI;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The menu: all profiles as cards, and pages to change one of them.
 * Everything that can be clicked is collected while it is drawn, so a button is always exactly where you see it.
 */
public abstract class ProfileScreen extends Screen {
    private enum Page { HOME, EDIT, MODS, GET, ICONS, NEW }

    private record Spot(int x, int y, int w, int h, Runnable action) {
        boolean has(double mx, double my) { return mx >= this.x && mx < this.x + this.w && my >= this.y && my < this.y + this.h; }
    }

    private static final int WIDTH = 336, HEIGHT = 214, GAP = 4, TOP = 26, BOTTOM = 24, CARD = 46, PART = 34, MOD = 18, PICTURE = 13;

    /** The number of the left mouse button. It is not the same in all versions of the game, but its name is. */
    private static final int LEFT = InputConstants.getKey("key.mouse.left").getValue();

    private static ProfileScreen open;

    private final Screen parent;
    private final List<Spot> spots = new ArrayList<>();
    private final ShopPage shop;
    /** A question is in front of the page. */
    private boolean covered;
    private Page page = Page.HOME;
    /** The profile on the pages EDIT, MODS and ICONS. */
    private Profile shown;
    private EditBox name, search;
    private double scroll;
    private String message = "";
    private long messageUntil;
    private String clicked = "";
    private long clickedAt, lastClick, typedAt;
    private int left, top, wide, high, mouseX, mouseY, ticks;

    /** The game's settings as they are now, to compare them with the profiles. */
    private Map<String, String> now = Map.of();
    private final Map<Profile, Words.Differences> differences = new HashMap<>();
    private List<Mods.Info> mods = List.of();
    /** Mods that come at the next start of the game: id and name. */
    private Map<String, String> coming = Map.of();
    /** How many mods are not like the profile wants them, for example after a crash. */
    private int notLike;

    protected ProfileScreen(Screen parent) {
        super(Component.translatable("gui.mcprofile.title"));
        this.parent = parent;
        this.shop = new ShopPage(this);
    }

    @Override
    protected void init() {
        open = this;
        Hud.quiet();
        this.wide = Math.min(WIDTH, this.width - 8);
        this.high = Math.min(HEIGHT, this.height - 8);
        this.left = (this.width - this.wide) / 2;
        this.top = (this.height - this.high) / 2;
        String typed = this.search == null ? "" : this.search.getValue();
        this.name = this.field(this.left + 49, this.wide - 108, 24, "name");
        this.search = this.field(this.left + this.wide - 108, 82, 30, "search");
        this.search.setValue(typed);
        this.search.setResponder(text -> {
            this.scroll = 0.0;
            this.typedAt = System.currentTimeMillis();
        });
        if (this.shown != null && !Store.data.profiles.contains(this.shown)) this.go(Page.HOME, null);
        else if (Shop.asking() != null && this.page != Page.GET) this.go(Page.GET, Shop.asking().profile); // a mod waits for your answer
        else this.go(this.page, this.shown);
        this.look();
    }

    private EditBox field(int x, int w, int length, String hint) {
        Component text = Component.translatable("gui.mcprofile." + hint);
        EditBox box = new EditBox(this.font, x, this.top + 9, w, 12, text);
        box.setBordered(false);
        box.setMaxLength(length);
        box.setHint(text.copy().withStyle(ChatFormatting.GRAY));
        return this.addRenderableWidget(box);
    }

    @Override
    public void removed() {
        open = null;
        Store.save();
        super.removed();
    }

    @Override
    public void onClose() { this.minecraft.gui.setScreen(this.parent); }

    /** The game goes on, because you often do this while you play. But it stays paused when it was, and while you look for mods. */
    @Override
    public boolean isPauseScreen() { return this.parent instanceof PauseScreen || this.page == Page.GET; }

    static boolean isOpen() { return open != null; }

    /** Writes something into the line at the bottom, if the menu is open. */
    static void tell(String text) { if (open != null) open.say(text); }

    static String tr(String key, Object... values) { return I18n.get("gui.mcprofile." + key, values); }

    private void say(String text) {
        this.message = text;
        this.messageUntil = System.currentTimeMillis() + 4000;
    }

    /** Something is different now: mods, or the whole profile. */
    static void changed(boolean arrived) {
        if (open == null) return;
        open.look();
        if (arrived && Switcher.problems.isEmpty() && Switcher.needWorld.isEmpty()) open.say(tr("on", Store.active().name));
    }

    /** Compares all profiles with the game as it is now. */
    private void look() {
        if (!Switcher.busy()) {
            Mods.forget();
            Mods.capture(Store.active());
        }
        this.now = GameOptions.read();
        this.differences.clear();
        this.mods = Mods.list();
        this.coming = Mods.coming();
        Mods.Change change = Mods.change(Store.active(), Switcher.needWorld);
        this.notLike = change.off().size() + change.on().size();
    }

    private Words.Differences differences(Profile p) { return this.differences.computeIfAbsent(p, x -> Words.differences(x, this.now)); }

    private void go(Page to, Profile which) {
        boolean other = to != this.page || which != this.shown;
        if (other) {
            this.scroll = 0.0;
            this.messageUntil = 0;
            if (this.page != Page.MODS && this.page != Page.GET) this.search.setValue("");
        }
        this.page = to;
        this.shown = which;
        this.setFocused(null);
        if (to == Page.GET) {
            if (other) this.shop.open();
            if (!this.shop.closed()) Shop.search(this.search.getValue().strip());
        }
        this.name.setResponder(text -> { });
        this.name.setValue(which == null ? "" : which.name);
        this.name.moveCursorToStart(false);
        this.name.setResponder(text -> { if (this.shown != null && !text.isBlank()) this.shown.name = text.strip(); });
        this.name.setVisible(to == Page.EDIT);
        this.search.setVisible(to == Page.MODS && Mods.state() != Mods.State.NONE || to == Page.GET && !this.shop.closed());
        if (to == Page.GET && this.search.isVisible()) this.setFocused(this.search);
    }

    private void back() {
        switch (this.page) {
            case HOME -> this.onClose();
            case EDIT, NEW -> this.go(Page.HOME, null);
            case MODS, GET, ICONS -> this.go(Page.EDIT, this.shown);
        }
    }

    @Override
    public void tick() {
        super.tick();
        if (this.page == Page.GET) {
            boolean usable = !this.shop.closed();
            if (usable != this.search.isVisible()) this.go(Page.GET, this.shown);
            else if (usable && System.currentTimeMillis() - this.typedAt > 350) Shop.search(this.search.getValue().strip());
        }
        if (this.page != Page.MODS) return;
        if (++this.ticks % 10 == 0) {
            this.mods = Mods.list();
            this.coming = Mods.coming();
        }
        if (Switcher.busy()) return;
        int asked = 0;
        for (Mods.Info mod : this.mods) { // a few at a time, so that the game doesn't stop for a moment
            if (Mods.known(mod) != null) continue;
            Mods.look(mod);
            if (++asked == 3) return;
        }
    }

    // ------------------------------------------------------------------ what the buttons do

    private void use(Profile p) {
        if (p == Store.active() && !Switcher.busy()) {
            this.go(Page.EDIT, p);
            return;
        }
        Switcher.use(p);
        if (this.page == Page.HOME && this.minecraft.level != null) this.onClose(); // back to the game at once, the box at the top shows the rest
        else this.look();
    }

    private void create(Templates template) {
        Profile from = Store.active();
        if (!Switcher.busy()) Switcher.remember(from);
        Profile p = template.make(from, Store.freeName(template == Templates.COPY ? tr("new_name") : I18n.get(template.key())));
        Store.data.profiles.add(p);
        Store.save();
        this.go(Page.EDIT, p);
        this.setFocused(this.name); // you can write the name at once
        this.name.moveCursorToEnd(false);
        this.name.setHighlightPos(0);
        this.say(tr("made"));
    }

    private void copy(Profile p) {
        if (p == Store.active() && !Switcher.busy()) Switcher.remember(p);
        Profile copy = p.copy(Store.freeName(p.name), p.icon);
        Store.data.profiles.add(Store.data.profiles.indexOf(p) + 1, copy);
        Store.save();
        this.go(Page.EDIT, copy);
        this.say(tr("made"));
    }

    private void delete(Profile p) {
        if (p == Store.active() || p == Switcher.waiting()) {
            this.say(tr("delete_active"));
            return;
        }
        long time = System.currentTimeMillis();
        boolean second = this.clicked.equals(p.id) && time - this.clickedAt < 3000;
        this.clicked = second ? "" : p.id;
        this.clickedAt = time;
        if (!second) {
            this.say(tr("delete_sure"));
            return;
        }
        Store.data.profiles.remove(p);
        Store.save();
        this.go(Page.HOME, null);
        this.say(tr("deleted", p.name));
    }

    /** Turns one part of a profile on or off. */
    private void part(Runnable flip) {
        flip.run();
        if (this.shown == Store.active() && !Switcher.busy()) Switcher.remember(this.shown); // the part that is on now gets what is in the game
        Store.save();
        this.differences.clear();
    }

    /** Opens one of the game's own menus. What you change there belongs to the profile that you use. */
    private void change(java.util.function.Supplier<Screen> screen) {
        if (this.shown != Store.active()) this.say(tr("use_first"));
        else if (Switcher.busy()) this.say(tr("wait"));
        else this.minecraft.gui.setScreen(screen.get());
    }

    /** The game's settings menu. In some versions of the game it also wants to know if you are in a world. */
    private Screen settings() {
        try {
            for (var c : OptionsScreen.class.getConstructors()) {
                Class<?>[] types = c.getParameterTypes();
                if (types.length < 2 || types[0] != Screen.class || types[1] != Options.class) continue;
                if (types.length == 2) return (Screen) c.newInstance(this, this.minecraft.options);
                if (types.length == 3 && types[2] == boolean.class) return (Screen) c.newInstance(this, this.minecraft.options, this.minecraft.level != null);
            }
        } catch (ReflectiveOperationException e) {
            McProfile.LOGGER.warn("Can't open the settings", e);
        }
        this.say(tr("open_yourself"));
        return this;
    }

    private Screen packs() {
        return new PackSelectionScreen(this.minecraft.getResourcePackRepository(), repository -> {
            this.minecraft.options.updateResourcePacks(repository);
            this.minecraft.gui.setScreen(this);
        }, this.minecraft.getResourcePackDirectory(), Component.translatable("resourcePack.title"));
    }

    private boolean isOn(Mods.Info mod) { return this.shown.modsOn.getOrDefault(mod.id(), mod.on()); }

    /** Mods that need each other go on and off together. */
    private void flip(Mods.Info mod) {
        boolean on = !this.isOn(mod);
        if (on != mod.on() && !mod.offNext()) {
            Mods.Look look = Mods.look(mod);
            if (!look.possible() && !look.later()) {
                this.say(look.text());
                return;
            }
        }
        List<String> all = new ArrayList<>(List.of(mod.id()));
        for (Mods.Info other : this.mods) {
            if (other == mod || this.isOn(other) == on) continue;
            if (on ? Mods.needing(other.id()).contains(mod.id()) : Mods.needing(mod.id()).contains(other.id())) all.add(other.id());
        }
        for (String id : all) this.shown.modsOn.put(id, on);
        this.shown.mods = true;
        Store.save();
        this.differences.clear();
        if (all.size() > 1) this.say(tr(on ? "with_others_on" : "with_others_off", String.join(", ", all.stream().skip(1).map(Mods::name).toList())));
        if (this.shown == Store.active()) Switcher.modClicked(all);
    }

    // ------------------------------------------------------------------ input

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (event.button() == LEFT) {
            long time = System.currentTimeMillis();
            boolean twice = time - this.lastClick < 40; // nobody is that fast: some mouse buttons send two clicks for one
            this.lastClick = time;
            if (twice) return true;
            for (Spot s : List.copyOf(this.spots).reversed()) { // what was drawn last is on top
                if (!s.has(event.x(), event.y())) continue;
                if (s.action == null) return true;
                this.setFocused(null);
                Ui.click();
                s.action.run();
                return true;
            }
        }
        if (super.mouseClicked(event, doubleClick)) return true;
        this.setFocused(null);
        return false;
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double scrollX, double scrollY) {
        this.scroll -= scrollY * 24;
        return true;
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        String key = InputConstants.getKey(event).getName().replace("key.keyboard.", ""); // the numbers of the keys are not the same in all versions of the game, the names are
        Shop.Job question = this.page == Page.GET ? Shop.asking() : null;
        if (question != null) {
            if (key.equals("escape")) ShopPage.answer(question, () -> Shop.cancel(question));
            else if (key.equals("enter") || key.equals("keypad.enter")) ShopPage.answer(question, () -> Shop.accept(question, false));
            return true;
        }
        if (this.page == Page.GET && key.equals("escape") && this.search.getValue().isEmpty()) this.setFocused(null);
        if (this.name.isFocused() || this.search.isFocused()) {
            if (!key.equals("enter") && !key.equals("keypad.enter") && !key.equals("escape")) return super.keyPressed(event);
            this.setFocused(null);
            this.typedAt = 0;
            Store.save();
            return true;
        }
        if (McProfile.openKey.matches(event)) this.onClose();
        else if (key.equals("escape")) this.back();
        else if (this.page == Page.HOME && key.length() == 1 && key.charAt(0) >= '1' && key.charAt(0) <= '9' && key.charAt(0) - '1' < Store.data.profiles.size()) this.use(Store.data.profiles.get(key.charAt(0) - '1'));
        else return super.keyPressed(event);
        return true;
    }

    // ------------------------------------------------------------------ drawing

    boolean over(int x, int y, int w, int h) { return !this.covered && this.mouseX >= x && this.mouseX < x + w && this.mouseY >= y && this.mouseY < y + h; }

    /** Something that you can click. Without an action it only covers what is behind it. */
    void spot(int x, int y, int w, int h, Runnable action) { this.spots.add(new Spot(x, y, w, h, action)); }

    /** In a world you still see the game behind the menu. */
    protected final boolean hasBackground() { return this.minecraft.level == null; }

    /** Everything but the text fields. */
    protected final void draw(GuiGraphicsExtractor g, int mouseX, int mouseY) {
        this.mouseX = mouseX;
        this.mouseY = mouseY;
        this.spots.clear();
        this.covered = this.page == Page.GET && Shop.asking() != null;
        if (this.shown != null && !Store.data.profiles.contains(this.shown)) this.go(Page.HOME, null);
        Ui.box(g, this.left, this.top, this.wide, this.high, Ui.WINDOW);
        int x = this.left + GAP, y = this.top + TOP, w = this.wide - GAP * 2, h = this.high - TOP - BOTTOM;
        this.head(g);
        switch (this.page) {
            case HOME -> this.home(g, x, y, w, h);
            case EDIT -> this.edit(g, x, y, w);
            case MODS -> this.mods(g, x, y, w, h);
            case GET -> this.scroll = this.shop.draw(g, this.shown, x, y, w, h, this.scroll);
            case ICONS -> this.icons(g, x, y, w);
            case NEW -> this.templates(g, x, y, w);
        }
        this.foot(g);
        this.covered = false;
        if (this.page == Page.GET) this.shop.question(g, this.left, this.top, this.wide, this.high);
    }

    /** A button with a small sign, 18 x 18. */
    void sign(GuiGraphicsExtractor g, String sign, int x, int y, String tooltip, Runnable action) {
        boolean over = this.over(x, y, 18, 18);
        Ui.box(g, x, y, 18, 18, over ? Ui.HOVER : Ui.CARD);
        Ui.sign(g, sign, x + 3, y + 3);
        if (over && tooltip != null) g.setTooltipForNextFrame(this.font, Component.literal(tooltip), this.mouseX, this.mouseY);
        this.spot(x, y, 18, 18, action);
    }

    /** A button with a text. Returns how wide it is. x is the right end. */
    int button(GuiGraphicsExtractor g, String text, int right, int y, int color, Runnable action) {
        int w = this.font.width(text) + 14, x = right - w;
        boolean over = this.over(x, y, w, 16);
        Ui.box(g, x, y, w, 16, over ? Ui.WHITE : color);
        g.text(this.font, text, x + 7, y + 4, 0xFF15181E, false);
        this.spot(x, y, w, 16, action);
        return w;
    }

    void tooltip(GuiGraphicsExtractor g, String text) { this.tooltip(g, wrap(text).stream().map(l -> (Component) Component.literal(l)).toList()); }

    private void tooltip(GuiGraphicsExtractor g, List<Component> lines) { if (!lines.isEmpty()) g.setComponentTooltipForNextFrame(this.font, lines, this.mouseX, this.mouseY); }

    private void head(GuiGraphicsExtractor g) {
        int x = this.left + GAP, y = this.top + GAP, right = this.left + this.wide - GAP - 18;
        this.sign(g, "close", right, y, null, this::onClose);
        if (this.page == Page.HOME) {
            Ui.icon(g, Store.active().icon, x + 1, y + 1, 16);
            Ui.text(g, this.font, tr("title"), x + 23, y + 5, 140, Ui.WHITE);
            return;
        }
        this.sign(g, "back", x, y, null, this::back);
        switch (this.page) {
            case EDIT -> {
                boolean over = this.over(x + 21, y, 18, 18);
                Ui.box(g, x + 21, y, 18, 18, over ? Ui.HOVER : Ui.HOLE);
                Ui.icon(g, this.shown.icon, x + 22, y + 1, 16);
                if (over) g.setTooltipForNextFrame(this.font, Component.literal(tr("other_icon")), this.mouseX, this.mouseY);
                this.spot(x + 21, y, 18, 18, () -> this.go(Page.ICONS, this.shown));
                Ui.box(g, x + 41, y, right - x - 41 - 42, 18, this.name.isFocused() ? Ui.HOVER : Ui.CARD); // here you can write the name
                this.sign(g, "copy", right - 39, y, tr("copy"), () -> this.copy(this.shown));
                this.sign(g, "trash", right - 20, y, tr("delete"), () -> this.delete(this.shown));
            }
            case MODS, GET -> {
                String mine = tr("mods_of", this.shown.name), more = tr("tab_get");
                int second = this.font.width(more) + 14, first = Math.min(right - x - 129 - second, this.font.width(mine) + 14);
                this.tab(g, mine, x + 22, y, first, Page.MODS);
                this.tab(g, more, x + 25 + first, y, second, Page.GET);
                if (!this.search.isVisible()) return;
                Ui.box(g, right - 100, y, 97, 18, this.search.isFocused() ? Ui.HOVER : Ui.CARD);
                Ui.sign(g, "search", right - 98, y + 3);
            }
            case ICONS -> Ui.text(g, this.font, tr("other_icon"), x + 24, y + 5, this.wide - 60, Ui.WHITE);
            case NEW -> Ui.text(g, this.font, tr("new"), x + 24, y + 5, this.wide - 60, Ui.WHITE);
            case HOME -> { }
        }
    }

    private void tab(GuiGraphicsExtractor g, String text, int x, int y, int w, Page to) {
        boolean here = this.page == to;
        Ui.box(g, x, y, w, 18, here || this.over(x, y, w, 18) ? Ui.HOVER : Ui.CARD);
        if (here) g.fill(x + 3, y + 16, x + w - 3, y + 17, Icons.color(this.shown.icon));
        Ui.text(g, this.font, text, x + 7, y + 5, w - 12, here ? Ui.WHITE : Ui.GREY);
        this.spot(x, y, w, 18, () -> this.go(to, this.shown));
    }

    /** The line at the bottom: what happens now, or what you can do. */
    private void foot(GuiGraphicsExtractor g) {
        int x = this.left + GAP, y = this.top + this.high - BOTTOM + 4, w = this.wide - GAP * 2;
        int color = Icons.color(Store.active().icon);
        boolean canUse = this.page == Page.EDIT && this.shown != Store.active() && this.shown != Switcher.waiting();
        int right = x + w;
        Ui.box(g, x, y, w, 17, Ui.BAR); // darker, because the chat is behind it
        if (canUse) right -= this.button(g, tr("use"), right, y, Icons.color(this.shown.icon), () -> this.use(this.shown)) + 6;
        int read = this.page == Page.GET ? this.shop.foot(g, right, y) : 0;
        if (read > 0) {
            Ui.text(g, this.font, this.shop.hint(this.shown), x + 4, y + 4, right - read - x - 14, Ui.GREY);
            return;
        }
        String text;
        int textColor = Ui.GREY;
        if (Switcher.busy()) {
            Profile after = Switcher.waiting();
            String doing = Mods.doing();
            text = after != null ? tr("then", after.name) : Switcher.changingMods() ? doing.isBlank() ? tr("mods_change") : doing : tr("changing");
            textColor = Ui.WHITE;
            Ui.bar(g, x + 4, y + 14, right - x - 8, 2, Switcher.changingMods() ? Mods.progress() : 0.0, color);
            Ui.text(g, this.font, text, x + 4, y + 3, right - x - 8, textColor);
            return;
        }
        if (System.currentTimeMillis() < this.messageUntil) {
            text = this.message;
            textColor = Ui.YELLOW;
        } else if (!canUse && !Switcher.needWorld.isEmpty()) {
            boolean server = this.minecraft.level != null && !this.minecraft.hasSingleplayerServer();
            right -= this.button(g, tr(this.minecraft.level == null ? "do_it" : server ? "leave_server" : "open_again"), right, y, Ui.YELLOW, Switcher::openWorldAgain) + 6;
            text = tr(server ? "need_server" : "need_world", Switcher.needWorld.size());
            if (this.over(x, y, right - x, 16)) this.tooltip(g, Switcher.needWorld.stream().map(id -> (Component) Component.literal(Mods.name(id))).toList());
        } else if (!canUse && !Switcher.problems.isEmpty()) {
            Ui.sign(g, "warn", x + 2, y + 2);
            x += 16;
            if (this.notLike > 0) right -= this.button(g, tr("again"), right, y, Ui.YELLOW, Switcher::modsAgain) + 6;
            List<Component> lines = new ArrayList<>();
            Switcher.problems.forEach((mod, why) -> {
                if (!mod.isEmpty()) lines.add(Component.literal(Mods.name(mod)).withStyle(ChatFormatting.YELLOW));
                for (String line : wrap(why)) lines.add(Component.literal(line).withStyle(ChatFormatting.GRAY));
            });
            text = Switcher.problems.containsKey("") ? Switcher.problems.get("") : tr("some_stayed", Switcher.problems.size());
            if (this.over(x - 16, y, right - x + 16, 16)) this.tooltip(g, lines);
        } else if (!canUse && this.notLike > 0) {
            right -= this.button(g, tr("do_it"), right, y, Ui.YELLOW, Switcher::modsAgain) + 6;
            text = tr(this.notLike == 1 ? "one_not_like" : "not_like", this.notLike);
        } else text = tr(switch (this.page) {
            case HOME -> "hint_home";
            case EDIT -> this.shown == Store.active() ? "hint_active" : "hint_edit";
            case MODS, GET -> this.shown == Store.active() ? "hint_mods_active" : "hint_mods";
            case ICONS -> "hint_icons";
            case NEW -> "hint_new";
        });
        Shop.Job job = this.page == Page.GET || this.page == Page.MODS ? Shop.working() : null;
        if (textColor == Ui.GREY && (job != null || this.page == Page.GET)) text = this.shop.hint(this.shown);
        if (job != null) Ui.bar(g, x + 4, y + 14, right - x - 8, 2, job.progress(), color);
        Ui.text(g, this.font, text, x + 4, y + (job != null ? 3 : 4), right - x - 8, textColor);
        if (this.font.width(text) > right - x - 8 && this.over(x, y, right - x, 16) && textColor == Ui.YELLOW) this.tooltip(g, text);
    }

    /** Cuts a long text into lines for a tooltip. */
    private static List<String> wrap(String text) { return wrap(text, 46); }

    private static List<String> wrap(String text, int letters) {
        List<String> lines = new ArrayList<>();
        StringBuilder line = new StringBuilder();
        for (String word : text.split("\\s+")) {
            if (line.length() + word.length() > letters && !line.isEmpty()) {
                lines.add(line.toString());
                line.setLength(0);
            }
            line.append(line.isEmpty() ? "" : " ").append(word);
        }
        if (!line.isEmpty()) lines.add(line.toString());
        return lines;
    }

    private void home(GuiGraphicsExtractor g, int x, int y, int w, int h) {
        List<Profile> all = Store.data.profiles;
        int columns = w >= 250 ? 2 : 1, cw = (w - GAP * (columns - 1)) / columns, rows = (all.size() + columns) / columns;
        this.scroll = Math.clamp(this.scroll, 0.0, Math.max(0.0, rows * CARD - GAP - h));
        g.enableScissor(x, y, x + w, y + h);
        for (int i = 0; i <= all.size(); i++) {
            int cx = x + i % columns * (cw + GAP), cy = y + i / columns * CARD - (int) this.scroll;
            if (cy + CARD <= y || cy >= y + h) continue;
            int from = Math.max(y, cy), to = Math.min(y + h, cy + CARD - GAP);
            if (i < all.size()) this.card(g, all.get(i), i, cx, cy, cw, from, to);
            else {
                boolean over = this.over(cx, from, cw, to - from);
                Ui.box(g, cx, cy, cw, CARD - GAP, over ? Ui.HOVER : 0x50181C22);
                Ui.sign(g, "plus", cx + 15, cy + 15);
                Ui.text(g, this.font, tr("new"), cx + 43, cy + 17, cw - 48, over ? Ui.WHITE : Ui.GREY);
                this.spot(cx, from, cw, to - from, () -> this.go(Page.NEW, null));
            }
        }
        g.disableScissor();
        int below = y + rows * CARD + 6;
        if (all.size() == 1) for (String line : wrap(tr("help"), 54)) { // the first time
            g.text(this.font, line, x + 6, below, Ui.GREY, true);
            below += 11;
        }
    }

    private void card(GuiGraphicsExtractor g, Profile p, int number, int x, int y, int w, int from, int to) {
        boolean active = p == Store.active(), over = this.over(x, from, w, to - from), pencil = this.over(x + w - 20, Math.max(from, y + 22), 18, 18);
        int color = Icons.color(p.icon), h = CARD - GAP;
        Ui.box(g, x, y, w, h, over ? Ui.HOVER : Ui.CARD);
        if (active) Ui.frame(g, x, y, w, h, color);
        Ui.box(g, x + 4, y + 4, 34, 34, Ui.HOLE);
        Ui.icon(g, p.icon, x + 5, y + 5, 32);
        Ui.text(g, this.font, p.name, x + 43, y + 9, w - 58, active ? color : Ui.WHITE);
        Words.Differences d = active ? null : this.differences(p);
        String small = active ? tr(Switcher.busy() ? "changing" : "in_use") : p == Switcher.waiting() ? tr("comes_next") : d.count() == 0 ? tr("same") : tr(d.count() == 1 ? "one_different" : "different", d.count());
        Ui.text(g, this.font, small, x + 43, y + 23, w - 66, Ui.GREY);
        if (number < 9) g.text(this.font, String.valueOf(number + 1), x + w - 10, y + 5, Ui.DARK, false);
        this.spot(x, from, w, to - from, () -> this.use(p));
        if (pencil) Ui.box(g, x + w - 20, y + 22, 18, 18, Ui.HOLE);
        Ui.sign(g, "pencil", x + w - 17, y + 25);
        this.spot(x + w - 20, Math.max(from, y + 22), 18, Math.max(0, Math.min(to, y + 40) - Math.max(from, y + 22)), () -> this.go(Page.EDIT, p));
        if (pencil) g.setTooltipForNextFrame(this.font, Component.literal(tr("edit")), this.mouseX, this.mouseY);
        else if (over && d != null && d.count() > 0) {
            List<Component> lines = new ArrayList<>();
            this.lines(lines, "settings", d.settings());
            this.lines(lines, "keys", d.keys());
            this.lines(lines, "packs", d.packs());
            this.lines(lines, "mods", d.mods());
            this.tooltip(g, lines);
        }
    }

    private void lines(List<Component> lines, String title, List<String> list) {
        if (list.isEmpty()) return;
        lines.add(Component.literal(tr(title)).withStyle(ChatFormatting.YELLOW));
        for (int i = 0; i < Math.min(5, list.size()); i++) lines.add(Component.literal(" " + list.get(i)).withStyle(ChatFormatting.GRAY));
        if (list.size() > 5) lines.add(Component.literal(" " + tr("more", list.size() - 5)).withStyle(ChatFormatting.GRAY));
    }

    private void edit(GuiGraphicsExtractor g, int x, int y, int w) {
        Profile p = this.shown;
        Words.Differences d = p == Store.active() ? null : this.differences(p);
        this.row(g, 0, "settings", x, y, w, p.settings, d == null ? null : d.settings(), () -> this.part(() -> p.settings = !p.settings), "change",
                () -> this.change(this::settings));
        this.row(g, 1, "keys", x, y, w, p.keys, d == null ? null : d.keys(), () -> this.part(() -> p.keys = !p.keys), "change", () -> this.change(() -> new KeyBindsScreen(this, this.minecraft.options)));
        this.row(g, 2, "packs", x, y, w, p.packs, d == null ? null : d.packs(), () -> this.part(() -> p.packs = !p.packs), "change", () -> this.change(this::packs));
        if (Mods.state() == Mods.State.NONE) this.row(g, 3, "mods", x, y, w, false, null, () -> this.say(tr("needs_hotwire")), "get_it", () -> ConfirmLinkScreen.confirmLinkNow(this, URI.create(Mods.LINK)));
        else this.row(g, 3, "mods", x, y, w, p.mods, d == null ? null : d.mods(), () -> this.part(() -> p.mods = !p.mods), "choose", () -> this.go(Page.MODS, p));
    }

    /** One part of the profile: what it is, what is different, a button to change it, and on or off. */
    private void row(GuiGraphicsExtractor g, int number, String part, int x, int top, int w, boolean on, List<String> different, Runnable flip, String button, Runnable action) {
        int y = top + number * PART, h = PART - 3;
        boolean noHotwire = button.equals("get_it");
        Ui.box(g, x, y, w, h, Ui.CARD);
        Ui.sign(g, part, x + 8, y + 9);
        int right = x + w - 6;
        Ui.toggle(g, right - 22, y + 9, on, !noHotwire);
        this.spot(right - 26, y + 4, 30, 22, flip);
        right -= 30;
        right -= this.button(g, tr(button), right, y + 7, on || noHotwire ? 0xFFD3DBE6 : Ui.DARK, action) + 6;
        String text = noHotwire ? tr("needs_hotwire") : !on ? tr(part + "_off") : different == null ? tr(part + "_mine") : different.isEmpty() ? tr("same") : String.join(", ", different);
        int room = right - x - 28;
        Ui.text(g, this.font, tr(part), x + 28, y + 6, room, on ? Ui.WHITE : Ui.GREY);
        Ui.text(g, this.font, text, x + 28, y + 17, room, Ui.GREY);
        if (this.over(x, y, right - x, h) && (this.font.width(text) > room)) {
            List<Component> lines = new ArrayList<>();
            if (on && different != null) for (int i = 0; i < Math.min(14, different.size()); i++) lines.add(Component.literal(different.get(i)));
            else for (String line : wrap(text)) lines.add(Component.literal(line));
            if (on && different != null && different.size() > 14) lines.add(Component.literal(tr("more", different.size() - 14)).withStyle(ChatFormatting.GRAY));
            this.tooltip(g, lines);
        }
    }

    private void mods(GuiGraphicsExtractor g, int x, int y, int w, int h) {
        String filter = this.search.getValue().toLowerCase(Locale.ROOT).strip();
        List<Mods.Info> list = this.mods.stream().filter(m -> filter.isEmpty() || m.name().toLowerCase(Locale.ROOT).contains(filter)).toList();
        List<String> next = this.coming.keySet().stream().filter(id -> filter.isEmpty() || this.coming.get(id).toLowerCase(Locale.ROOT).contains(filter)).toList();
        int rows = list.size() + next.size();
        Ui.box(g, x, y, w, h, Ui.PANEL);
        if (rows == 0) {
            Mods.State state = Mods.state();
            Ui.text(g, this.font, tr(state == Mods.State.STARTING ? "hotwire_starts" : Mods.wrongHotwire() ? "hotwire_old" : state == Mods.State.BROKEN ? "hotwire_broken" : "no_mods"), x + 8, y + 8, w - 16, Ui.GREY);
            String look = tr("shop_look");
            if (state == Mods.State.READY) this.button(g, look, x + 22 + this.font.width(look), y + 23, Icons.color(this.shown.icon), () -> this.go(Page.GET, this.shown));
            return;
        }
        this.scroll = Math.clamp(this.scroll, 0.0, Math.max(0.0, rows * MOD + 4 - h));
        g.enableScissor(x, y, x + w, y + h);
        for (int i = 0; i < list.size(); i++) {
            int ry = y + 2 + i * MOD - (int) this.scroll;
            if (ry + MOD <= y || ry >= y + h) continue;
            Mods.Info mod = list.get(i);
            int a = Math.max(y, ry), b = Math.min(y + h, ry + MOD - 1);
            Mods.Look look = Mods.known(mod);
            boolean on = this.isOn(mod), wished = on != mod.on(), usable = wished || (look == null ? mod.switchable() : look.possible()), over = this.over(x + 2, a, w - 4, b - a);
            if (over) Ui.box(g, x + 2, ry, w - 7, MOD - 1, Ui.HOVER);
            Version.Picture picture = Pictures.ofMod(mod.id(), PICTURE);
            if (picture != null) picture.draw(g, x + 6, ry + 2, PICTURE);
            else Ui.sign(g, "mods", x + 6, ry + 2);
            String note = "", why = look == null ? "" : look.text();
            if (mod.offNext() && !on) {
                note = tr("off_next");
                why = "";
            } else if (this.shown == Store.active() && wished) note = tr(Switcher.busy() ? "changing" : Switcher.needWorld.contains(mod.id()) ? "later" : "not_changed");
            else if (mod.crashed()) note = tr("crashed");
            else if (look != null && !look.note().isEmpty()) note = tr("note." + look.note());
            int end = x + w - 37, noteWide = this.font.width(note);
            if (!note.isEmpty()) g.text(this.font, note, end - noteWide, ry + 5, Ui.SOFT, true);
            Ui.text(g, this.font, mod.name(), x + 25, ry + 5, end - noteWide - 8 - x - 25, on ? Ui.WHITE : Ui.GREY);
            Ui.toggle(g, x + w - 31, ry + 2, on, usable);
            if (over && !note.isEmpty() && !why.isEmpty()) this.tooltip(g, why);
            this.spot(x + 2, a, w - 4, b - a, () -> this.flip(mod));
        }
        for (int i = 0; i < next.size(); i++) this.nextStart(g, next.get(i), x, y + 2 + (list.size() + i) * MOD - (int) this.scroll, w, y, y + h);
        g.disableScissor();
        Ui.scroll(g, x + w - 4, y + 2, h - 4, h, rows * MOD + 4, this.scroll);
    }

    /** A mod that is downloaded and comes at the next start. You can still say no. */
    private void nextStart(GuiGraphicsExtractor g, String id, int x, int ry, int w, int top, int bottom) {
        if (ry + MOD <= top || ry >= bottom) return;
        int a = Math.max(top, ry), b = Math.min(bottom, ry + MOD - 1), end = x + w - 37;
        String name = this.coming.getOrDefault(id, id), note = tr("shop_comes");
        boolean over = this.over(x + w - 29, a, 18, b - a);
        Ui.sign(g, "get", x + 6, ry + 2);
        g.text(this.font, note, end - this.font.width(note), ry + 5, Ui.YELLOW, true);
        Ui.text(g, this.font, name, x + 25, ry + 5, end - this.font.width(note) - 8 - x - 25, Ui.GREY);
        if (over) {
            Ui.box(g, x + w - 29, ry, 18, MOD - 1, Ui.HOVER);
            g.setTooltipForNextFrame(this.font, Component.literal(tr("not_next")), this.mouseX, this.mouseY);
        }
        Ui.sign(g, "close", x + w - 26, ry + 2);
        this.spot(x + w - 29, a, 18, b - a, () -> {
            if (!Mods.notComing(id)) return;
            Shop.notComing(id);
            this.coming = Mods.coming();
            this.say(tr("not_coming", name));
        });
    }

    private void icons(GuiGraphicsExtractor g, int x, int y, int w) {
        int i = 0, cell = Math.min(40, w / 8), from = x + (w - cell * 8) / 2;
        for (String icon : Icons.ALL.keySet()) {
            int cx = from + i % 8 * cell, cy = y + 8 + i / 8 * cell;
            boolean over = this.over(cx, cy, cell - 2, cell - 2);
            Ui.box(g, cx, cy, cell - 2, cell - 2, over ? Ui.HOVER : Ui.CARD);
            if (icon.equals(this.shown.icon)) Ui.frame(g, cx, cy, cell - 2, cell - 2, Icons.color(icon));
            Ui.icon(g, icon, cx + (cell - 2 - 32) / 2, cy + (cell - 2 - 32) / 2, 32);
            this.spot(cx, cy, cell - 2, cell - 2, () -> {
                this.shown.icon = icon;
                Store.save();
                this.go(Page.EDIT, this.shown);
            });
            i++;
        }
    }

    private void templates(GuiGraphicsExtractor g, int x, int y, int w) {
        int i = 0;
        for (Templates t : Templates.ALL) {
            int ry = y + i++ * 40;
            boolean over = this.over(x, ry, w, 37);
            Ui.box(g, x, ry, w, 37, over ? Ui.HOVER : Ui.CARD);
            Ui.icon(g, t == Templates.COPY ? Store.active().icon : t.icon, x + 4, ry + 2, 32);
            Ui.text(g, this.font, t == Templates.COPY ? tr("new.copy", Store.active().name) : I18n.get(t.key()), x + 43, ry + 8, w - 48, Ui.WHITE);
            Ui.text(g, this.font, I18n.get(t.key() + ".text"), x + 43, ry + 20, w - 48, Ui.GREY);
            this.spot(x, ry, w, 37, () -> this.create(t));
        }
    }
}
