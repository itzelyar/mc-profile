package com.mcprofile;

import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.language.I18n;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.function.Function;

/**
 * Mods from Modrinth: finds them, downloads them and puts them into a profile. Hotwire does the work, through its official API for
 * other mods. This goes on when you close the menu.
 */
final class Shop {
    /**
     * One mod on Modrinth.
     *
     * @param here  you have it already
     * @param comes it comes at the next start of the game
     */
    record Item(String id, String slug, String name, String author, String text, long downloads, String icon, boolean here, boolean comes) {}

    record Found(List<Item> items, int total) {}

    /** What you have to read once before the first download. */
    record Warning(String title, List<String> lines, String accept, int seconds, Runnable read) {}

    /** What happens if you say yes. The files are downloaded already, but nothing has changed yet. */
    interface Offer {
        boolean possible();

        /** Your world closes and opens again for it. */
        boolean reopens();

        /** It can only come in when the game starts. */
        boolean needsStart();

        /** It can also wait for the next start. */
        boolean canWait();

        String why();

        CompletableFuture<Done> accept(boolean nextStart);

        void cancel();
    }

    /**
     * @param soon it didn't work only because of this moment
     * @param now  the mods that are in now
     * @param next the mods that come at the next start
     */
    record Done(boolean ok, boolean soon, List<String> now, List<String> next, String message) {}

    enum Step { WAITS, LOADS, ASKS, ADDS }

    /** A mod on its way into a profile. */
    static final class Job {
        final Item item;
        final Profile profile;
        Step step = Step.WAITS;
        Offer offer;
        /** Everything that was downloaded for it. */
        private final Set<String> files = new LinkedHashSet<>();
        private String tag = "";
        private boolean sure, nextStart;
        private int tries;
        private long notBefore, askedAt, addsSince;

        private Job(Item item, Profile profile) {
            this.item = item;
            this.profile = profile;
        }

        /** Other mods that it needs. They are downloaded before the mod itself. */
        List<String> brings() { return this.files.stream().limit(Math.max(0, this.files.size() - 1)).map(HotwireStore::name).distinct().toList(); }

        /** False for a moment when the question is new: maybe you wanted to click something else. */
        boolean canAnswer() { return System.currentTimeMillis() - this.askedAt > 300; }

        double progress() { return this.step == Step.LOADS ? ask(s -> s.progress(this.tag), 0.0) : this.step == Step.ADDS ? Mods.progress() : 0.0; }
    }

    private static final int MOST_TRIES = 40, PATIENCE = 10_000, TOO_LONG = 180_000;

    /** What the search has found so far. */
    static final List<Item> items = new ArrayList<>();
    private static int total;
    private static String words;
    private static boolean loading, failed, tooOld;
    private static long failedAt, loadingSince;

    private static final Deque<Job> jobs = new ArrayDeque<>();
    /** What came in since the last look, also the small parts of the mods. */
    private static final Set<String> fresh = new HashSet<>();
    private static HotwireStore store;
    private static int ticks, number;
    private static boolean started;

    private Shop() {}

    /** Asks Hotwire's store. An old Hotwire doesn't have all of this, and then only the shop doesn't work. */
    private static <T> T ask(Function<HotwireStore, T> question, T otherwise) {
        if (tooOld) return otherwise;
        try {
            if (store == null) store = new HotwireStore();
            return question.apply(store);
        } catch (Throwable t) {
            tooOld = true;
            McProfile.LOGGER.error("This version of Hotwire can't download mods for MC Profile", t);
            return otherwise;
        }
    }

    static boolean tooOld() { return tooOld; }

    static boolean loading() { return loading; }

    /** Modrinth didn't answer. Without internet Hotwire tries it for a long time, but you want to know it earlier. */
    static boolean failed() { return failed || loading && items.isEmpty() && System.currentTimeMillis() - loadingSince > PATIENCE; }

    static Warning warning() { return ask(HotwireStore::warning, null); }

    // ------------------------------------------------------------------ searching

    static String words() { return words; }

    static void search(String text) {
        if (text.equals(words)) return;
        words = text;
        items.clear();
        total = 0;
        load(0, text);
    }

    static void searchAgain() {
        String text = words == null ? "" : words;
        words = null;
        search(text);
    }

    /** You are at the end of the list. */
    static void more() { if (!loading && (!failed || System.currentTimeMillis() - failedAt > 5000) && items.size() < total) load(items.size(), words); }

    private static void load(int from, String text) {
        loading = true;
        failed = false;
        loadingSince = System.currentTimeMillis();
        find(text, from, found -> {
            if (!text.equals(words)) return; // you are looking for something else already
            loading = false;
            failed = found == null;
            failedAt = System.currentTimeMillis();
            if (found == null) return;
            total = found.total;
            for (Item item : found.items) if (items.stream().noneMatch(i -> i.id.equals(item.id))) items.add(item);
            if (found.items.isEmpty()) total = items.size();
        });
    }

