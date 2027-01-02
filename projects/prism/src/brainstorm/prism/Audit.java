package brainstorm.prism;

/**
 * Measures a rendered frame instead of trusting it.
 *
 * <p>Every claim a widget makes is checkable on its own pixels: the corners are transparent, the
 * card is opaque, the labels pass a contrast bar, the light really does come from above, and nothing
 * is drawn into the edge. This class renders through {@link Renderer} and reports those numbers, so
 * a palette or layout change that quietly breaks one of them shows up as a failed line rather than a
 * screenshot someone has to squint at.</p>
 *
 * <p>Since the material pass, the background is no longer a simple ramp — it has blooms and a sheen.
 * The measurement subtracts exactly that model ({@link Material#background}) to decide what counts as
 * content, which is why the audit still reports a truthful content height instead of counting the
 * bloom as a drawing.</p>
 */
public final class Audit {

    /** WCAG AA for large text; the clock is large, the labels are not, so they get the stricter 4.5. */
    public static final double MIN_LABEL_CONTRAST = 4.5;
    /** The clock is display type: 3:1 would be legal, 7:1 keeps it readable in sunlight. */
    public static final double MIN_CLOCK_CONTRAST = 7.0;
    /** How much brighter the top of the card has to be than the bottom: the light comes from above. */
    public static final double MIN_EDGE_DELTA = 1.5;

    private Audit() {
    }

    public static final class Report {
        public String preset;
        public int width;
        public int height;
        public boolean cornersClear;
        public double fullyOpaque;       // share of the card's interior that is fully solid
        public double cardArea;          // share of the frame the card covers
        public double clockContrast;
        public double labelContrast;
        public double accentContrast;
        public double contentInset;      // how far the content stays off the card edge, 0..1 of height
        public double contentHeight;     // drawn content as a fraction of the card height
        public double edgeDelta;         // top band luminance minus bottom band luminance, 0..255
        public boolean accented;

        public boolean passes() {
            return cornersClear
                    && fullyOpaque >= 0.999
                    && clockContrast >= MIN_CLOCK_CONTRAST
                    && labelContrast >= MIN_LABEL_CONTRAST
                    && accentContrast >= 3.0
                    && contentInset >= 0.01
                    && edgeDelta >= MIN_EDGE_DELTA;
        }

        public String line() {
            return String.format("%-10s%s %3dx%-3d  corners %-4s  solid %5.1f%%  card %4.1f%%  "
                            + "ink %4.1f:1  label %4.1f:1  accent %4.1f:1  inset %4.1f%%  "
                            + "content %4.1f%%  light %4.1f  %s",
                    preset, accented ? "*" : " ", width, height, cornersClear ? "ok" : "LEAK",
                    fullyOpaque * 100, cardArea * 100, clockContrast, labelContrast,
                    accentContrast, contentInset * 100, contentHeight * 100, edgeDelta,
                    passes() ? "PASS" : "FAIL");
        }
    }

