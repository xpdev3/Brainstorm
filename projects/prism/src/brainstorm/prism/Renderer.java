package brainstorm.prism;

/**
 * Draws one widget frame.
 *
 * <p>No {@code android.graphics}, no {@code java.awt}, no libraries: a frame is an {@code int[]}
 * of ARGB pixels, which is what {@code Bitmap.createBitmap(pixels, w, h, ARGB_8888)} wants on the
 * phone and what {@link Prism} writes to a PNG on the desktop. Edges are anti-aliased by drawing
 * at 3x and averaging down, so one code path covers every size and density.</p>
 *
 * <p>Everything is clipped to the card's rounded rectangle, so a shape that overruns a rounded
 * corner gets cut by the corner rather than punching through it. Alpha comes from the card, not
 * from the paint: pixels inside are opaque, pixels outside are transparent, and the downsample
 * turns that hard edge into a soft one.</p>
 */
public final class Renderer {

    /** Supersampling factor: draw big, average down, get clean edges at any size. */
    public static final int SUPERSAMPLE = 3;

    /**
     * Renders a frame.
     *
     * @param spec     the look
     * @param time     "09:41" — digits and colons are drawn as segments, anything else as text
     * @param date     "MON 29 DEC", the label under the clock
     * @param progress 0..100 for the bar (battery, steps — the caller decides)
     * @param page     which page of {@code spec.pages} to draw: 0 clock, 1 detail
     * @return width*height ARGB pixels, transparent outside the card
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

        // background: a vertical ramp, clipped by the card
        int cardHeight = Math.max(1, y1 - y0);
        for (int y = y0; y < y1; y++) {
            double t = (double) (y - y0) / cardHeight;
            int colour = lerp(spec.palette.backgroundTop, spec.palette.backgroundBottom, t);
            canvas.row(y, x0, x1, colour);
        }

        // hairline inside the edge, so the card keeps a rim on any wallpaper
        canvas.rim(0xFFFFFF, 0.06, Math.max(1, s / 2));

        int inner = (int) Math.round((x1 - x0) * 0.10);
        int cx0 = x0 + inner;
        int cx1 = x1 - inner;
        int cy0 = y0 + inner;
        int cy1 = y1 - inner;

        if (page == 1) {
            drawDetailPage(canvas, spec, date, time, progress, cx0, cy0, cx1, cy1, s);
        } else {
            drawClockPage(canvas, spec, time, date, progress, cx0, cy0, cx1, cy1, s);
        }

        if (spec.pages > 1 && spec.showDots) {
            drawDots(canvas, spec, page, cx0, cx1, footer(spec, cx0, cx1, cy0, cy1, s), s);
        }

        return canvas.downsample(spec.width, spec.height, s);
    }

    // -- pages ---------------------------------------------------------------

    /** Shared bottom furniture: a bar, page dots, and the space they reserve. */
    private static final class Footer {
        int barHeight;
        double barCentre;
        double dotsCentre;
        double dotsRadius;
        int contentBottom;      // nothing may be drawn below this
    }

    private Footer footer(WidgetSpec spec, int cx0, int cx1, int cy0, int cy1, int s) {
        Footer footer = new Footer();
        int cardH = cy1 - cy0;
        footer.contentBottom = cy1;

        if (spec.showDots && spec.pages > 1) {
            footer.dotsRadius = Math.max(3, 2 * s);
            footer.dotsCentre = footer.contentBottom - footer.dotsRadius * 3.0;
            footer.contentBottom = (int) Math.round(footer.dotsCentre - footer.dotsRadius * 2.0);
        }
        if (spec.showBar) {
            footer.barHeight = Math.max(3 * s, (int) Math.round(cardH * 0.05));
            footer.barCentre = footer.contentBottom - footer.barHeight * 0.75;
            footer.contentBottom = (int) Math.round(footer.barCentre - footer.barHeight);
        }
        return footer;
    }

