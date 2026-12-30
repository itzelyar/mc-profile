package com.mcprofile;

import dev.moon.hotwire.api.ChangeRequest;
import dev.moon.hotwire.api.HotwireApi;
import dev.moon.hotwire.api.ModState;
import dev.moon.hotwire.api.PendingTask;
import dev.moon.hotwire.api.Reason;
import dev.moon.hotwire.api.SwitchPreview;
import dev.moon.hotwire.api.SwitchProgress;
import dev.moon.hotwire.api.SwitchResult;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.language.I18n;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Function;

/** Talks to Hotwire through its official API for other mods. This class is only loaded when Hotwire is there. */
final class HotwireLink {
    /** These are always on. */
    private static final Set<String> HIDDEN = Set.of(McProfile.MODID, "hotwire", "fabric-api", "minecraft", "java", "fabricloader");

    private final HotwireApi api = HotwireApi.getInstance();

    Mods.State state() {
        return switch (this.api.getStatus().state()) {
            case STARTING -> Mods.State.STARTING;
            case READY -> Mods.State.READY;
            case BUSY -> Mods.State.BUSY;
            case UNAVAILABLE -> Mods.State.BROKEN;
        };
    }

    /** All mods that are in the mods folder themselves, without libraries and without us. */
    List<Mods.Info> list() {
        List<Mods.Info> list = new ArrayList<>();
        Set<String> offNext = new HashSet<>();
        for (PendingTask task : this.api.getPendingTasks()) if (task.kind() == PendingTask.Kind.OFF_AT_START) offNext.add(task.modId());
        for (ModState mod : this.api.getMods()) {
            if (mod.library() || mod.nestedIn() != null && !mod.nestedIn().isEmpty() || HIDDEN.contains(mod.id())) continue;
            list.add(new Mods.Info(mod.id(), mod.name(), mod.on(), mod.switchable(), mod.crashedOff(), mod.on() && offNext.contains(mod.id())));
        }
        list.sort(Comparator.comparing((Mods.Info m) -> !m.switchable()).thenComparing(m -> m.name().toLowerCase(java.util.Locale.ROOT)));
        return list;
    }

    Mods.Look look(String id, boolean on) {
        SwitchPreview preview = on ? this.api.previewOn(List.of(id)) : this.api.previewOff(List.of(id));
        Reason reason = preview.reason();
        if (reason == Reason.NEEDS_REOPEN) return new Mods.Look(true, false, "reopens", text(preview.message(), reason));
        if (preview.possible()) return new Mods.Look(true, false, "", "");
        return new Mods.Look(false, reason == Reason.NOT_READY, switch (reason) {
            case NEEDS_RESTART -> "restart";
            case NEEDS_MOD -> "needs_mod";
            case REFUSED -> on ? "stays_off" : "stays_on";
            default -> "not_now";
        }, text(preview.message(), reason) + (reason == Reason.NEEDS_RESTART && !on ? ". " + I18n.get("gui.mcprofile.restart_how") : ""));
    }

    byte[] icon(String id) { return this.api.findIcon(id).orElse(null); }

    /** It doesn't go off at the next start. */
    boolean keep(String id) { return this.api.cancelPendingTask(id, PendingTask.Kind.OFF_AT_START); }

    Map<String, String> coming() {
        Map<String, String> coming = new LinkedHashMap<>();
        for (PendingTask task : this.api.getPendingTasks()) if (task.kind() == PendingTask.Kind.UPDATE && (task.oldVersion() == null || task.oldVersion().isBlank())) coming.put(task.modId(), task.name());
        return coming;
    }

    boolean notComing(String id) { return this.api.cancelPendingTask(id, PendingTask.Kind.UPDATE); }

    List<String> needing(String id) { return this.api.findDependents(id); }

    double progress() { return this.api.getProgress().fraction(); }

    String doing() {
        SwitchProgress progress = this.api.getProgress();
        return progress.step() == null ? "" : progress.step();
    }

    boolean needsPrompt() { return this.api.findOpeningPrompt() != null; }

    void showPrompt() { this.api.showPrompt(); }

    /** Tells us when mods were turned on or off, also in Hotwire's own menu. */
    void listen(Runnable listener) { this.api.addListener(result -> Minecraft.getInstance().execute(listener)); }

    private static String text(String message, Reason reason) { return message != null && !message.isBlank() ? message : reason == null ? "" : reason.name(); }

    /** Hotwire looks at each mod first, so one that can't change doesn't stop the others. */
    private List<String> possible(List<String> mods, Function<Collection<String>, SwitchPreview> look, boolean reopen, Mods.Result result) {
        List<String> possible = new ArrayList<>();
        for (String id : mods) {
            SwitchPreview preview = look.apply(List.of(id));
            if (preview.possible() && (reopen || preview.reason() != Reason.NEEDS_REOPEN)) possible.add(id);
            else if (preview.reason() == Reason.NEEDS_REOPEN) {
                if (reopen) possible.add(id);
                else result.reopen().add(id);
            } else (preview.reason() == Reason.NOT_READY ? result.later() : result.problems()).put(id, text(preview.message(), preview.reason()));
        }
        return possible;
    }

