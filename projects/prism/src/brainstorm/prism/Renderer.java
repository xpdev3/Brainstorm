package brainstorm.prism;

/**
 * Draws one widget frame.
 *
 * <p>No {@code android.graphics}, no {@code java.awt}, no libraries: a frame is an {@code int[]}
 * of ARGB pixels, which is what {@code Bitmap.createBitmap(pixels, w, h, ARGB_8888)} wants on the
 * phone and what {@link Prism} writes to a PNG on the desktop. Edges are anti-aliased by drawing
 * at 3x and averaging down, so one code path covers every size and density.</p>
 *
 * <p>Since the premium pass the card is built in three layers: the {@link Material} surface (ramp,
 * bloom, sheen), the content (seven-segment clock, {@link Strokes} type, a ring or a bar), and two
 * finishing passes at final resolution — the one-pixel light/dark edge and the grain. That split is
 * what lets {@link Audit} subtract the material and measure only what was actually drawn.</p>
 */
public final class Renderer {

    /** Supersampling factor: draw big, average down, get clean edges at any size. */
    public static final int SUPERSAMPLE = 3;

    private static final int WHITE = 0xFFFFFF;
    private static final int BLACK = 0x000000;

    /**
     * Renders a frame.
     *
     * @param spec     the look
     * @param time     "09:41" — digits and colons are drawn as segments, anything else as text
     * @param date     "MON 29 DEC", the label under the clock
     * @param progress 0..100 for the ring and the bar (battery, steps — the caller decides)
     * @param page     which page of {@code spec.pages} to draw: 0 clock, 1 insight
     * @return width*height ARGB pixels, transparent outside the card (plus its short shadow)
     */
    public int[] render(WidgetSpec spec, String time, String date, int progress, int page) {
        int s = SUPERSAMPLE;
        Canvas canvas = new Canvas(spec.width * s, spec.height * s);

        int pad = spec.padding * s;
        int x0 = pad;
        int y0 = pad;
        int x1 = canvas.width - pad;
        int y1 = canvas.height - pad;

        canvas.card(x0, y0, x1, y1, spec.corner * s);

        Palette palette = spec.effectivePalette();
        boolean light = palette.isLight();
        boolean flat = spec.accented;
        double sheen = flat ? 0 : spec.sheen;

        int cardW = Math.max(1, x1 - x0);
        int cardH = Math.max(1, y1 - y0);
        for (int y = y0; y < y1; y++) {
            double v = (double) (y - y0) / cardH;
            for (int x = x0; x < x1; x++) {
                double u = (double) (x - x0) / cardW;
                canvas.set(x, y, Material.background(palette, u, v, sheen, light, flat));
            }
        }

        // one design pixel: every measurement below is authored against a 320 px wide widget
        double unit = s * spec.width / 320.0;
        int inset = (int) Math.round(26 * unit);
        Box box = new Box(x0 + inset, y0 + inset, x1 - inset, y1 - inset);
        Footer footer = footer(spec, unit, box, page);

        if (page == 1) {
            drawInsightPage(canvas, spec, palette, date, time, progress, box, footer, unit);
        } else {
            drawClockPage(canvas, spec, palette, time, date, progress, box, footer, unit);
        }

        if (footer.dots) {
            drawDots(canvas, palette, page, spec.pages, spec.height < spec.width, box,
                    footer.dotsY, footer.dotsR);
        }

        int[] out = canvas.downsample(spec.width, spec.height, s);
        Material.edge(out, spec.width, spec.height, light, flat ? 0.55 : 1.0);
        if (!flat && spec.grain > 0) {
            Material.grain(out, spec.width, spec.height, spec.grain);
        }
        if (spec.shadow > 0) {
            Material.shadow(out, spec.width, spec.height, spec.shadow, spec.padding);
        }
        return out;
    }

    // -- layout ---------------------------------------------------------------

    /** The content box: the card minus its inner margin, in supersampled pixels. */
    private static final class Box {
        final int x0;
        final int y0;
        final int x1;
        final int y1;

