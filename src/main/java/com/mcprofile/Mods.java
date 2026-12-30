package com.mcprofile;

import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.ModContainer;
import net.fabricmc.loader.api.metadata.ModDependency;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Function;

/** The mods of the game, on and off. The mod Hotwire does the work. Without Hotwire all of this is empty. */
final class Mods {
    enum State { NONE, STARTING, READY, BUSY, BROKEN }

    /** @param offNext you told Hotwire to turn it off at the next start of the game */
    record Info(String id, String name, boolean on, boolean switchable, boolean crashed, boolean offNext) {}

    record Change(List<String> off, List<String> on) {
        boolean isEmpty() { return this.off.isEmpty() && this.on.isEmpty(); }
    }

    /**
     * @param problems mods that didn't change, and why
     * @param reopen   mods that only change when the world is closed and opened again
     * @param later    mods that can't change at this moment, but very soon, and why
     */
    record Result(Map<String, String> problems, List<String> reopen, Map<String, String> later) {}

    /**
     * Can this mod be turned on or off now?
     *
     * @param later not at this moment, but very soon: the world is saving, for example
     * @param note  a few words for the list, or empty when it just works
     * @param text  everything that Hotwire says about it
     */
    record Look(boolean possible, boolean later, String note, String text) {}

    static final String LINK = "https://modrinth.com/mod/irenehotwire";
    private static final boolean THERE = FabricLoader.getInstance().isModLoaded("hotwire");
    private static HotwireLink link;
    private static boolean broken;

    private static final Map<String, Look> looks = new HashMap<>();

    /** How the mods were after our last change. Only what is different from that was changed by you. */
    private static final Map<String, Boolean> seen = new HashMap<>();

    private Mods() {}

    /** Asks Hotwire. If this Hotwire is too old or too new for us, the rest of the mod still works. */
    private static <T> T ask(Function<HotwireLink, T> question, T otherwise) {
        if (!THERE || broken) return otherwise;
        try {
            if (link == null) link = new HotwireLink();
            return question.apply(link);
        } catch (Throwable t) {
            broken = true;
            McProfile.LOGGER.error("This version of Hotwire doesn't work with MC Profile", t);
            return otherwise;
        }
    }

    /** This Hotwire is too old for us, or too new. */
    static boolean wrongHotwire() { return broken; }

    static State state() { return ask(HotwireLink::state, THERE ? State.BROKEN : State.NONE); }

    static List<Info> list() { return ask(HotwireLink::list, List.of()); }

    static byte[] icon(String id) { return ask(l -> l.icon(id), null); }

    /** Mods that don't work without this one. */
    static Set<String> needing(String id) {
        Set<String> needing = new HashSet<>(ask(l -> l.needing(id), List.of()));
        for (ModContainer mod : FabricLoader.getInstance().getAllMods()) { // also what the mods say themselves, and the parts inside of them
            for (ModDependency dependency : mod.getMetadata().getDependencies()) {
                if (dependency.getKind() != ModDependency.Kind.DEPENDS || !dependency.getModId().equals(id)) continue;
                ModContainer whole = mod;
                while (whole.getContainingMod().isPresent()) whole = whole.getContainingMod().get();
                needing.add(whole.getMetadata().getId());
            }
        }
        needing.remove(id);
        return needing;
    }

    /** What happens when this mod is turned on or off now. Hotwire has to think about that, so the answer is kept. */
    static Look look(Info mod) {
        Look look = looks.get(mod.id);
        if (look != null) return look;
        look = ask(l -> l.look(mod.id, !mod.on), new Look(true, false, "", ""));
        if (!look.later) looks.put(mod.id, look);
        return look;
    }

    /** The same, but null when we haven't asked yet. */
    static Look known(Info mod) { return looks.get(mod.id); }

    /** Something has changed, so the answers can be different now. */
    static void forget() { looks.clear(); }

    static double progress() { return ask(HotwireLink::progress, 0.0); }

    static String doing() { return ask(HotwireLink::doing, ""); }

    /** Hotwire wants that you have read its note once, before other mods use it. */
    static boolean needsPrompt() { return ask(HotwireLink::needsPrompt, false); }

    static void showPrompt() {
        ask(l -> {
            l.showPrompt();
            return null;
        }, null);
    }

    static void listen(Runnable listener) {
        ask(l -> {
            l.listen(listener);
            return null;
        }, null);
    }

    /** @param alone one after the other, so that a mod that doesn't work can't stop the others */
    static void run(Change change, boolean reopen, boolean alone, Consumer<Result> done) {
        ask(l -> {
            l.run(change, reopen, alone, done);
            return null;
        }, null);
        if (broken) done.accept(new Result(Map.of(), List.of(), Map.of()));
    }

    /** What has to change so that the mods are like in this profile. */
    static Change change(Profile p, Set<String> without) {
        Change change = new Change(new ArrayList<>(), new ArrayList<>());
        if (!p.mods) return change;
        for (Info mod : list()) {
            Boolean wanted = p.modsOn.get(mod.id);
            if (wanted == null || wanted == mod.on || without.contains(mod.id)) continue;
            if (wanted && mod.crashed) continue; // Hotwire turned it off because it crashed
            if (!wanted && mod.offNext) continue; // it goes off as soon as it can
            (wanted ? change.on : change.off).add(mod.id);
        }
        return change;
    }

    /**
     * Remembers in this profile what you have turned on or off yourself, and mods that are new. It doesn't just take everything as
     * it is: after a restart Hotwire turns all mods on again, and the profile must not forget what it wants.
     */
    static void capture(Profile p) {
        if (!p.mods) return;
        boolean calm = Switcher.calm();
        for (Info mod : list()) {
            Boolean before = seen.get(mod.id);
            if (mod.offNext) p.modsOn.put(mod.id, false);
            else if (!mod.crashed && (p.modsOn.containsKey(mod.id) ? before != null && before != mod.on : calm)) p.modsOn.put(mod.id, mod.on);
        }
        see();
    }

    /** Things that are only a part of another mod don't belong into a profile. */
    static void tidy(Profile p) { p.modsOn.keySet().removeIf(id -> FabricLoader.getInstance().getModContainer(id).flatMap(ModContainer::getContainingMod).isPresent()); }

    /** This profile wants mods that would go off at the next start: they stay. */
    static void keep(Profile p) {
        if (p.mods) for (Info mod : list()) if (mod.offNext && p.modsOn.getOrDefault(mod.id, true)) ask(l -> l.keep(mod.id), false);
    }

    /** Mods that you have downloaded and that come at the next start of the game: id and name. */
    static Map<String, String> coming() { return ask(HotwireLink::coming, Map.of()); }

    /** It doesn't come. False when that isn't possible. */
    static boolean notComing(String id) { return ask(l -> l.notComing(id), false); }

    static void see() {
        seen.clear();
        for (Info mod : list()) seen.put(mod.id, mod.on);
    }

    static String name(String id) {
        for (Info mod : list()) if (mod.id.equals(id)) return mod.name;
        return FabricLoader.getInstance().getModContainer(id).map(m -> m.getMetadata().getName()).orElse(id);
    }
}