    void run(Mods.Change change, boolean reopen, boolean alone, Consumer<Mods.Result> done) {
        Mods.Result result = new Mods.Result(new LinkedHashMap<>(), new ArrayList<>(), new LinkedHashMap<>());
        List<String> off = this.possible(change.off(), this.api::previewOff, reopen, result), on = this.possible(change.on(), this.api::previewOn, reopen, result);
        if (alone) this.single(off, on, reopen, result, () -> done.accept(result));
        else this.together(off, on, reopen, result, () -> done.accept(result));
    }

    /** All mods at once. That is much faster than one after the other. */
    private void together(List<String> off, List<String> on, boolean reopen, Mods.Result result, Runnable done) {
        if (off.isEmpty() && on.isEmpty()) {
            done.run();
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        this.api.planChange(new ChangeRequest().off(off).on(on).byPlayer()).whenComplete((plan, error) -> mc.execute(() -> {
            if (error != null || plan == null) {
                McProfile.LOGGER.warn("Hotwire couldn't plan this", error);
                this.single(off, on, reopen, result, done);
            } else if (!plan.canApply() || plan.needsReopen() && !reopen) {
                McProfile.LOGGER.info("Not all at once: {} {}", plan.getReason(), plan.getLines());
                plan.cancel();
                this.single(off, on, reopen, result, done);
            } else {
                plan.accept().whenComplete((switched, problem) -> mc.execute(() -> {
                    this.check(off, on, switched, problem, result);
                    done.run();
                }));
            }
        }));
    }

    /** One after the other, so that you see which one doesn't work. */
    private void single(List<String> off, List<String> on, boolean reopen, Mods.Result result, Runnable done) {
        Deque<Runnable> todo = new ArrayDeque<>();
        Minecraft mc = Minecraft.getInstance();
        Runnable next = () -> {
            Runnable job = todo.poll();
            if (job == null) done.run();
            else job.run();
        };
        for (boolean isOff : new boolean[]{true, false}) {
            for (String id : isOff ? off : on) {
                todo.add(() -> {
                    List<String> one = List.of(id);
                    this.api.planChange(isOff ? new ChangeRequest().off(one).byPlayer() : new ChangeRequest().on(one).byPlayer()).whenComplete((plan, error) -> mc.execute(() -> {
                        if (error != null || plan == null) {
                            result.problems().put(id, String.valueOf(error));
                            next.run();
                        } else if (plan.canApply() && (reopen || !plan.needsReopen())) {
                            plan.accept().whenComplete((switched, problem) -> mc.execute(() -> {
                                this.check(isOff ? one : List.of(), isOff ? List.of() : one, switched, problem, result);
                                next.run();
                            }));
                        } else {
                            String why = plan.getLines().isEmpty() ? plan.getReason().name() : String.join(" ", plan.getLines());
                            if (plan.needsReopen() || plan.getReason() == Reason.NEEDS_REOPEN) result.reopen().add(id);
                            else (plan.getReason() == Reason.NOT_READY ? result.later() : result.problems()).put(id, why);
                            plan.cancel();
                            next.run();
                        }
                    }));
                });
            }
        }
        next.run();
    }

    /** What really changed? */
    private void check(List<String> off, List<String> on, SwitchResult switched, Throwable problem, Mods.Result result) {
        String why = problem != null ? String.valueOf(problem) : switched == null ? "" : text(switched.message(), switched.reason());
        if (problem != null) McProfile.LOGGER.warn("Hotwire couldn't do this", problem);
        Map<String, Boolean> now = new LinkedHashMap<>();
        for (ModState mod : this.api.getMods()) now.put(mod.id(), mod.on());
        List<String> same = new ArrayList<>();
        for (String id : off) if (now.getOrDefault(id, false)) same.add(id);
        for (String id : on) if (!now.getOrDefault(id, true)) same.add(id);
        if (same.isEmpty()) return;
        // The plan was possible, and still Hotwire says no: that is only because of this moment. While the world is saving, for example, and that happens each time the game pauses.
        boolean later = switched != null && (switched.reason() == Reason.NOT_READY || switched.kind() == SwitchResult.Kind.REFUSED && switched.reason() == Reason.REFUSED);
        McProfile.LOGGER.info("{}: {} {}", later ? "Not yet" : "Didn't change", same, switched == null ? why : switched);
        for (String id : same) (later ? result.later() : result.problems()).put(id, why);
    }
}
