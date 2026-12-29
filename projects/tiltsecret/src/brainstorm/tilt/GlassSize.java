package brainstorm.tilt;

/**
 * The physical size of the glass the wallpaper will be shown on, in millimetres.
 *
 * <p>The projection is only correct for the panel it was computed for: assume a 70 × 155 mm phone
 * on a 64 × 140 mm one and the message resolves at the wrong angle, slightly out of focus. Android
 * reports the panel density as {@code DisplayMetrics.xdpi} / {@code ydpi}; those are usually close
 * to the truth and occasionally nonsense (logical density, or a wild number), so a candidate is
 * only accepted when it describes a believable phone — a 4" to 9" diagonal with a phone-shaped
 * aspect ratio. Anything else falls back to a 6.5" slab.</p>
 *
 * <p>This class is deliberately free of {@code android.*} types so the rule can be unit-tested on
 * the JVM (see {@code RenderSmokeTest}).</p>
 */
public final class GlassSize {

    /** Used when the platform's density figures cannot be trusted. */
    public static final double FALLBACK_WIDTH_MM = 70.0;
    public static final double FALLBACK_HEIGHT_MM = 155.0;

    private static final double MIN_DIAGONAL_IN = 4.0;
    private static final double MAX_DIAGONAL_IN = 9.0;
    private static final double MIN_ASPECT = 0.35;
    private static final double MAX_ASPECT = 0.80;
    private static final double MM_PER_INCH = 25.4;

    public final double widthMm;
    public final double heightMm;
    /** True when the size came from the display metrics rather than the fallback. */
    public final boolean measured;

    private GlassSize(double widthMm, double heightMm, boolean measured) {
        this.widthMm = widthMm;
        this.heightMm = heightMm;
        this.measured = measured;
    }

    public static GlassSize fallback() {
        return new GlassSize(FALLBACK_WIDTH_MM, FALLBACK_HEIGHT_MM, false);
    }

    /**
     * @param widthPx  screen width in pixels
     * @param heightPx screen height in pixels
     * @param xdpi     horizontal panel density, as reported by the platform
     * @param ydpi     vertical panel density
     * @return the measured size if it is believable, otherwise {@link #fallback()}
     */
    public static GlassSize fromMetrics(int widthPx, int heightPx, float xdpi, float ydpi) {
        double widthMm = millimetres(widthPx, xdpi);
        double heightMm = millimetres(heightPx, ydpi);
        double diagonalIn = Math.sqrt(widthMm * widthMm + heightMm * heightMm) / MM_PER_INCH;
        double aspect = heightMm > 0 ? widthMm / heightMm : 0;

        if (widthMm > 0 && heightMm > 0
                && diagonalIn >= MIN_DIAGONAL_IN && diagonalIn <= MAX_DIAGONAL_IN
                && aspect >= MIN_ASPECT && aspect <= MAX_ASPECT) {
            return new GlassSize(widthMm, heightMm, true);
        }
        return fallback();
    }

    private static double millimetres(int pixels, float dpi) {
        if (pixels <= 0 || dpi <= 1f || dpi > 1200f) {
            return 0;
        }
        return pixels * MM_PER_INCH / dpi;
    }

    /** Human-readable form for the app's status line, e.g. {@code "70 x 155 mm (assumed)"}. */
    public String describe() {
        return Math.round(widthMm) + " x " + Math.round(heightMm) + " mm "
                + (measured ? "(measured)" : "(assumed)");
    }
}
