package com.mcprofile;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.LoadingOverlay;
import net.minecraft.client.resources.language.I18n;

import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Goes from one profile to another. First the settings and keys, that takes no time. Then the mods, that takes a few seconds.
 * At the end the resource packs, but only when they are different.
 */
final class Switcher {
    private enum Step { NOTHING, MODS, PROMPT, RUNNING, PACKS }

    /** In milliseconds. PATIENCE is for mods that can't change for a moment: we try again every half second. */
    private static final long TOO_LONG = 180_000, PATIENCE = 20_000, PAUSE = 500;

    private static Step step = Step.NOTHING;
    private static long since, nextTry, lastTry, changedAt;
    /** The profile that we go to, and the one after it when you click another one in the meantime. */
    private static Profile target, next;
    /** False when only the mods change. */
    private static boolean everything;
    /** At the start of the game: no messages. */
    private static boolean quiet;
    private static boolean started, reopen, alone, modsSeen;
    private static final Set<String> tried = new HashSet<>();
    /** The mods that you clicked on yourself. */
    private static final Set<String> clicked = new HashSet<>();
    /** The keys that were there before mods were turned on. */
    private static Set<String> keysBefore = Set.of();

    /** Mods that didn't change the last time, and why. */
    static final Map<String, String> problems = new LinkedHashMap<>();
    /** Mods that only change when the world is closed and opened again. You decide that. */
    static final Set<String> needWorld = new HashSet<>();

    private Switcher() {}

    static boolean busy() { return step != Step.NOTHING; }

    static boolean changingMods() { return step == Step.RUNNING || step == Step.MODS && nextTry > 0; }

    /** False while mods come and go. Until a moment after that, Hotwire doesn't know which of the new things are mods, and which are only parts of one. */
    static boolean calm() {
        Shop.Job job = Shop.working();
        return !busy() && changedAt == 0 && (job == null || job.step != Shop.Step.ADDS);
    }

    /** The profile that comes after this one, or null. */
    static Profile waiting() { return next; }

    private static void go(Step to) {
        step = to;
        since = System.currentTimeMillis();
    }

    private static boolean waited(long ms) { return System.currentTimeMillis() - since > ms; }

    static void use(Profile p) {
        if (!Store.ready()) return;
        if (busy()) { // one after the other
            next = p == target ? null : p;
            return;
        }
        Profile old = Store.active();
        if (p == old) return;
        remember(old);
        Store.data.active = p.id;
        Store.data.unfinished = true;
        Store.save();
        begin(p, true);
        GameOptions.apply(p);
        Hud.profile(p);
    }

    private static void begin(Profile p, boolean all) {
        target = p;
        everything = all;
        quiet = reopen = alone = false;
        nextTry = lastTry = 0;
        tried.clear();
        clicked.clear();
        problems.clear();
        needWorld.clear();
        keysBefore = GameOptions.keys();
        go(Step.MODS);
    }

    static void next() {
        if (!Store.ready() || Store.data.profiles.size() < 2) return;
        Profile from = next != null ? next : Store.active();
        use(Store.data.profiles.get((Store.data.profiles.indexOf(from) + 1) % Store.data.profiles.size()));
    }

    /** Puts everything as it is now into this profile. */
    static void remember(Profile p) {
        GameOptions.capture(p);
        Mods.capture(p);
    }

    /** You clicked on a mod in the profile that you use: it changes now. */
    static void modClicked(List<String> ids) {
        tried.removeAll(ids);
        ids.forEach(problems::remove);
        ids.forEach(needWorld::remove);
        if (!busy()) begin(Store.active(), false);
        clicked.addAll(ids);
    }

    /** Tries again to make the mods like in the profile that you use. */
    static void modsAgain() { if (!busy()) begin(Store.active(), false); }

    /** The mods that need it: closes the world, changes them, and opens it again. */
    static void openWorldAgain() {
        if (busy() || needWorld.isEmpty()) return;
        begin(Store.active(), false);
        reopen = true;
    }