    public static Report of(WidgetSpec spec) {
        Report report = new Report();
        report.preset = spec.preset;
        report.width = spec.width;
        report.height = spec.height;
        report.accented = spec.accented;

        Palette palette = spec.effectivePalette();
        int[] pixels = new Renderer().render(spec, "09:41", "MON 29 DEC", 62, 0);
        int w = spec.width;
        int h = spec.height;

        report.cornersClear = alpha(pixels, w, 0, 0) == 0
                && alpha(pixels, w, w - 1, 0) == 0
                && alpha(pixels, w, 0, h - 1) == 0
                && alpha(pixels, w, w - 1, h - 1) == 0;

        int drawn = 0;
        int interiorCount = 0;
        int interiorOpaque = 0;
        int padDevice = spec.padding;
        int cardTop = padDevice;
        int cardBottom = h - padDevice;
        int cardHeight = Math.max(1, cardBottom - cardTop);

        int contentTop = Integer.MAX_VALUE;
        int contentBottom = -1;
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                int c = pixels[y * w + x];
                int a = (c >>> 24) & 0xFF;
                if (a > 0) {
                    drawn++;
                }
                // the rim is legitimately soft; anything two pixels in must be rock solid
                boolean interior = deepInside(spec, x, y);
                if (interior) {
                    interiorCount++;
                    if (a == 255) {
                        interiorOpaque++;
                    }
                }
                if (interior && a == 255 && differs(c, backgroundAt(spec, palette, x, y))) {
                    if (y < contentTop) {
                        contentTop = y;
                    }
                    if (y > contentBottom) {
                        contentBottom = y;
                    }
                }
            }
        }
        report.fullyOpaque = interiorCount == 0 ? 0 : (double) interiorOpaque / interiorCount;
        report.cardArea = (double) drawn / (w * h);

        if (contentBottom >= contentTop) {
            double above = (double) (contentTop - cardTop) / cardHeight;
            double below = (double) (cardBottom - 1 - contentBottom) / cardHeight;
            report.contentInset = Math.min(above, below);
            report.contentHeight = (double) (contentBottom - contentTop + 1) / cardHeight;
        }

        int middleY = (cardTop + cardBottom) / 2;
        int middle = backgroundAt(spec, palette, w / 2, middleY);
        int lower = backgroundAt(spec, palette, w / 2, cardBottom - 1);
        report.clockContrast = contrast(palette.ink, middle);
        report.labelContrast = contrast(palette.dim, middle);
        report.accentContrast = contrast(palette.accent, lower);
        report.edgeDelta = bandLuminance(pixels, w, h, cardTop + 4, 3)
                - bandLuminance(pixels, w, h, cardBottom - 7, 3);
        return report;
    }

    /** Mean luminance of three rows, sampled across the card: the "is the light on top" check. */
    private static double bandLuminance(int[] pixels, int width, int height, int from, int rows) {
        double total = 0;
        int count = 0;
        for (int y = Math.max(0, from); y < Math.min(height, from + rows); y++) {
            for (int x = 2; x < width - 2; x++) {
                int c = pixels[y * width + x];
                if (((c >>> 24) & 0xFF) != 255) {
                    continue;
                }
                total += Palette.luminance(c & 0xFFFFFF);
                count++;
            }
        }
        return count == 0 ? 0 : total / count * 255.0;
    }

    /** Inside the card with a two-pixel margin, so the anti-aliased rim is never counted. */
    private static boolean deepInside(WidgetSpec spec, int x, int y) {
        for (int dy = -2; dy <= 2; dy++) {
            for (int dx = -2; dx <= 2; dx++) {
                if (!Renderer.insideCard(spec, x + dx, y + dy)) {
                    return false;
                }
            }
        }
        return true;
    }

    private static int alpha(int[] pixels, int width, int x, int y) {
        return (pixels[y * width + x] >>> 24) & 0xFF;
    }

    /**
     * True when a pixel is clearly not the material.
     *
     * <p>The threshold sits above the grain (+-3 levels) and above the gradient's own quantisation, so
     * only real content — type, the ring, the bar, the dots — counts.</p>
     */
    private static boolean differs(int pixel, int background) {
        int r = Math.abs(((pixel >> 16) & 0xFF) - ((background >> 16) & 0xFF));
        int g = Math.abs(((pixel >> 8) & 0xFF) - ((background >> 8) & 0xFF));
        int b = Math.abs((pixel & 0xFF) - (background & 0xFF));
        return r > 28 || g > 28 || b > 28;
    }

    /** The surface colour the material puts at a device pixel, for subtraction. */
    private static int backgroundAt(WidgetSpec spec, Palette palette, int x, int y) {
        int pad = spec.padding;
        double u = (double) (x - pad) / Math.max(1, spec.width - 2 * pad);
        double v = (double) (y - pad) / Math.max(1, spec.height - 2 * pad);
        return Material.background(palette, u, v, spec.accented ? 0 : spec.sheen,
                palette.isLight(), spec.accented);
    }

    /** WCAG relative-luminance contrast ratio: 1.0 for identical colours, 21.0 for black on white. */
    static double contrast(int a, int b) {
        double la = Palette.luminance(a);
        double lb = Palette.luminance(b);
        double lighter = Math.max(la, lb);
        double darker = Math.min(la, lb);
        return (lighter + 0.05) / (darker + 0.05);
    }
}