        Box(int x0, int y0, int x1, int y1) {
            this.x0 = x0;
            this.y0 = y0;
            this.x1 = x1;
            this.y1 = y1;
        }

        int width() {
            return x1 - x0;
        }

        int height() {
            return y1 - y0;
        }

        double centreX() {
            return (x0 + x1) / 2.0;
        }
    }

    /** What the bottom of the card reserves: the page dots and, on the square card, the bar. */
    private static final class Footer {
        boolean dots;
        double dotsR;
        double dotsY;
        boolean bar;
        double barH;
        double barY;
        int contentBottom;
    }

    private Footer footer(WidgetSpec spec, double unit, Box box, int page) {
        Footer footer = new Footer();
        footer.contentBottom = box.y1;

        if (spec.showDots && spec.pages > 1) {
            footer.dots = true;
            footer.dotsR = 3.2 * unit;
            footer.dotsY = footer.contentBottom - footer.dotsR * 1.1;
            footer.contentBottom = (int) Math.round(footer.dotsY - footer.dotsR * 2.2);
        }
        // the ring is the progress on the wide card and on the insight page; the bar is the clock
        // page's own furniture, so only that page reserves room for it
        boolean wide = spec.height < spec.width;
        if (spec.showBar && !wide && page == 0) {
            footer.bar = true;
            footer.barH = 7 * unit;
            footer.barY = footer.contentBottom - footer.barH * 1.5;
            footer.contentBottom = (int) Math.round(footer.barY - footer.barH * 1.2);
        }
        return footer;
    }

    // -- page 0: the clock ----------------------------------------------------

    private void drawClockPage(Canvas canvas, WidgetSpec spec, Palette palette, String time, String date,
                               int progress, Box box, Footer footer, double unit) {
        boolean wide = spec.height < spec.width;
        if (wide) {
            double column = box.width() * 0.52;
            double ringRadius = Math.min(box.height() * 0.36, (box.width() - column) * 0.46);
            drawClockColumn(canvas, spec, palette, time, date, box.x0, box.x1, box.y0,
                    footer.contentBottom, column, unit, true);
            double ringX = box.x1 - ringRadius - 2 * unit;
            double ringY = (box.y0 + footer.contentBottom) / 2.0;
            drawRing(canvas, palette, progress, ringX, ringY, ringRadius, ringRadius * 0.24,
                    trackColour(palette, spec, ringX, ringY, box, 0.16));
        } else {
            drawClockColumn(canvas, spec, palette, time, date, box.x0, box.x1, box.y0,
                    footer.contentBottom, box.width(), unit, false);
        }

        if (footer.bar) {
            drawBar(canvas, spec, palette, progress, box.x0, box.x1, footer.barY, footer.barH,
                    palette.isLight());
        }
    }

    /** The seven-segment clock with its tracked date label; centred, or left-aligned on a wide card. */
    private void drawClockColumn(Canvas canvas, WidgetSpec spec, Palette palette, String time,
                                 String date, int x0, int x1, int top, int bottom, double column,
                                 double unit, boolean leftAligned) {
        int available = Math.max(1, bottom - top);
        double digitHeight = Math.min(available * 0.52, column * 0.34);
        boolean hasDate = spec.showDate && date != null && !date.isEmpty();
        double dateCap = 10.5 * unit;
        double dateGap = digitHeight * 0.20;
        double blockHeight = digitHeight + (hasDate ? dateGap + dateCap : 0);

        // measure the clock
        double[] cells = new double[time.length()];
        double total = 0;
        for (int i = 0; i < time.length(); i++) {
            char c = time.charAt(i);
            if (c >= '0' && c <= '9') {
                cells[i] = digitHeight * (c == '1' ? 0.30 : 0.60);
            } else {
                cells[i] = digitHeight * 0.20;
            }
            total += cells[i];
        }
        double gap = digitHeight * 0.11;
        total += Math.max(0, time.length() - 1) * gap;

        double startX = leftAligned ? x0 : x0 + (column - total) / 2.0;
        double top_ = top + Math.max(0, (available - blockHeight) / 2.0);
        double x = startX;
        for (int i = 0; i < time.length(); i++) {
            char c = time.charAt(i);
            double thickness = digitHeight * spec.weight;
            if (c >= '0' && c <= '9') {
                drawDigit(canvas, c - '0', x, top_, cells[i], digitHeight, thickness, palette.ink);
            } else if (c == ':' || c == '.') {
                drawColon(canvas, x, top_, cells[i], digitHeight, thickness, palette.ink);
            }
            x += cells[i] + gap;
        }

        if (hasDate) {
            double baseline = top_ + digitHeight + dateGap + dateCap;
            double weight = Math.max(1.5 * unit, dateCap * 0.155);
            if (leftAligned) {
                tracked(canvas, date, startX, baseline, dateCap, weight, spec.tracking, palette.dim);
            } else {
                trackedCentred(canvas, date, x0 + column / 2.0, baseline, dateCap, weight,
                        spec.tracking, palette.dim);
            }
        }
    }