    private static void find(String text, int from, java.util.function.Consumer<Found> then) {
        CompletableFuture<Found> found = ask(s -> s.search(text, from), null);
        if (found == null) then.accept(null);
        else found.whenComplete((page, error) -> Minecraft.getInstance().execute(() -> {
            if (error != null) McProfile.LOGGER.warn("Modrinth didn't answer: {}", error.toString());
            then.accept(error == null ? page : null);
        }));
    }

    /** Looks again which of these mods you have now. */
    private static void lookAgain() {
        String text = words;
        if (text == null) return;
        for (int from = 0; from < items.size(); from += 20) {
            find(text, from, found -> {
                if (found == null || !text.equals(words)) return;
                for (Item item : found.items) items.replaceAll(old -> old.id.equals(item.id) ? item : old);
            });
        }
    }

    /** Pictures like a magnifying glass aren't in the font of the game. */
    static String clean(String text) {
        if (text == null) return "";
        StringBuilder clean = new StringBuilder();
        text.codePoints().filter(c -> c < 0x10000 && switch (Character.getType(c)) {
            case Character.OTHER_SYMBOL, Character.SURROGATE, Character.PRIVATE_USE, Character.FORMAT, Character.CONTROL, Character.ENCLOSING_MARK, Character.NON_SPACING_MARK -> false;
            default -> c != 0x00A7;
        }).forEach(clean::appendCodePoint);
        return clean.toString().replaceAll("\\s+", " ").strip();
    }

    /** 77700000 is 77.7M. */
    static String number(long n) {
        if (n < 1000) return String.valueOf(n);
        double value = n < 1_000_000 ? n / 1000.0 : n / 1_000_000.0;
        return (value < 100 ? String.format(java.util.Locale.ROOT, "%.1f", value).replace(".0", "") : String.valueOf((long) value)) + (n < 1_000_000 ? "K" : "M");
    }

    // ------------------------------------------------------------------ downloading and adding

    static Job job(Item item) {
        for (Job job : jobs) if (job.item.id.equals(item.id)) return job;
        return null;
    }

    /** The one that waits for your answer, or null. */
    static Job asking() {
        Job job = jobs.peek();
        return job != null && job.step == Step.ASKS ? job : null;
    }

    /** The one that is loading or that comes into the game now, or null. */
    static Job working() {
        Job job = jobs.peek();
        return job != null && (job.step == Step.LOADS || job.step == Step.ADDS) ? job : null;
    }

    static void get(Item item, Profile profile) { if (job(item) == null) jobs.add(new Job(item, profile)); }

    /** You don't want it any more. When it is already coming into the game, it is too late. */
    static void cancel(Job job) {
        if (job.step == Step.ADDS) return;
        jobs.remove(job);
        if (job.step == Step.LOADS) ask(s -> {
            s.stop(job.tag);
            return null;
        }, null);
        if (job.offer != null) job.offer.cancel();
    }

    /** You said yes. */
    static void accept(Job job, boolean nextStart) {
        if (job.step != Step.ASKS) return;
        job.step = Step.ADDS;
        job.sure = true;
        job.nextStart = nextStart;
        job.addsSince = System.currentTimeMillis();
        Set<String> keys = GameOptions.keys();
        CompletableFuture<Done> answer = ask(s -> job.offer.accept(nextStart), null);
        if (answer == null) added(job, new Done(false, false, List.of(), List.of(), I18n.get("gui.mcprofile.hotwire_old")));
        else answer.whenComplete((done, error) -> Minecraft.getInstance().execute(() -> {
            if (error != null) McProfile.LOGGER.warn("Hotwire couldn't add {}", job.item.name, error);
            GameOptions.applyNewKeys(Store.active(), keys);
            added(job, error != null ? new Done(false, false, List.of(), List.of(), String.valueOf(error)) : done);
        }));
    }

    private static void added(Job job, Done done) {
        if (!jobs.contains(job)) return; // it took too long, and we went on without it
        if (!done.ok && done.soon && job.tries++ < MOST_TRIES) { // the world is saving, for example: again in half a second
            job.step = Step.WAITS;
            job.notBefore = System.currentTimeMillis() + 500;
            return;
        }
        jobs.remove(job);
        if (!done.ok) {
            tell(I18n.get("gui.mcprofile.not_added", job.item.name), done.message);
            return;
        }
        fresh.addAll(done.now);
        for (String id : done.now) Store.data.newMods.put(id, job.profile.id);
        for (String id : done.next) Store.data.newMods.put(id, job.profile.id);
        Store.save();
        Mods.forget();
        Item item = job.item, have = new Item(item.id, item.slug, item.name, item.author, item.text, item.downloads, item.icon, done.next.isEmpty(), !done.next.isEmpty());
        items.replaceAll(old -> old.id.equals(item.id) ? have : old);
        lookAgain();
        boolean now = done.next.isEmpty();
        tell(I18n.get(now ? "gui.mcprofile.added" : "gui.mcprofile.added_start", job.item.name), now ? I18n.get("gui.mcprofile.added_to", job.profile.name) : "");
    }

