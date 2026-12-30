package com.mcprofile;

import net.minecraft.client.Minecraft;

import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** The pictures of mods: of those that you have, and of those on Modrinth. They are loaded and made small in the background. */
final class Pictures {
    private static final int MOST_PIXELS = 96, MOST_PICTURES = 250, MOST_BYTES = 3 << 20, MOST_WIDE = 4096;

    private static final class Entry {
        Version.Picture picture;
        long used, again;
        boolean ready;
    }

    private static final Map<String, Entry> ALL = new HashMap<>();
    private static final ExecutorService WORKERS = Executors.newFixedThreadPool(4, job -> {
        Thread thread = new Thread(job, "MC Profile pictures");
        thread.setDaemon(true);
        return thread;
    });
    private static HttpClient client;
    private static int number;

    private Pictures() {}

    /** The picture of a mod that you have. Null when it has none or isn't loaded yet. */
    static Version.Picture ofMod(String id, int size) { return get("mod " + id, size, () -> Mods.icon(id), false); }

    /** A picture from Modrinth. Null when there is none or it isn't loaded yet. */
    static Version.Picture ofLink(String link, int size) { return link.isEmpty() ? null : get(link, size, () -> download(link), true); }

    private static Version.Picture get(String name, int size, Callable<byte[]> bytes, boolean slow) {
        int pixels = Math.clamp(size * Math.max(1L, Minecraft.getInstance().getWindow().getGuiScale()), size, MOST_PIXELS);
        Entry entry = ALL.computeIfAbsent(name + " " + pixels, key -> {
            Entry e = new Entry();
            try {
                byte[] here = slow ? null : bytes.call();
                if (!slow && here == null) e.ready = true;
                else WORKERS.execute(() -> load(e, name, slow ? bytes : () -> here, pixels));
            } catch (Exception ex) {
                e.ready = true;
            }
            return e;
        });
        entry.used = System.currentTimeMillis();
        if (entry.ready && entry.again != 0 && entry.used > entry.again) { // it didn't work the last time, maybe you are online now
            entry.ready = false;
            entry.again = 0;
            WORKERS.execute(() -> load(entry, name, bytes, pixels));
        }
        return entry.picture;
    }

    private static void load(Entry entry, String name, Callable<byte[]> bytes, int pixels) {
        int[] colors = null;
        boolean offline = false;
        try {
            BufferedImage image = read(bytes.call());
            if (image != null) colors = small(image, pixels);
        } catch (Exception e) {
            offline = e instanceof java.io.IOException;
            McProfile.LOGGER.debug("No picture for {}", name, e);
        }
        int[] done = colors;
        long again = offline ? System.currentTimeMillis() + 15_000 : 0;
        Minecraft.getInstance().execute(() -> {
            entry.ready = true;
            entry.again = again;
            if (done == null) return;
            entry.picture = McProfile.version.picture(McProfile.id("picture/" + ++number), pixels, done);
            if (ALL.size() > MOST_PICTURES) forgetOld();
        });
    }

    private static void forgetOld() {
        long time = System.currentTimeMillis();
        ALL.values().removeIf(e -> {
            if (!e.ready || time - e.used < 20_000) return false;
            if (e.picture != null) e.picture.close();
            return true;
        });
    }

    private static byte[] download(String link) throws Exception {
        URI uri = URI.create(link);
        if (!"https".equals(uri.getScheme()) || !"cdn.modrinth.com".equals(uri.getHost())) return null;
        synchronized (Pictures.class) {
            if (client == null) client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
        }
        HttpResponse<InputStream> answer = client.send(HttpRequest.newBuilder(uri).timeout(Duration.ofSeconds(20)).header("User-Agent", "itzelyar/mc-profile (Minecraft mod)").build(), HttpResponse.BodyHandlers.ofInputStream());
        try (InputStream in = answer.body()) {
            byte[] bytes = answer.statusCode() == 200 ? in.readNBytes(MOST_BYTES + 1) : null;
            return bytes == null || bytes.length > MOST_BYTES ? null : bytes;
        }
    }

    private static BufferedImage read(byte[] bytes) throws Exception {
        if (bytes == null) return null;
        BufferedImage webp = WebP.read(bytes);
        if (webp != null) return webp;
        try (ImageInputStream in = ImageIO.createImageInputStream(new ByteArrayInputStream(bytes))) {
            var readers = ImageIO.getImageReaders(in);
            if (!readers.hasNext()) return null;
            ImageReader reader = readers.next();
            try {
                reader.setInput(in, true, true);
                return reader.getWidth(0) > MOST_WIDE || reader.getHeight(0) > MOST_WIDE ? null : reader.read(0);
            } finally {
                reader.dispose();
            }
        }
    }

    /** Each new pixel is the middle of the old ones that are in its place. A picture that isn't square gets an empty border. */
    static int[] small(BufferedImage image, int size) {
        int w = image.getWidth(), h = image.getHeight(), most = Math.max(w, h), left = (most - w) / 2, top = (most - h) / 2;
        int[] from = image.getRGB(0, 0, w, h, null, 0, w), to = new int[size * size];
        for (int i = 0; i < to.length; i++) {
            int x0 = i % size * most / size, x1 = Math.max(x0 + 1, (i % size + 1) * most / size), y0 = i / size * most / size, y1 = Math.max(y0 + 1, (i / size + 1) * most / size);
            long a = 0, r = 0, g = 0, b = 0;
            for (int y = Math.max(y0, top); y < Math.min(y1, top + h); y++) {
                for (int x = Math.max(x0, left); x < Math.min(x1, left + w); x++) {
                    int color = from[(y - top) * w + x - left], alpha = color >>> 24;
                    a += alpha;
                    r += (color >> 16 & 255) * alpha;
                    g += (color >> 8 & 255) * alpha;
                    b += (color & 255) * alpha;
                }
            }
            if (a > 0) to[i] = (int) (a / ((long) (x1 - x0) * (y1 - y0))) << 24 | (int) (r / a) << 16 | (int) (g / a) << 8 | (int) (b / a);
        }
        return to;
    }
}