    // -- page 1: the insight --------------------------------------------------

    private void drawInsightPage(Canvas canvas, WidgetSpec spec, Palette palette, String big,
                                 String small, int progress, Box box, Footer footer, double unit) {
        boolean wide = spec.height < spec.width;
        if (wide) {
            double column = box.width() * 0.52;
            double ringRadius = Math.min(box.height() * 0.35, (box.width() - column) * 0.46);
            double ringX = box.x1 - ringRadius - 2 * unit;
            double ringY = (box.y0 + footer.contentBottom) / 2.0;

            double bigCap = Math.min(box.height() * 0.185, column * 0.14);
            double smallCap = bigCap * 0.52;
            double blockHeight = bigCap + (small != null && !small.isEmpty() ? bigCap * 0.5 + smallCap : 0);
            double baseline = box.y0 + (footer.contentBottom - box.y0 - blockHeight) / 2.0 + bigCap;
            tracked(canvas, big, box.x0, baseline, bigCap, Math.max(1.6 * unit, bigCap * 0.15),
                    spec.tracking, palette.ink);
            if (small != null && !small.isEmpty()) {
                tracked(canvas, small, box.x0, baseline + bigCap * 0.5 + smallCap, smallCap,
                        Math.max(1.3 * unit, smallCap * 0.16), spec.tracking, palette.dim);
            }
            drawRing(canvas, palette, progress, ringX, ringY, ringRadius, ringRadius * 0.21,
                    trackColour(palette, spec, ringX, ringY, box, 0.16));
            return;
        }

        double bigCap = 10.5 * unit;
        double smallCap = bigCap * 0.82;
        boolean hasSmall = small != null && !small.isEmpty();
        double radius = Math.min(box.width(), footer.contentBottom - box.y0) * 0.245;
        double groupHeight = radius * 2 + bigCap * 2.5 + (hasSmall ? smallCap * 2.6 : 0);
        double top = box.y0 + Math.max(0, (footer.contentBottom - box.y0 - groupHeight) / 2.0);
        double ringY = top + radius;
        double ringX = box.centreX();
        drawRing(canvas, palette, progress, ringX, ringY, radius, radius * 0.17,
                trackColour(palette, spec, ringX, ringY, box, 0.16));

        double labelBaseline = ringY + radius + bigCap * 2.5;
        trackedCentred(canvas, big, ringX, labelBaseline, bigCap,
                Math.max(1.5 * unit, bigCap * 0.15), spec.tracking, palette.ink);
        if (hasSmall) {
            trackedCentred(canvas, small, ringX, labelBaseline + smallCap * 1.6, smallCap,
                    Math.max(1.2 * unit, smallCap * 0.16), spec.tracking, palette.dim);
        }
    }

    // -- furniture ------------------------------------------------------------