    /** You don't want this one at the next start any more. */
    static void notComing(String mod) {
        Store.data.newMods.remove(mod);
        Store.save();
        lookAgain();
    }

    private static void planned(Job job, Offer offer, Throwable error) {
        if (!jobs.contains(job)) { // cancelled
            if (offer != null) offer.cancel();
            return;
        }
        if (offer == null || !offer.possible()) {
            if (error != null) McProfile.LOGGER.warn("Hotwire couldn't get {}", job.item.name, error);
            jobs.remove(job);
            if (offer != null) offer.cancel();
            lookAgain();
            tell(I18n.get("gui.mcprofile.not_added", job.item.name), offer == null ? I18n.get("gui.mcprofile.shop_offline") : offer.why());
            return;
        }
        job.offer = offer;
        job.step = Step.ASKS;
        job.askedAt = System.currentTimeMillis();
        if (job.sure) accept(job, job.nextStart); // you said yes already
        else if (!ProfileScreen.isOpen()) Hud.say(I18n.get("gui.mcprofile.hud_ready", job.item.name), I18n.get("gui.mcprofile.hud_ready_small", McProfile.openKey.getTranslatedKeyMessage().getString()));
    }

    private static void tell(String title, String text) {
        if (ProfileScreen.isOpen()) ProfileScreen.tell(text.isEmpty() ? title : title + ". " + text);
        else Hud.say(title, text);
    }

    static void tick() {
        if (++ticks % 5 == 0) arrive();
        Job job = jobs.peek();
        if (job != null && job.step == Step.LOADS) job.files.addAll(ask(s -> s.files(job.tag), List.of()));
        if (job != null && job.step == Step.ADDS && System.currentTimeMillis() - job.addsSince > TOO_LONG) added(job, new Done(false, false, List.of(), List.of(), I18n.get("gui.mcprofile.shop_too_long")));
        if (job == null || job.step != Step.WAITS || System.currentTimeMillis() < job.notBefore || Switcher.busy() || Mods.state() != Mods.State.READY || Mods.needsPrompt()) return;
        job.step = Step.LOADS;
        job.tag = "mcprofile-" + ++number;
        CompletableFuture<Offer> offer = ask(s -> s.plan(job.item.id, job.tag), null);
        if (offer == null) planned(job, null, null);
        else offer.whenComplete((o, error) -> Minecraft.getInstance().execute(() -> planned(job, o, error)));
    }

    /** New mods are in the game: they are on in the profile that they were downloaded for, and off in the others. */
    private static void arrive() {
        if (!Store.ready() || started && Store.data.newMods.isEmpty() || !Switcher.calm() || Mods.state() != Mods.State.READY) return;
        List<String> off = new ArrayList<>();
        Profile active = Store.active();
        boolean changed = false;
        for (Mods.Info mod : Mods.list()) {
            String wanted = Store.data.newMods.get(mod.id());
            if (wanted == null) continue;
            String owner = Store.data.profiles.stream().anyMatch(p -> p.id.equals(wanted)) ? wanted : active.id;
            Mods.Look look = mod.on() ? Mods.look(mod) : null;
            if (look != null && look.later()) return;
            boolean canGo = look == null || look.possible(); // some mods can't be turned off while the game runs: they are on everywhere
            for (Profile p : Store.data.profiles) {
                if (p.id.equals(owner)) {
                    p.modsOn.put(mod.id(), true);
                    p.mods = true;
                } else if (canGo && (p == active || !p.modsOn.containsKey(mod.id()))) p.modsOn.put(mod.id(), false);
            }
            if (canGo && mod.on() && active.mods && !active.id.equals(owner)) off.add(mod.id());
            Store.data.newMods.remove(mod.id());
            changed = true;
        }
        changed |= Store.data.newMods.keySet().removeAll(fresh); // these are only parts of mods
        fresh.clear();
        if (!started) { // the rest should have come at this start of the game, but you didn't want it any more
            started = true;
            changed |= !Store.data.newMods.isEmpty();
            Store.data.newMods.clear();
        }
        if (!changed) return;
        Store.save();
        if (!off.isEmpty()) Switcher.modClicked(off);
        ProfileScreen.changed(false);
    }
}
