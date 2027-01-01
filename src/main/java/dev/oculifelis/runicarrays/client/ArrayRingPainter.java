package dev.oculifelis.runicarrays.client;

import java.util.HashSet;
import java.util.Set;

/**
 * Paints the Grand Array's rings and lines texel by texel, at the spell circle's own pixel size and in the colors of a
 * school's circle texture, so every school and every array size gets rings that match. Pixels are packed ints in the
 * order the game's images use (alpha in the top byte).
 */
public final class ArrayRingPainter {
    /** Steps the rim's colors are read in around the circle. */
    private static final int TURN = 64;
    private static final int LARGE = 11, SMALL = 7;

    private ArrayRingPainter() {}

    /** A square image, or a strip: {@code w} across and {@code h} down. */
    record Image(int w, int h, int[] px) {
        Image(int w, int h) { this(w, h, new int[w * h]); }
        int at(int x, int y) { return px[y * w + x]; }
        void set(int x, int y, int c) { if (x >= 0 && y >= 0 && x < w && y < h) px[y * w + x] = c; }

        /** The same picture at half the size. Clear texels add no color, so edges do not darken. */
        Image half() {
            Image small = new Image(w / 2, h / 2);
            for (int y = 0; y < small.h; y++) {
                for (int x = 0; x < small.w; x++) {
                    int a = 0, r = 0, g = 0, b = 0;
                    for (int k = 0; k < 4; k++) {
                        int c = at(x * 2 + k % 2, y * 2 + k / 2), alpha = c >>> 24;
                        a += alpha;
                        r += (c >> 16 & 255) * alpha;
                        g += (c >> 8 & 255) * alpha;
                        b += (c & 255) * alpha;
                    }
                    if (a > 0) small.set(x, y, a / 4 << 24 | r / a << 16 | g / a << 8 | b / a);
                }
            }
            return small;
        }
    }

    /**
     * The roles each color plays in a circle texture. Most schools use one color per line; a circle whose rim changes
     * hue on the way round keeps that, one entry per step of the turn.
     */
    record Palette(int[] light, int[] main, int[] dark, int[] bright, int[] line, int[] star, int band, int glyph) {
        static Palette of(Image circle) {
            int glyph = glyph(circle), band = sample(circle, 26.5, Math.toRadians(-105));
            Set<Integer> hues = new HashSet<>();
            for (int i = 0; i < 16; i++) hues.add(sample(circle, 27.5, i * Math.PI / 8));
            if (hues.size() <= 6) {
                double left = Math.PI;
                int star = circle.at(27 * circle.w / 64, 23 * circle.h / 64);
                return new Palette(one(sample(circle, 30.5, left)), one(sample(circle, 29.5, left)), one(sample(circle, 28.5, left)),
                        one(sample(circle, 27.5, left)), one(sample(circle, 20, left)), one(star), band, glyph);
            }
            int[] light = new int[TURN], main = new int[TURN], dark = new int[TURN], bright = new int[TURN];
            for (int i = 0; i < TURN; i++) {
                light[i] = solid(circle, 30.5, i);
                main[i] = solid(circle, 29.5, i);
                bright[i] = solid(circle, 27.5, i);
                dark[i] = scale(main[i], 0.5, 200);
            }
            return new Palette(light, main, dark, bright, bright, main, band, glyph);
        }

        private static int[] one(int c) { return new int[]{c}; }

        private static int sample(Image a, double r, double angle) {
            int x = (int) ((32 + Math.cos(angle) * r) * a.w / 64), y = (int) ((32 + Math.sin(angle) * r) * a.h / 64);
            return a.at(Math.clamp(x, 0, a.w - 1), Math.clamp(y, 0, a.h - 1));
        }

        /** The nearest full color on that line, past the spots where the round line steps onto its neighbor. */
        private static int solid(Image a, double r, int step) {
            for (int k = 0; k < 12; k++) {
                int c = sample(a, r, (step + (k % 2 == 0 ? k : -k) * 0.25) * 2 * Math.PI / TURN);
                if (c >>> 24 == 255) return c;
            }
            return sample(a, r, step * 2 * Math.PI / TURN);
        }