    /** The progress ring: a dim track, then a gradient sweep with round caps, then the number. */
    private void drawRing(Canvas canvas, Palette palette, int progress, double cx, double cy,
                          double radius, double thickness, int trackColour) {
        canvas.arc(cx, cy, radius, thickness, -90, 270, trackColour, trackColour, false);

        int clamped = Math.max(0, Math.min(100, progress));
        double sweep = 360.0 * clamped / 100.0;
        if (sweep >= 1.0) {
            canvas.arc(cx, cy, radius, thickness, -90, -90 + sweep, palette.accent, palette.accent2,
                    true);
        }
        drawRingNumber(canvas, clamped, cx, cy, radius, thickness, palette);
    }

    /**
     * The number inside the ring.
     *
     * <p>The ring is the percentage; repeating a "%" beside the number pushed it out through the
     * stroke on the wide card. So the number stands alone, and it is sized to the hole it has to fit
     * — "62" gets a large figure, "100" gets a smaller one, and neither ever touches the ring.</p>
     */
    private void drawRingNumber(Canvas canvas, int value, double cx, double cy, double radius,
                                double thickness, Palette palette) {
        String digits = Integer.toString(value);
        double units = 0;
        for (int i = 0; i < digits.length(); i++) {
            units += Strokes.advance(digits.charAt(i));
        }
        units += 0.35 * Math.max(0, digits.length() - 1);
        double inner = 2 * radius - thickness;
        double capH = Math.min(radius * 0.66, inner * 0.54 * Strokes.CELL_H / units);
        double baseline = cy + capH / 2.0;
        trackedCentred(canvas, digits, cx, baseline, capH, Math.max(1.2, capH * 0.145), 0.35,
                palette.ink);
    }

    /** A slim bar: a sunken groove, a soft glow under the fill, then the gradient fill itself. */
    private void drawBar(Canvas canvas, WidgetSpec spec, Palette palette, int progress, double x0,
                         double x1, double centreY, double height, boolean light) {
        double radius = height / 2.0;
        int groove = blend(palette.backgroundBottom, palette.ink, light ? 0.10 : 0.14);
        int grooveDeep = blend(palette.backgroundBottom, palette.ink, light ? 0.16 : 0.09);
        canvas.capsuleGradient(x0 + radius, centreY, x1 - radius, centreY, radius, groove, grooveDeep);
        // a hairline of shade along the top inside edge: the groove reads as pressed in
        canvas.capsuleAlpha(x0 + radius, centreY - radius * 0.62, x1 - radius,
                centreY - radius * 0.62, radius * 0.34, BLACK, light ? 0.06 : 0.22);

        int clamped = Math.max(0, Math.min(100, progress));
        if (clamped == 0) {
            return;
        }
        double end = x0 + (x1 - x0) * (clamped / 100.0);
        end = Math.max(x0 + radius, Math.min(x1 - radius, end));
        canvas.capsuleAlpha(x0 + radius, centreY, end, centreY, radius * 1.75, palette.accent, 0.07);
        canvas.capsuleAlpha(x0 + radius, centreY, end, centreY, radius * 1.25, palette.accent, 0.10);
        canvas.capsuleGradient(x0 + radius, centreY, end, centreY, radius, palette.accent,
                palette.accent2);
    }

    /** Two pages: the active one is a pill, the rest are dots — the iOS page control, at widget scale. */
    private void drawDots(Canvas canvas, Palette palette, int page, int count, boolean leftAligned,
                          Box box, double y, double radius) {
        int dots = Math.max(2, count);
        double pillWidth = radius * 3.4;
        double gap = radius * 3.0;
        double total = pillWidth + (dots - 1) * (radius * 2 + gap);
        // on a wide card the dots hang off the left edge of the text column; on a square one they
        // sit centred, where the eye expects a page control
        double x = leftAligned ? box.x0 : box.centreX() - total / 2.0;
        for (int i = 0; i < dots; i++) {
            if (i == page) {
                canvas.capsule(x + radius, y, x + pillWidth - radius, y, radius, palette.accent);
                x += pillWidth + gap;
            } else {
                canvas.capsuleAlpha(x + radius, y, x + radius, y, radius, palette.dim, 0.55);
                x += radius * 2 + gap;
            }
        }
    }

