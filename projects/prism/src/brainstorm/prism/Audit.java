package brainstorm.prism;

/**
 * Measures a rendered frame instead of trusting it.
 *
 * <p>Every claim a widget makes is checkable on its own pixels: the corners are transparent, the
 * card is opaque, the labels pass a contrast bar, and nothing is drawn into the edge. This class
 * renders through {@link Renderer} and reports those numbers, so a palette or layout change that
 * quietly breaks one of them shows up as a failed line rather than a screenshot someone has to
 * squint at.</p>
 */
public final class Audit {

    /** WCAG AA for large text; the clock is large, the labels are not, so they get the stricter 4.5. */
    public static final double MIN_LABEL_CONTRAST = 4.5;
    /** The clock is display type: 3:1 would be legal, 7:1 keeps it readable in sunlight. */
    public static final double MIN_CLOCK_CONTRAST = 7.0;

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
        public double clockHeight;       // clock height as a fraction of the card height

        public boolean passes() {
            return cornersClear
                    && fullyOpaque >= 0.999
                    && clockContrast >= MIN_CLOCK_CONTRAST
                    && labelContrast >= MIN_LABEL_CONTRAST
                    && accentContrast >= 3.0
                    && contentInset >= 0.01;
        }

        public String line() {
            return String.format("%-10s %3dx%-3d  corners %-4s  solid %5.1f%%  card %4.1f%%  "
                            + "ink %4.1f:1  label %4.1f:1  accent %4.1f:1  inset %4.1f%%  "
                            + "content %4.1f%%  %s",
                    preset, width, height, cornersClear ? "ok" : "LEAK", fullyOpaque * 100,
                    cardArea * 100, clockContrast, labelContrast, accentContrast,
                    contentInset * 100, clockHeight * 100, passes() ? "PASS" : "FAIL");
        }
    }

    public static Report of(WidgetSpec spec) {
        Report report = new Report();
        report.preset = spec.preset;
        report.width = spec.width;
        report.height = spec.height;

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
                if (interior && a == 255 && differs(c, backgroundAt(spec, y, cardTop, cardHeight))) {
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
            report.clockHeight = (double) (contentBottom - contentTop + 1) / cardHeight;
        }

        int middle = backgroundAt(spec, (cardTop + cardBottom) / 2, cardTop, cardHeight);
        int lower = backgroundAt(spec, cardBottom - 1, cardTop, cardHeight);
        report.clockContrast = contrast(spec.palette.ink, middle);
        report.labelContrast = contrast(spec.palette.dim, middle);
        report.accentContrast = contrast(spec.palette.accent, lower);
        return report;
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
     * True when a pixel is clearly not the background ramp.
     *
     * <p>The threshold sits above the 6% white rim (about 15 levels on a dark card) and above the
     * gradient's own quantisation, so only real content — type, the bar, the dots — counts.</p>
     */
    private static boolean differs(int pixel, int background) {
        int r = Math.abs(((pixel >> 16) & 0xFF) - ((background >> 16) & 0xFF));
        int g = Math.abs(((pixel >> 8) & 0xFF) - ((background >> 8) & 0xFF));
        int b = Math.abs((pixel & 0xFF) - (background & 0xFF));
        return r > 28 || g > 28 || b > 28;
    }

    private static int backgroundAt(WidgetSpec spec, int y, int cardTop, int cardHeight) {
        double t = (double) (y - cardTop) / cardHeight;
        return Renderer.lerp(spec.palette.backgroundTop, spec.palette.backgroundBottom, t);
    }

    /** WCAG relative-luminance contrast ratio: 1.0 for identical colours, 21.0 for black on white. */
    static double contrast(int a, int b) {
        double la = luminance(a);
        double lb = luminance(b);
        double lighter = Math.max(la, lb);
        double darker = Math.min(la, lb);
        return (lighter + 0.05) / (darker + 0.05);
    }

    private static double luminance(int colour) {
        return 0.2126 * channel((colour >> 16) & 0xFF)
                + 0.7152 * channel((colour >> 8) & 0xFF)
                + 0.0722 * channel(colour & 0xFF);
    }

    private static double channel(int value) {
        double c = value / 255.0;
        return c <= 0.03928 ? c / 12.92 : Math.pow((c + 0.055) / 1.055, 2.4);
    }
}
