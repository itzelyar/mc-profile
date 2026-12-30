package com.mcprofile;

import dev.moon.hotwire.api.ChangePlan;
import dev.moon.hotwire.api.ChangeRequest;
import dev.moon.hotwire.api.HotwireApi;
import dev.moon.hotwire.api.OpeningPrompt;
import dev.moon.hotwire.api.Reason;
import dev.moon.hotwire.api.StoreDownload;
import dev.moon.hotwire.api.StoreQuery;
import dev.moon.hotwire.api.SwitchResult;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;

/** Hotwire's store with the mods of Modrinth, through its official API for other mods. Only loaded when Hotwire is there. */
final class HotwireStore {
    private final HotwireApi api = HotwireApi.getInstance();

    Shop.Warning warning() {
        OpeningPrompt prompt = this.api.findDownloadsWarning();
        return prompt == null ? null : new Shop.Warning(prompt.getTitle(), prompt.getLines(), prompt.getAcceptText(), prompt.getWaitSeconds(), prompt::accept);
    }

    /** 20 at a time. Without words: the mods that most people have. */
    CompletableFuture<Shop.Found> search(String words, int from) {
        return this.api.searchStore(StoreQuery.of(words).withOffset(from)).thenApply(page -> new Shop.Found(page.mods().stream().map(m -> new Shop.Item(m.id(), m.slug(), Shop.clean(m.name()), Shop.clean(m.author()),
                Shop.clean(m.description()), m.downloads(), m.iconUrl() == null ? "" : m.iconUrl(), m.installed(), m.queued())).toList(), page.total()));
    }

    double progress(String tag) {
        long done = 0, total = 0;
        for (StoreDownload d : this.api.getStoreDownloads()) {
            if (!tag.equals(d.tag())) continue;
            done += d.done();
            total += d.total();
        }
        return total == 0 ? 0.0 : (double) done / total;
    }

    void stop(String tag) { for (StoreDownload d : this.api.getStoreDownloads()) if (tag.equals(d.tag()) && !d.over()) this.api.stopDownload(d.id()); }

    /** The files that are downloaded now. Hotwire forgets them soon after they are done. */
    List<String> files(String tag) {
        List<String> files = new ArrayList<>();
        for (StoreDownload d : this.api.getStoreDownloads()) if (tag.equals(d.tag())) files.add(d.name());
        return files;
    }

    /** Downloads the mod and what it needs, and looks how it can come in. Nothing changes until you accept that. */
    CompletableFuture<Shop.Offer> plan(String id, String tag) { return this.api.planChange(new ChangeRequest().add(id).tag(tag).byPlayer()).thenApply(plan -> plan == null ? null : new Offer(plan)); }

    /** "fabric-language-kotlin-1.14.4+kotlin.2.5.0.jar" is "Fabric Language Kotlin". */
    static String name(String file) {
        StringBuilder name = new StringBuilder();
        for (String word : file.replaceFirst("(?i)\\.jar$", "").split("[-_ +]+")) {
            if (word.isEmpty()) continue;
            String small = word.toLowerCase(Locale.ROOT);
            if (small.matches("(mc|v)?\\d.*")) break; // here starts the version
            if (small.equals("fabric") && !name.isEmpty()) continue;
            name.append(name.isEmpty() ? "" : " ").append(Character.toUpperCase(word.charAt(0))).append(word.substring(1));
        }
        return name.isEmpty() ? file : name.toString();
    }

    private record Offer(ChangePlan plan) implements Shop.Offer {
        @Override
        public boolean possible() { return this.plan.canApply(); }

        @Override
        public boolean reopens() { return this.plan.needsReopen(); }

        @Override
        public boolean needsStart() { return this.plan.getReason() == Reason.NEEDS_RESTART; }

        @Override
        public boolean canWait() { return this.plan.canWaitForNextStart(); }

        @Override
        public String why() {
            List<String> lines = this.plan.getBlockers().isEmpty() ? this.plan.getLines() : this.plan.getBlockers();
            return lines.isEmpty() ? this.plan.getReason().name() : String.join(" ", lines);
        }

        @Override
        public CompletableFuture<Shop.Done> accept(boolean nextStart) {
            return (nextStart && !this.needsStart() ? this.plan.acceptAtNextStart() : this.plan.accept()).thenApply(result -> new Shop.Done(result.isDone(),
                    result.kind() == SwitchResult.Kind.REFUSED && (result.reason() == Reason.REFUSED || result.reason() == Reason.NOT_READY), result.appliedNow(), result.atNextStart(), result.message()));
        }

        @Override
        public void cancel() { this.plan.cancel(); }
    }
}