    private void drawClockPage(Canvas canvas, WidgetSpec spec, String time, String date,
                               int progress, int cx0, int cy0, int cx1, int cy1, int s) {
        int cardW = cx1 - cx0;
        int cardH = cy1 - cy0;
        Footer footer = footer(spec, cx0, cx1, cy0, cy1, s);

        int digitHeight = (int) Math.round(Math.min(cardH * 0.44, cardW * 0.30));
        int pixel = Math.max(1, spec.labelScale) * s;
        int dateHeight = (spec.showDate && date != null && !date.isEmpty()) ? 7 * pixel : 0;

        // width of the clock, accounting for a narrow "1"
        double[] cells = new double[time.length()];
        int gaps = 0;
        double total = 0;
        for (int i = 0; i < time.length(); i++) {
            char c = time.charAt(i);
            if (c >= '0' && c <= '9') {
                cells[i] = c == '1' ? digitHeight * 0.30 : digitHeight * 0.60;
            } else if (c == ':' || c == '.') {
                cells[i] = digitHeight * 0.20;
            }
            total += cells[i];
            gaps++;
        }
        double gap = digitHeight * 0.10;
        total += Math.max(0, gaps - 1) * gap;

        double blockHeight = digitHeight + (dateHeight > 0 ? digitHeight * 0.22 + dateHeight : 0);
        double available = footer.contentBottom - cy0;
        double y = cy0 + Math.max(0, (available - blockHeight) / 2.0);

        double x = cx0 + (cardW - total) / 2.0;
        for (int i = 0; i < time.length(); i++) {
            char c = time.charAt(i);
            double thickness = digitHeight * spec.weight;
            if (c >= '0' && c <= '9') {
                drawDigit(canvas, c - '0', x, y, cells[i], digitHeight, thickness, spec.palette.ink);
            } else if (c == ':' || c == '.') {
                drawColon(canvas, x, y, cells[i], digitHeight, thickness, spec.palette.ink);
            }
            x += cells[i] + gap;
        }

        if (dateHeight > 0) {
            drawText(canvas, date, cx0, y + digitHeight + digitHeight * 0.22, cx1, pixel,
                    spec.palette.dim);
        }
        drawFooter(canvas, spec, footer, progress, cx0, cx1);
    }

    private void drawDetailPage(Canvas canvas, WidgetSpec spec, String big, String small,
                                int progress, int cx0, int cy0, int cx1, int cy1, int s) {
        int cardW = cx1 - cx0;
        int cardH = cy1 - cy0;
        Footer footer = footer(spec, cx0, cx1, cy0, cy1, s);

        // big line: target 30% of the card height, then shrink until it fits the width
        int pixel = Math.max(1, (int) Math.round(cardH * 0.30 / (7.0 * s))) * s;
        while (pixel > s && Glyphs.textWidth(big) * pixel > cardW) {
            pixel -= s;
        }
        int smallPixel = Math.max(1, (int) Math.round(pixel / (2.0 * s))) * s;

        int bigHeight = 7 * pixel;
        int smallHeight = Glyphs.textWidth(small) > 0 ? 7 * smallPixel : 0;
        int space = Math.max(0, footer.contentBottom - cy0);
        int blockHeight = bigHeight + (smallHeight > 0 ? bigHeight * 15 / 100 + smallHeight : 0);
        boolean fits = blockHeight <= space;
        if (!fits) {
            smallHeight = 0;
            blockHeight = bigHeight;
        }

        double y = cy0 + Math.max(0, (space - blockHeight) / 2.0);
        drawText(canvas, big, cx0, y, cx1, pixel, spec.palette.ink);
        if (smallHeight > 0) {
            drawText(canvas, small, cx0, y + bigHeight + bigHeight * 0.15, cx1, smallPixel,
                    spec.palette.dim);
        }
        drawFooter(canvas, spec, footer, progress, cx0, cx1);
    }

    private void drawFooter(Canvas canvas, WidgetSpec spec, Footer footer, int progress, int cx0,
                            int cx1) {
        if (spec.showBar) {
            drawBar(canvas, spec, progress, cx0, cx1, footer.barCentre, footer.barHeight);
        }
    }