        /** The circle's small signs use its palest solid color. */
        private static int glyph(Image a) {
            int[] solid = java.util.Arrays.stream(a.px).filter(c -> c >>> 24 == 255).toArray();
            if (solid.length == 0) return 0xFFFFFFFF;
            Integer[] sorted = java.util.Arrays.stream(solid).boxed().toArray(Integer[]::new);
            java.util.Arrays.sort(sorted, (p, q) -> Integer.compare(sum(q), sum(p)));
            return sorted[Math.min(sorted.length - 1, 40 * a.w * a.h / 4096)];
        }

        private static int sum(int c) { return (c & 255) + (c >> 8 & 255) + (c >> 16 & 255); }

        private static int scale(int c, double k, int alpha) {
            return alpha << 24 | (int) ((c >> 16 & 255) * k) << 16 | (int) ((c >> 8 & 255) * k) << 8 | (int) ((c & 255) * k);
        }
    }

    /** What a ring is made of. {@code inner} is how many texels it reaches inward from its outer edge. */
    public enum Ring {
        GROUND(21, true), MIDDLE(17, true), TOP(17, false), KEYSTONE(11, false);

        final int band;
        final boolean teeth;
        Ring(int band, boolean teeth) { this.band = band; this.teeth = teeth; }

        public int inner() { return this == KEYSTONE ? 20 : band + (teeth ? 25 : 13); }

        /** Runes that fit the band at this size. The Keystone's own ring never changes size. */
        int runes(int radius) {
            return this == KEYSTONE ? 20 : Math.max(4, 4 * (int) Math.round(2 * Math.PI * (radius - 5 - band / 2.0) / 32.2 / 4));
        }

        /** Whole image: the ring and a clear margin, in a size that halves cleanly twice. */
        int size(int radius) { return (radius * 2 + 4 + 3) / 4 * 4; }
    }

    /** @param signs the rune sheet: a row of 12 px cells, then a row of 8 px cells */
    static Image ring(Ring ring, int radius, Palette p, Image signs) {
        int n = ring.size(radius);
        Canvas c = new Canvas(n);
        int q = radius - 5 - ring.band;
        double middle = radius - 5 - ring.band / 2.0;
        c.band(q, radius - 5, new int[]{p.band});
        c.band(radius - 1, radius, p.light);
        c.band(radius - 3, radius - 1, p.main);
        c.band(radius - 4, radius - 3, p.dark);
        c.band(radius - 5, radius - 4, p.bright);
        if (ring == Ring.KEYSTONE) {
            c.band(q - 1, q, p.line);
            c.runes(middle, ring.runes(radius), signs, SMALL, 12, p.glyph, p.star);
            return c.image;
        }
        c.band(q - 1, q, p.bright);
        c.band(q - 2, q - 1, p.dark);
        c.band(q - 4, q - 2, p.main);
        c.band(q - 5, q - 4, p.light);
        c.runes(middle, ring.runes(radius), signs, LARGE, 0, p.glyph, p.line);
        if (ring.teeth) {
            c.teeth(q, ring.runes(radius) * 4, p);
            c.band(q - 12, q - 11, p.star);
        }
        return c.image;
    }

    /** The light between two circles, 64 by 9: a middle line, a rail on each side and a sign every 32 texels. */
    static Image strip(Palette p) {
        Image a = new Image(64, 9);
        int m = 4;
        for (int x = 0; x < 64; x++) {
            for (int y = 1; y < 8; y++) a.set(x, y, p.band);
            a.set(x, 0, hue(p.main, x));
            a.set(x, 8, hue(p.main, x));
            a.set(x, m, hue(p.line, x));
        }
        for (int x = 8; x < 64; x += 32) {
            for (int d = -3; d <= 3; d++) {
                for (int e = -3; e <= 3; e++) {
                    int far = Math.abs(d) + Math.abs(e);
                    if (far <= 3) a.set(x + d, m + e, far == 3 ? p.glyph : p.band);
                }
            }
            a.set(x, m, hue(p.light, x));
            for (int d = -1; d <= 1; d++) {
                a.set(x + 16 + d, m, p.glyph);
                a.set(x + 16, m + d, p.glyph);
            }
        }
        return a;
    }