    /** The local background behind a piece of furniture, so its track never fights the bloom. */
    private int trackColour(Palette palette, WidgetSpec spec, double x, double y, Box box,
                            double amount) {
        double u = (x - box.x0) / Math.max(1, box.width());
        double v = (y - box.y0) / Math.max(1, box.height());
        int behind = Material.background(palette, clamp01(u), clamp01(v),
                spec.accented ? 0 : spec.sheen, palette.isLight(), spec.accented);
        return blend(behind, palette.ink, amount);
    }

    // -- type -----------------------------------------------------------------

    /** Draws tracked capitals from {@link Strokes}, baseline at {@code baseline}. */
    static void tracked(Canvas canvas, String text, double x, double baseline, double capHeight,
                        double weight, double tracking, int colour) {
        if (text == null || text.isEmpty()) {
            return;
        }
        String upper = text.toUpperCase();
        double scale = capHeight / Strokes.CELL_H;
        double radius = Math.max(0.55, weight / 2.0);
        double cursor = x;
        for (int i = 0; i < upper.length(); i++) {
            char glyph = upper.charAt(i);
            double[][] polylines = Strokes.paths(glyph);
            for (double[] line : polylines) {
                for (int p = 0; p + 3 < line.length; p += 2) {
                    double ax = cursor + line[p] * scale;
                    double ay = baseline - (Strokes.CELL_H - line[p + 1]) * scale;
                    double bx = cursor + line[p + 2] * scale;
                    double by = baseline - (Strokes.CELL_H - line[p + 3]) * scale;
                    canvas.capsule(ax, ay, bx, by, radius, colour);
                }
                if (line.length == 2) {
                    // a one-point glyph (a full stop) is a dot, not a segment
                    canvas.disc(cursor + line[0] * scale,
                            baseline - (Strokes.CELL_H - line[1]) * scale, radius * 1.15, colour);
                }
            }
            cursor += (Strokes.advance(glyph) + tracking) * scale;
        }
    }

    static void trackedCentred(Canvas canvas, String text, double cx, double baseline,
                               double capHeight, double weight, double tracking, int colour) {
        double width = Strokes.width(text, capHeight, tracking);
        tracked(canvas, text, cx - width / 2.0, baseline, capHeight, weight, tracking, colour);
    }

    /**
     * Rasterises one line of tracked type into its own transparent bitmap.
     *
     * <p>The contact sheet and the preview's captions want the same face the widget uses. Returning
     * pixels keeps {@link Canvas} private.</p>
     */
    public static int[] caption(String text, int width, int height, double capHeight,
                                double tracking, int colour) {
        Canvas canvas = new Canvas(width, height);
        canvas.open();
        trackedCentred(canvas, text, width / 2.0, (height + capHeight) / 2.0, capHeight,
                Math.max(1.0, capHeight * 0.10), tracking, colour);
        return canvas.paintedRgba();
    }

    // -- seven-segment clock --------------------------------------------------

    /** One seven-segment digit; each lit segment is a rounded capsule. */
    private void drawDigit(Canvas canvas, int digit, double x, double y, double w, double h,
                           double thickness, int colour) {
        double half = Math.max(0.5, thickness / 2.0);
        double mx = x + w / 2.0;
        double my = y + h / 2.0;
        boolean[] on = SEGMENTS[digit % 10];
        for (int segment = 0; segment < 7; segment++) {
            if (!on[segment]) {
                continue;
            }
            switch (segment) {
                case 0:                                     // a: top
                    canvas.capsule(x + half, y + half, x + w - half, y + half, half, colour);
                    break;
                case 1:                                     // b: upper right
                    canvas.capsule(x + w - half, y + half, x + w - half, my, half, colour);
                    break;
                case 2:                                     // c: lower right
                    canvas.capsule(x + w - half, my, x + w - half, y + h - half, half, colour);
                    break;
                case 3:                                     // d: bottom
                    canvas.capsule(x + half, y + h - half, x + w - half, y + h - half, half, colour);
                    break;
                case 4:                                     // e: lower left
                    canvas.capsule(x + half, my, x + half, y + h - half, half, colour);
                    break;
                case 5:                                     // f: upper left
                    canvas.capsule(x + half, y + half, x + half, my, half, colour);
                    break;
                default:                                    // g: middle
                    canvas.capsule(x + half, my, x + w - half, my, half, colour);
                    break;
            }
        }
    }

