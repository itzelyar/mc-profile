package com.mcprofile;

import java.awt.image.BufferedImage;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Reads WebP pictures without loss ("VP8L"). The small pictures on Modrinth are like that, and Java can't read them itself.
 * Written after the description of the format: developers.google.com/speed/webp/docs/webp_lossless_bitstream_specification
 */
final class WebP {
    private static final int MOST = 2048, OPAQUE = 0xFF000000;
    /** The nearest 120 pixels, nearest first: x to the left, y up. */
    private static final int[][] NEAR = near();
    private static final int[] ORDER = {17, 18, 0, 1, 2, 3, 4, 5, 16, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15};

    private final byte[] data;
    private int at, bit;
    private final int end;

    private WebP(byte[] data, int from, int end) {
        this.data = data;
        this.at = from;
        this.end = end;
    }

    /** Null when it is another kind of picture. */
    static BufferedImage read(byte[] file) {
        if (file.length < 20 || !name(file, 0).equals("RIFF") || !name(file, 8).equals("WEBP")) return null;
        for (int i = 12; i + 8 <= file.length; ) {
            int size = file[i + 4] & 255 | (file[i + 5] & 255) << 8 | (file[i + 6] & 255) << 16 | (file[i + 7] & 255) << 24;
            if (size < 0) return null;
            if (name(file, i).equals("VP8L")) return new WebP(file, i + 8, (int) Math.min(file.length, i + 8L + size)).picture();
            i += 8 + size + (size & 1);
        }
        return null;
    }

    private static String name(byte[] file, int at) { return new String(file, at, 4, StandardCharsets.ISO_8859_1); }

    private int bits(int count) {
        int value = 0;
        for (int i = 0; i < count; i++) {
            if (this.at >= this.end) throw new IllegalArgumentException("The picture ends too early");
            value |= (this.data[this.at] >> this.bit & 1) << i;
            if (++this.bit == 8) {
                this.bit = 0;
                this.at++;
            }
        }
        return value;
    }

    private static int parts(int size, int bits) { return size + (1 << bits) - 1 >> bits; }

    private record Change(int kind, int bits, int width, int[] data) {}

    private BufferedImage picture() {
        if (this.bits(8) != 0x2F) throw new IllegalArgumentException("Not a WebP without loss");
        int width = this.bits(14) + 1, height = this.bits(14) + 1;
        boolean seeThrough = this.bits(1) == 1;
        if (this.bits(3) != 0 || width > MOST || height > MOST) throw new IllegalArgumentException("Too new or too big");
        List<Change> changes = new ArrayList<>();
        int w = width;
        while (this.bits(1) == 1) {
            int kind = this.bits(2);
            if (kind == 2) changes.addFirst(new Change(kind, 0, w, null));
            else if (kind == 3) {
                int colors = this.bits(8) + 1, pack = colors <= 2 ? 3 : colors <= 4 ? 2 : colors <= 16 ? 1 : 0;
                int[] table = this.pixels(colors, 1, false);
                for (int i = 1; i < colors; i++) table[i] = add(table[i], table[i - 1]);
                changes.addFirst(new Change(kind, pack, w, table));
                w = parts(w, pack);
            } else {
                int bits = this.bits(3) + 2;
                changes.addFirst(new Change(kind, bits, w, this.pixels(parts(w, bits), parts(height, bits), false)));
            }
        }
        int[] pixels = this.pixels(w, height, true);
        for (Change c : changes) {
            switch (c.kind) {
                case 0 -> guess(pixels, c.width, height, c.bits, c.data);
                case 1 -> colors(pixels, c.width, height, c.bits, c.data);
                case 2 -> { for (int i = 0; i < pixels.length; i++) pixels[i] = add(pixels[i], (pixels[i] >> 8 & 255) * 0x10001); }
                default -> pixels = table(pixels, c.width, height, c.bits, c.data);
            }
        }
        if (!seeThrough) for (int i = 0; i < pixels.length; i++) pixels[i] |= OPAQUE;
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        image.setRGB(0, 0, width, height, pixels, 0, width);
        return image;
    }

    // ------------------------------------------------------------------ the pixels

    /** The codes for one part of the picture: green and lengths, red, blue, alpha, distances. */
    private record Codes(Code green, Code red, Code blue, Code alpha, Code far) {}