    // -- content --------------------------------------------------------------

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
                    canvas.capsule(x + w - half, y + half, x + w - half, my - half, half, colour);
                    break;
                case 2:                                     // c: lower right
                    canvas.capsule(x + w - half, my + half, x + w - half, y + h - half, half, colour);
                    break;
                case 3:                                     // d: bottom
                    canvas.capsule(x + half, y + h - half, x + w - half, y + h - half, half, colour);
                    break;
                case 4:                                     // e: lower left
                    canvas.capsule(x + half, my + half, x + half, y + h - half, half, colour);
                    break;
                case 5:                                     // f: upper left
                    canvas.capsule(x + half, y + half, x + half, my - half, half, colour);
                    break;
                default:                                    // g: middle
                    canvas.capsule(x + half, my, x + w - half, my, half, colour);
                    break;
            }
        }
    }

    private void drawColon(Canvas canvas, double x, double y, double w, double h, double thickness,
                           int colour) {
        double r = Math.max(1.0, thickness * 0.42);
        double cx = x + w / 2.0;
        canvas.disc(cx, y + h * 0.36, r, colour);
        canvas.disc(cx, y + h * 0.70, r, colour);
    }

    private void drawBar(Canvas canvas, WidgetSpec spec, int progress, int cx0, int cx1,
                         double centerY, int height) {
        double radius = height / 2.0;
        canvas.capsule(cx0 + radius, centerY, cx1 - radius, centerY, radius,
                blend(spec.palette.dim, 0xFFFFFF, 0.10));
        int clamped = Math.max(0, Math.min(100, progress));
        if (clamped > 0) {
            double end = cx0 + (cx1 - cx0) * (clamped / 100.0);
            end = Math.max(cx0 + radius, Math.min(cx1 - radius, end));
            canvas.capsule(cx0 + radius, centerY, end, centerY, radius, spec.palette.accent);
        }
    }

    private void drawDots(Canvas canvas, WidgetSpec spec, int page, int cx0, int cx1,
                          Footer footer, int s) {
        double radius = footer.dotsRadius;
        double gap = radius * 4;
        int count = Math.max(2, spec.pages);
        double total = count * 2.0 * radius + (count - 1) * gap;
        double x = cx0 + ((cx1 - cx0) - total) / 2.0 + radius;
        for (int i = 0; i < count; i++) {
            canvas.disc(x, footer.dotsCentre, radius,
                    i == page ? spec.palette.accent : spec.palette.dim);
            x += 2 * radius + gap;
        }
    }

    private void drawText(Canvas canvas, String text, int cx0, double y, int cx1, int pixel,
                          int colour) {
        if (text == null || text.isEmpty()) {
            return;
        }
        int width = Glyphs.textWidth(text) * pixel;
        double x = cx0 + ((cx1 - cx0) - width) / 2.0;
        for (int i = 0; i < text.length(); i++) {
            byte[] glyph = Glyphs.glyph(text.charAt(i));
            if (glyph != null) {
                for (int row = 0; row < glyph.length; row++) {
                    for (int col = 0; col < Glyphs.WIDTH; col++) {
                        if ((glyph[row] & (1 << (Glyphs.WIDTH - 1 - col))) != 0) {
                            canvas.rect((int) Math.round(x + col * pixel),
                                    (int) Math.round(y + row * pixel), pixel, pixel, colour);
                        }
                    }
                }
            }
            x += (Glyphs.WIDTH + 1) * pixel;
        }
    }

    // -- colour --------------------------------------------------------------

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

    // -- the canvas ----------------------------------------------------------

    /**
     * A supersampled buffer plus the mask everything is clipped to.
     *
     * <p>Kept private and dumb: shapes in, pixels out. Nothing here knows what a widget is.</p>
     */
    private static final class Canvas {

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

        void card(int x0, int y0, int x1, int y1, int radius) {
            for (int y = Math.max(0, y0); y < Math.min(height, y1); y++) {
                for (int x = Math.max(0, x0); x < Math.min(width, x1); x++) {
                    if (roundedRectContains(x, y, x0, y0, x1, y1, radius)) {
                        mask[y * width + x] = true;
                    }
                }
            }
        }

        void row(int y, int x0, int x1, int colour) {
            for (int x = Math.max(0, x0); x < Math.min(width, x1); x++) {
                put(x, y, colour);
            }
        }

        /** Paints a one-pixel-scale rim just inside the mask edge. */
        void rim(int colour, double amount, int reach) {
            for (int y = 0; y < height; y++) {
                for (int x = 0; x < width; x++) {
                    int index = y * width + x;
                    if (mask[index] && touchesOutside(x, y, reach)) {
                        px[index] = blend(px[index], colour, amount);
                    }
                }
            }
        }

        void capsule(double ax, double ay, double bx, double by, double radius, int colour) {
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
                        put(x, y, colour);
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

        void rect(int x, int y, int w, int h, int colour) {
            for (int yy = Math.max(0, y); yy < Math.min(height, y + h); yy++) {
                for (int xx = Math.max(0, x); xx < Math.min(width, x + w); xx++) {
                    put(xx, yy, colour);
                }
            }
        }

        private void put(int x, int y, int colour) {
            int index = y * width + x;
            if (mask[index]) {
                px[index] = colour;
            }
        }

        private boolean touchesOutside(int x, int y, int reach) {
            for (int k = 1; k <= reach; k++) {
                if (x - k < 0 || !mask[y * width + x - k]) {
                    return true;
                }
                if (x + k >= width || !mask[y * width + x + k]) {
                    return true;
                }
                if (y - k < 0 || !mask[(y - k) * width + x]) {
                    return true;
                }
                if (y + k >= height || !mask[(y + k) * width + x]) {
                    return true;
                }
            }
            return false;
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

    private static int countDigits(String text) {
        int count = 0;
        for (int i = 0; i < text.length(); i++) {
            if (text.charAt(i) >= '0' && text.charAt(i) <= '9') {
                count++;
            }
        }
        return Math.max(1, count);
    }

    private static int countColons(String text) {
        int count = 0;
        for (int i = 0; i < text.length(); i++) {
            if (text.charAt(i) == ':' || text.charAt(i) == '.') {
                count++;
            }
        }
        return count;
    }
}