    private void drawColon(Canvas canvas, double x, double y, double w, double h, double thickness,
                           int colour) {
        double r = Math.max(1.0, thickness * 0.40);
        double cx = x + w / 2.0;
        canvas.disc(cx, y + h * 0.34, r, colour);
        canvas.disc(cx, y + h * 0.72, r, colour);
    }

    // -- colour ---------------------------------------------------------------

    public static int lerp(int from, int to, double t) {
        double clamped = Math.max(0, Math.min(1, t));
        int r = (int) Math.round(((from >> 16) & 0xFF) * (1 - clamped)
                + ((to >> 16) & 0xFF) * clamped);
        int g = (int) Math.round(((from >> 8) & 0xFF) * (1 - clamped)
                + ((to >> 8) & 0xFF) * clamped);
        int b = (int) Math.round((from & 0xFF) * (1 - clamped) + (to & 0xFF) * clamped);
        return (r << 16) | (g << 8) | b;
    }

    public static int blend(int under, int over, double amount) {
        return lerp(under, over, amount);
    }

    private static double clamp01(double value) {
        return value < 0 ? 0 : (value > 1 ? 1 : value);
    }

    // -- the canvas -----------------------------------------------------------

    /**
     * A supersampled buffer plus the mask everything is clipped to.
     *
     * <p>Kept private and dumb: shapes in, pixels out. Nothing here knows what a widget is.</p>
     */
    static final class Canvas {

        final int width;
        final int height;
        private final int[] px;          // 0xRRGGBB, only meaningful where mask is true
        private final boolean[] mask;

        Canvas(int width, int height) {
            this.width = width;
            this.height = height;
            this.px = new int[width * height];
            this.mask = new boolean[width * height];
        }

        /** Unmasks everything: used for standalone captions, never for a widget. */
        void open() {
            for (int i = 0; i < mask.length; i++) {
                mask[i] = true;
            }
        }

        void card(int x0, int y0, int x1, int y1, int radius) {
            for (int y = Math.max(0, y0); y < Math.min(height, y1); y++) {
                for (int x = Math.max(0, x0); x < Math.min(width, x1); x++) {
                    if (roundedRectContains(x, y, x0, y0, x1, y1, radius)) {
                        mask[y * width + x] = true;
                    }
                }
            }
        }

        void set(int x, int y, int colour) {
            put(x, y, colour);
        }

        void capsule(double ax, double ay, double bx, double by, double radius, int colour) {
            capsuleGradient(ax, ay, bx, by, radius, colour, colour);
        }

        /** A capsule whose colour runs from {@code from} at the start to {@code to} at the end. */
        void capsuleGradient(double ax, double ay, double bx, double by, double radius, int from,
                             int to) {
            double dx = bx - ax;
            double dy = by - ay;
            double lengthSquared = dx * dx + dy * dy;
            int minX = (int) Math.floor(Math.min(ax, bx) - radius);
            int maxX = (int) Math.ceil(Math.max(ax, bx) + radius);
            int minY = (int) Math.floor(Math.min(ay, by) - radius);
            int maxY = (int) Math.ceil(Math.max(ay, by) + radius);
            boolean flat = from == to;
            for (int y = Math.max(0, minY); y < Math.min(height, maxY); y++) {
                for (int x = Math.max(0, minX); x < Math.min(width, maxX); x++) {
                    double pxc = x + 0.5;
                    double pyc = y + 0.5;
                    double t = lengthSquared == 0 ? 0
                            : ((pxc - ax) * dx + (pyc - ay) * dy) / lengthSquared;
                    t = Math.max(0, Math.min(1, t));
                    double nx = ax + dx * t;
                    double ny = ay + dy * t;
                    if ((pxc - nx) * (pxc - nx) + (pyc - ny) * (pyc - ny) <= radius * radius) {
                        put(x, y, flat ? from : lerp(from, to, t));
                    }
                }
            }
        }