    private int[] pixels(int width, int height, boolean whole) {
        int cacheBits = this.bits(1) == 1 ? this.bits(4) : 0;
        if (cacheBits > 11) throw new IllegalArgumentException("The picture is broken");
        int[] cache = new int[cacheBits == 0 ? 0 : 1 << cacheBits], which = null;
        int partBits = 0, partWidth = 0, groups = 1;
        if (whole && this.bits(1) == 1) {
            partBits = this.bits(3) + 2;
            partWidth = parts(width, partBits);
            which = this.pixels(partWidth, parts(height, partBits), false);
            for (int i = 0; i < which.length; i++) groups = Math.max(groups, (which[i] = which[i] >> 8 & 0xFFFF) + 1);
        }
        Codes[] codes = new Codes[groups];
        for (int i = 0; i < groups; i++) codes[i] = new Codes(this.code(280 + cache.length), this.code(256), this.code(256), this.code(256), this.code(40));
        int[] pixels = new int[width * height];
        for (int i = 0; i < pixels.length; ) {
            Codes c = codes[which == null ? 0 : which[(i / width >> partBits) * partWidth + (i % width >> partBits)]];
            int symbol = c.green.next(this);
            if (symbol >= 256 && symbol < 280) {
                int length = this.number(symbol - 256), far = this.number(c.far.next(this));
                far = far > 120 ? far - 120 : Math.max(1, NEAR[far - 1][0] + NEAR[far - 1][1] * width);
                if (far > i) throw new IllegalArgumentException("The picture is broken");
                for (int to = Math.min(pixels.length, i + length); i < to; i++) keep(cache, cacheBits, pixels[i] = pixels[i - far]);
                continue;
            }
            if (symbol < 256) pixels[i] = c.red.next(this) << 16 | symbol << 8 | c.blue.next(this) | c.alpha.next(this) << 24;
            else pixels[i] = cache[symbol - 280];
            keep(cache, cacheBits, pixels[i++]);
        }
        return pixels;
    }

    private static void keep(int[] cache, int bits, int color) { if (bits > 0) cache[0x1E35A7BD * color >>> 32 - bits] = color; }

    /** A length or a distance: the symbol says how big it is about, the bits after it say it exactly. */
    private int number(int symbol) {
        if (symbol < 4) return symbol + 1;
        int more = symbol - 2 >> 1;
        return (2 + (symbol & 1) << more) + this.bits(more) + 1;
    }

    private static int[][] near() {
        List<int[]> near = new ArrayList<>();
        for (int y = 0; y < 8; y++) for (int x = -7; x <= 8; x++) if (y > 0 || x > 0) near.add(new int[]{x, y});
        near.sort(Comparator.<int[]>comparingInt(p -> p[0] * p[0] + p[1] * p[1]).thenComparingInt(p -> Math.abs(p[0])).thenComparingInt(p -> -p[0]));
        return near.toArray(int[][]::new);
    }

    // ------------------------------------------------------------------ Huffman codes

    private static final class Code {
        private final int[] count = new int[16], symbols;
        private int only = -1;

        Code(int[] lengths) {
            int used = 0, last = 0;
            int[] start = new int[17];
            for (int i = 0; i < lengths.length; i++) {
                if (lengths[i] == 0) continue;
                this.count[lengths[i]]++;
                used++;
                last = i;
            }
            if (used <= 1) this.only = last;
            for (int i = 1; i < 16; i++) start[i + 1] = start[i] + this.count[i];
            this.symbols = new int[used];
            for (int i = 0; i < lengths.length; i++) if (lengths[i] > 0) this.symbols[start[lengths[i]]++] = i;
        }

        int next(WebP in) {
            if (this.only >= 0) return this.only;
            for (int length = 1, code = 0, first = 0, index = 0; length < 16; length++) {
                code |= in.bits(1);
                if (code - first < this.count[length]) return this.symbols[index + code - first];
                index += this.count[length];
                first = first + this.count[length] << 1;
                code <<= 1;
            }
            throw new IllegalArgumentException("The picture is broken");
        }
    }