    static void tick() {
        if (!Store.ready()) return;
        Minecraft mc = Minecraft.getInstance();
        if (!started) {
            if (mc.gui.overlay() != null) return;
            started = true;
            start();
        }
        if (!modsSeen && Mods.state() != Mods.State.STARTING) { // this is how the mods were at the start of the game
            modsSeen = true;
            Mods.see();
            Store.data.profiles.forEach(Mods::tidy);
        }
        if (changedAt != 0 && System.currentTimeMillis() - changedAt > 1500 && !busy() && Mods.state() != Mods.State.BUSY) {
            changedAt = 0;
            Mods.forget();
            Mods.capture(Store.active());
            Store.save();
            ProfileScreen.changed(false);
        }
        switch (step) {
            case NOTHING, RUNNING -> { }
            case MODS -> mods();
            case PROMPT -> {
                if (!Mods.needsPrompt()) go(Step.MODS);
                else if (waited(1000) && (mc.gui.screen() == null || mc.gui.screen() instanceof ProfileScreen)) { // closed without reading it
                    problems.put("", I18n.get("gui.mcprofile.read_first"));
                    go(Step.PACKS);
                }
            }
            case PACKS -> {
                if (mc.gui.overlay() instanceof LoadingOverlay) return;
                GameOptions.applyNewKeys(target, keysBefore);
                if (everything) GameOptions.applyPacks(target);
                finish();
            }
        }
        if (step == Step.RUNNING && waited(TOO_LONG)) {
            problems.put("", I18n.get("gui.mcprofile.too_long"));
            finish();
        }
    }

    /** The start of the game. */
    private static void start() {
        Mods.listen(Switcher::changedElsewhere);
        Profile active = Store.active();
        if (Store.data.changingMods) { // the game was closed or crashed while mods changed: don't try that again by itself
            Store.data.changingMods = Store.data.unfinished = Store.data.modsAtStart = false;
            Store.save();
            return;
        }
        if (Store.data.unfinished) {
            begin(active, true);
            GameOptions.apply(active);
        }
        else if (Store.data.modsAtStart && active.mods) begin(active, false);
        quiet = true;
    }

    private static void mods() {
        Mods.State state = Mods.state();
        if (!target.mods || state == Mods.State.NONE || state == Mods.State.BROKEN) {
            go(Step.PACKS);
            return;
        }
        if (state != Mods.State.READY) {
            if (!waited(TOO_LONG)) return;
            problems.put("", I18n.get("gui.mcprofile.too_long"));
            go(Step.PACKS);
            return;
        }
        if (System.currentTimeMillis() < nextTry) return;
        if (!quiet) Mods.keep(target);
        Mods.Change change = Mods.change(target, tried);
        if (change.isEmpty()) {
            go(Step.PACKS);
            return;
        }
        if (Mods.needsPrompt()) {
            if (quiet) go(Step.PACKS);
            else {
                go(Step.PROMPT);
                Mods.showPrompt();
            }
            return;
        }
        tried.addAll(change.off());
        tried.addAll(change.on());
        go(Step.RUNNING);
        Store.data.changingMods = true;
        Store.save();
        Profile forWhom = target;
        Mods.run(change, reopen, alone, result -> {
            if (step != Step.RUNNING || target != forWhom) return; // it took too long, and we went on without it
            Store.data.changingMods = false;
            if (!quiet) Store.data.modsAtStart = true;
            problems.putAll(result.problems());
            needWorld.addAll(result.reopen());
            if (!result.later().isEmpty()) {
                long time = System.currentTimeMillis();
                if (lastTry == 0) lastTry = time + PATIENCE;
                if (alone) problems.putAll(result.later());
                else {
                    tried.removeAll(result.later().keySet());
                    nextTry = time + PAUSE;
                    alone = time >= lastTry;
                }
            }
            go(Step.MODS); // maybe you have clicked on more mods
        });
    }

    private static void finish() {
        step = Step.NOTHING;
        Mods.forget();
        for (Mods.Info mod : Mods.list()) { // you clicked on a mod and it isn't possible: then it stays like it is
            if (clicked.contains(mod.id()) && problems.containsKey(mod.id())) target.modsOn.put(mod.id(), mod.on());
        }
        Store.data.unfinished = Store.data.changingMods = false;
        Mods.see();
        Store.save();
        if (quiet) problems.clear();
        else if (everything) Hud.profile(target);
        ProfileScreen.changed(everything && !quiet);
        Profile after = next;
        next = null;
        if (after != null) use(after);
    }

    /** Mods were turned on or off, maybe in Hotwire's own menu. That belongs to the profile that you use. */
    private static void changedElsewhere() { if (!busy()) changedAt = System.currentTimeMillis(); }

    /** The game closes. */
    static void stop() {
        if (!Store.ready()) return;
        if (!busy()) remember(Store.active());
        Store.save();
    }
}