        /** An alpha-blended capsule: glows, grooves, faded dots. */
        void capsuleAlpha(double ax, double ay, double bx, double by, double radius, int colour,
                          double alpha) {
            double dx = bx - ax;
            double dy = by - ay;
            double lengthSquared = dx * dx + dy * dy;
            int minX = (int) Math.floor(Math.min(ax, bx) - radius);
            int maxX = (int) Math.ceil(Math.max(ax, bx) + radius);
            int minY = (int) Math.floor(Math.min(ay, by) - radius);
            int maxY = (int) Math.ceil(Math.max(ay, by) + radius);
            for (int y = Math.max(0, minY); y < Math.min(height, maxY); y++) {
                for (int x = Math.max(0, minX); x < Math.min(width, maxX); x++) {
                    double pxc = x + 0.5;
                    double pyc = y + 0.5;
                    double t = lengthSquared == 0 ? 0
                            : ((pxc - ax) * dx + (pyc - ay) * dy) / lengthSquared;
                    t = Math.max(0, Math.min(1, t));
                    double nx = ax + dx * t;
                    double ny = ay + dy * t;
                    if ((pxc - nx) * (pxc - nx) + (pyc - ny) * (pyc - ny) <= radius * radius) {
                        blendPixel(x, y, colour, alpha);
                    }
                }
            }
        }

        void disc(double cx, double cy, double radius, int colour) {
            int minX = (int) Math.floor(cx - radius);
            int maxX = (int) Math.ceil(cx + radius);
            int minY = (int) Math.floor(cy - radius);
            int maxY = (int) Math.ceil(cy + radius);
            for (int y = Math.max(0, minY); y < Math.min(height, maxY); y++) {
                for (int x = Math.max(0, minX); x < Math.min(width, maxX); x++) {
                    double dx = x + 0.5 - cx;
                    double dy = y + 0.5 - cy;
                    if (dx * dx + dy * dy <= radius * radius) {
                        put(x, y, colour);
                    }
                }
            }
        }

        /**
         * A ring segment, angles in degrees with 0 at three o'clock and the sweep running clockwise.
         *
         * @param caps true to round both ends off with a disc in the colour at that end
         */
        void arc(double cx, double cy, double radius, double thickness, double start, double end,
                 int from, int to, boolean caps) {
            double half = thickness / 2.0;
            double span = end - start;
            if (span == 0) {
                return;
            }
            int minX = (int) Math.floor(cx - radius - half);
            int maxX = (int) Math.ceil(cx + radius + half);
            int minY = (int) Math.floor(cy - radius - half);
            int maxY = (int) Math.ceil(cy + radius + half);
            for (int y = Math.max(0, minY); y < Math.min(height, maxY); y++) {
                for (int x = Math.max(0, minX); x < Math.min(width, maxX); x++) {
                    double dx = x + 0.5 - cx;
                    double dy = y + 0.5 - cy;
                    double distance = Math.sqrt(dx * dx + dy * dy);
                    if (Math.abs(distance - radius) > half) {
                        continue;
                    }
                    double angle = Math.toDegrees(Math.atan2(dy, dx));
                    double relative = angle - start;
                    while (relative < 0) {
                        relative += 360;
                    }
                    while (relative >= 360) {
                        relative -= 360;
                    }
                    if (relative > Math.abs(span)) {
                        continue;
                    }
                    double t = Math.abs(span) < 1e-9 ? 0 : relative / Math.abs(span);
                    put(x, y, from == to ? from : lerp(from, to, t));
                }
            }
            if (caps) {
                double startAngle = Math.toRadians(start);
                double endAngle = Math.toRadians(end);
                disc(cx + Math.cos(startAngle) * radius, cy + Math.sin(startAngle) * radius, half, from);
                disc(cx + Math.cos(endAngle) * radius, cy + Math.sin(endAngle) * radius, half, to);
            }
        }