    private Code code(int symbols) {
        int[] lengths = new int[Math.max(symbols, 256)];
        if (this.bits(1) == 1) { // one or two symbols
            boolean two = this.bits(1) == 1;
            lengths[this.bits(this.bits(1) == 1 ? 8 : 1)] = 1;
            if (two) lengths[this.bits(8)] = 1;
            return new Code(lengths);
        }
        int[] first = new int[19];
        for (int i = 0, n = this.bits(4) + 4; i < n; i++) first[ORDER[i]] = this.bits(3);
        Code code = new Code(first);
        int left = this.bits(1) == 1 ? this.bits(2 + 2 * this.bits(3)) + 2 : symbols, before = 8;
        for (int i = 0; i < symbols && left-- > 0; ) {
            int length = code.next(this);
            if (length < 16) {
                lengths[i++] = length;
                if (length > 0) before = length;
                continue;
            }
            int again = length == 16 ? this.bits(2) + 3 : length == 17 ? this.bits(3) + 3 : this.bits(7) + 11;
            if (i + again > symbols) throw new IllegalArgumentException("The picture is broken");
            for (int to = i + again; i < to; i++) lengths[i] = length == 16 ? before : 0;
        }
        return new Code(lengths);
    }

    // ------------------------------------------------------------------ back to the real colours

    private static int add(int a, int b) { return (a & 0xFF00FF00) + (b & 0xFF00FF00) & 0xFF00FF00 | (a & 0x00FF00FF) + (b & 0x00FF00FF) & 0x00FF00FF; }

    private static int middle(int a, int b) { return (a & b) + (((a ^ b) & 0xFEFEFEFE) >>> 1); }

    /** Each pixel was guessed from the ones before it, and only the difference is in the file. */
    private static void guess(int[] p, int width, int height, int bits, int[] modes) {
        int across = parts(width, bits);
        for (int y = 0, i = 0; y < height; y++) {
            for (int x = 0; x < width; x++, i++) {
                int guess;
                if (i == 0) guess = OPAQUE;
                else if (y == 0) guess = p[i - 1];
                else if (x == 0) guess = p[i - width];
                else {
                    int left = p[i - 1], up = p[i - width], corner = p[i - width - 1], next = p[i - width + 1];
                    guess = switch (modes[(y >> bits) * across + (x >> bits)] >> 8 & 15) {
                        case 1 -> left;
                        case 2 -> up;
                        case 3 -> next;
                        case 4 -> corner;
                        case 5 -> middle(middle(left, next), up);
                        case 6 -> middle(left, corner);
                        case 7 -> middle(left, up);
                        case 8 -> middle(corner, up);
                        case 9 -> middle(up, next);
                        case 10 -> middle(middle(left, corner), middle(up, next));
                        case 11 -> nearer(left, up, corner);
                        case 12 -> clamped(left, up, corner, false);
                        case 13 -> clamped(middle(left, up), 0, corner, true);
                        default -> OPAQUE;
                    };
                }
                p[i] = add(p[i], guess);
            }
        }
    }

    private static int nearer(int left, int up, int corner) {
        int toLeft = 0, toUp = 0;
        for (int s = 0; s < 32; s += 8) {
            int l = left >>> s & 255, u = up >>> s & 255, c = corner >>> s & 255;
            toLeft += Math.abs(u - c);
            toUp += Math.abs(l - c);
        }
        return toLeft < toUp ? left : up;
    }

    private static int clamped(int a, int b, int c, boolean half) {
        int color = 0;
        for (int s = 0; s < 32; s += 8) {
            int x = a >>> s & 255, y = b >>> s & 255, z = c >>> s & 255;
            color |= Math.clamp(half ? x + (x - z) / 2 : x + y - z, 0, 255) << s;
        }
        return color;
    }

    private static void colors(int[] p, int width, int height, int bits, int[] data) {
        int across = parts(width, bits);
        for (int i = 0; i < p.length; i++) {
            int how = data[(i / width >> bits) * across + (i % width >> bits)], green = (byte) (p[i] >> 8);
            int red = (p[i] >> 16) + ((byte) how * green >> 5) & 255;
            int blue = p[i] + ((byte) (how >> 8) * green >> 5) + ((byte) (how >> 16) * (byte) red >> 5) & 255;
            p[i] = p[i] & 0xFF00FF00 | red << 16 | blue;
        }
    }

    /** A picture with few colours: the pixels are numbers in a table, and up to 8 of them are in one. */
    private static int[] table(int[] p, int width, int height, int pack, int[] table) {
        int[] out = new int[width * height];
        int across = parts(width, pack), size = 8 >> pack;
        for (int i = 0; i < out.length; i++) {
            int x = i % width, n = p[i / width * across + (x >> pack)] >> 8 & 255;
            if (pack > 0) n = n >> (x & (1 << pack) - 1) * size & (1 << size) - 1;
            out[i] = n < table.length ? table[n] : 0;
        }
        return out;
    }
}