    /** The thin lines inside the raised rings, 64 by 3, with a small star every 16 texels. */
    static Image line(Palette p) {
        Image a = new Image(64, 3);
        for (int x = 0; x < 64; x++) {
            a.set(x, 1, hue(x % 16 == 0 ? p.light : p.star, x));
            if (x % 16 == 0) {
                a.set(x, 0, hue(p.star, x));
                a.set(x, 2, hue(p.star, x));
            }
        }
        return a;
    }

    private static int hue(int[] colors, int step) { return colors[step * colors.length / TURN]; }

    private static final class Canvas {
        final Image image;
        private final int n;
        Canvas(int n) { this.n = n; image = new Image(n, n); }

        /** Every texel whose middle lies between the two radii. */
        void band(double from, double to, int[] colors) {
            for (int y = 0; y < n; y++) {
                double dy = y + 0.5 - n / 2.0;
                if (Math.abs(dy) >= to) continue;
                for (int x = 0; x < n; x++) {
                    double dx = x + 0.5 - n / 2.0, d = dx * dx + dy * dy;
                    if (d >= from * from && d < to * to) image.px[y * n + x] = turn(colors, dx, dy);
                }
            }
        }

        private static int turn(int[] colors, double dx, double dy) {
            return colors.length == 1 ? colors[0]
                    : colors[Math.floorMod((int) Math.round(Math.atan2(dy, dx) / (2 * Math.PI) * colors.length), colors.length)];
        }

        /** Signs around the band, each turned to the nearest quarter so its strokes stay on the grid, and a dot between each two. */
        void runes(double r, int count, Image signs, int size, int top, int color, int[] dot) {
            int cell = size + 1, kinds = size == LARGE ? 8 : 5;
            for (int i = 0; i < count; i++) {
                double t = 2 * Math.PI * i / count;
                int quarter = (int) Math.rint(Math.toDegrees(t) / 90) % 4;
                int x0 = (int) Math.rint(Math.sin(t) * r + n / 2.0 - size / 2.0), y0 = (int) Math.rint(-Math.cos(t) * r + n / 2.0 - size / 2.0);
                for (int y = 0; y < size; y++) {
                    for (int x = 0; x < size; x++) {
                        int sx = x, sy = y;
                        for (int k = 0; k < quarter; k++) {
                            int old = sx;
                            sx = sy;
                            sy = size - 1 - old;
                        }
                        int u = i % kinds * cell + sx, v = top + sy;
                        if (u < signs.w && v < signs.h && signs.at(u, v) >>> 24 >= 128) image.set(x0 + x, y0 + y, color);
                    }
                }
                t += Math.PI / count;
                double dx = Math.sin(t) * r, dy = -Math.cos(t) * r;
                int dx0 = (int) Math.rint(dx + n / 2.0 - 1), dy0 = (int) Math.rint(dy + n / 2.0 - 1);
                for (int k = 0; k < 4; k++) image.set(dx0 + k % 2, dy0 + k / 2, turn(dot, dx, dy));
            }
        }

        /** Short marks inside the rim, every fourth one longer and brighter. */
        void teeth(int q, int count, Palette p) {
            for (int i = 0; i < count; i++) {
                double t = 2 * Math.PI * i / count, dx = Math.sin(t), dy = -Math.cos(t);
                boolean longer = i % 4 == 0;
                int color = turn(longer ? p.line : p.star, dx, dy);
                for (double r = q - 10; r < (longer ? q - 6 : q - 7); r += 0.5) {
                    image.set((int) Math.floor(dx * r + n / 2.0), (int) Math.floor(dy * r + n / 2.0), color);
                }
            }
        }
    }
}