        private void blendPixel(int x, int y, int colour, double alpha) {
            int index = y * width + x;
            if (!mask[index]) {
                return;
            }
            px[index] = blend(px[index], colour, alpha);
        }

        private void put(int x, int y, int colour) {
            int index = y * width + x;
            if (mask[index]) {
                px[index] = colour;
            }
        }

        /** Opaque where painted, transparent where not: for captions. */
        int[] paintedRgba() {
            int[] out = new int[px.length];
            for (int i = 0; i < px.length; i++) {
                out[i] = px[i] == 0 ? 0 : (0xFF000000 | px[i]);
            }
            return out;
        }

        /**
         * Averages each sxs block. Colour is averaged over in-card samples only and coverage
         * becomes alpha, so a rounded corner fades out instead of darkening towards black.
         */
        int[] downsample(int outWidth, int outHeight, int s) {
            int[] out = new int[outWidth * outHeight];
            int samples = s * s;
            for (int y = 0; y < outHeight; y++) {
                for (int x = 0; x < outWidth; x++) {
                    int r = 0;
                    int g = 0;
                    int b = 0;
                    int inside = 0;
                    for (int dy = 0; dy < s; dy++) {
                        int rowStart = (y * s + dy) * width + x * s;
                        for (int dx = 0; dx < s; dx++) {
                            int index = rowStart + dx;
                            if (mask[index]) {
                                int c = px[index];
                                r += (c >> 16) & 0xFF;
                                g += (c >> 8) & 0xFF;
                                b += c & 0xFF;
                                inside++;
                            }
                        }
                    }
                    if (inside == 0) {
                        out[y * outWidth + x] = 0;
                    } else {
                        int alpha = (int) Math.round(255.0 * inside / samples);
                        out[y * outWidth + x] = (alpha << 24)
                                | ((r / inside) << 16) | ((g / inside) << 8) | (b / inside);
                    }
                }
            }
            return out;
        }
    }

    /** True when a device pixel is inside the card, corners included. */
    public static boolean insideCard(WidgetSpec spec, int x, int y) {
        return roundedRectContains(x, y, spec.padding, spec.padding,
                spec.width - spec.padding, spec.height - spec.padding, spec.corner);
    }

    static boolean roundedRectContains(int x, int y, int x0, int y0, int x1, int y1,
                                       int radius) {
        double cx = x + 0.5;
        double cy = y + 0.5;
        double r = Math.max(0, radius);
        double nearestX = Math.max(x0 + r, Math.min(cx, x1 - r));
        double nearestY = Math.max(y0 + r, Math.min(cy, y1 - r));
        double dx = cx - nearestX;
        double dy = cy - nearestY;
        return dx * dx + dy * dy <= r * r
                || (cx >= x0 && cx <= x1 && cy >= y0 + r && cy <= y1 - r)
                || (cy >= y0 && cy <= y1 && cx >= x0 + r && cx <= x1 - r);
    }

    // -- seven-segment table --------------------------------------------------

    /** SEGMENTS[digit][segment] — a, b, c, d, e, f, g. One row per digit. */
    private static final boolean[][] SEGMENTS = new boolean[10][7];

    static {
        set(0, 0, 1, 2, 3, 4, 5);
        set(1, 1, 2);
        set(2, 0, 1, 6, 4, 3);
        set(3, 0, 1, 6, 2, 3);
        set(4, 5, 6, 1, 2);
        set(5, 0, 5, 6, 2, 3);
        set(6, 0, 5, 6, 4, 2, 3);
        set(7, 0, 1, 2);
        set(8, 0, 1, 2, 3, 4, 5, 6);
        set(9, 0, 1, 2, 3, 5, 6);
    }

    private static void set(int digit, int... segments) {
        for (int segment : segments) {
            SEGMENTS[digit][segment] = true;
        }
    }
}
