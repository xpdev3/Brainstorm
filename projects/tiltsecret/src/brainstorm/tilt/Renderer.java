package brainstorm.tilt;

import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;

/**
 * The headless TiltSecret pipeline: message &rarr; virtual canvas &rarr; distance field &rarr;
 * wallpaper pixels.
 *
 * <p>{@link TiltSecret} (the command-line tool) and the Android front-end both go through this
 * class, so a wallpaper generated on a laptop and one generated on a phone come out of exactly the
 * same maths. The class holds no file handles and no UI: it just knows how to produce rows of
 * 24-bit colour.</p>
 *
 * <pre>
 * Renderer r = Renderer.create("STAY CURIOUS", false, 1080, 2400, 70, 155);
 * int[] argb = r.renderArgb();        // row 0 = top of the phone, 0xFFRRGGBB
 * r.writeBmp("secret.bmp");           // identical bytes to the CLI
 * </pre>
 */
public final class Renderer {

    /** Comfortable default eye position: 120 mm behind the port, 35 mm above the desk. */
    public static final double DEFAULT_EYE_DIST_MM = 120.0;
    public static final double DEFAULT_EYE_HEIGHT_MM = 35.0;

    /** Default hidden-canvas width and how much of it the message may fill. */
    public static final int DEFAULT_CANVAS_WIDTH = 900;
    public static final double DEFAULT_FILL = 0.72;

    private final String text;
    private final int widthPx;
    private final int heightPx;
    private final Projector projector;
    private final Canvas canvas;
    private final int[][] dist;
    private final Theme theme;
    private final int samples;
    private final int glyphScale;
    private final int marginPx;

    private Renderer(String text, int widthPx, int heightPx, Projector projector, Canvas canvas,
                     int[][] dist, Theme theme, int samples, int glyphScale, int marginPx) {
        this.text = text;
        this.widthPx = widthPx;
        this.heightPx = heightPx;
        this.projector = projector;
        this.canvas = canvas;
        this.dist = dist;
        this.theme = theme;
        this.samples = samples;
        this.glyphScale = glyphScale;
        this.marginPx = marginPx;
    }

    /** Renders text with the default optics (a 6.5" phone at a comfortable tilt) and 4x supersampling. */
    public static Renderer create(String text, boolean calibrationTarget, int wPx, int hPx,
                                  double wMm, double hMm) {
        return create(text, calibrationTarget, wPx, hPx, wMm, hMm,
                DEFAULT_EYE_DIST_MM, DEFAULT_EYE_HEIGHT_MM, "slate",
                DEFAULT_CANVAS_WIDTH, 0, 0, 0, DEFAULT_FILL, 2);
    }

    /** Renders text with the default optics in the given theme. */
    public static Renderer create(String text, int wPx, int hPx, double wMm, double hMm,
                                 String themeName) {
        return create(text, false, wPx, hPx, wMm, hMm,
                DEFAULT_EYE_DIST_MM, DEFAULT_EYE_HEIGHT_MM, themeName,
                DEFAULT_CANVAS_WIDTH, 0, 0, 0, DEFAULT_FILL, 2);
    }

    /**
     * Full control, mirroring the CLI flags.
     *
     * @param text              secret phrase
     * @param calibrationTarget paint the circle + grid target instead of text
     * @param canvasWidth       width of the virtual billboard in px
     * @param canvasHeight      height in px, 0 = ideal height for these optics
     * @param glyphScale        glyph scale, 0 = largest that fits the canvas
     * @param marginPx          horizontal canvas margin, 0 = canvasWidth / 12
     * @param fill              fraction of the usable canvas width the message may occupy
     * @param samples           supersampling per axis (2 = 4 samples, 3 = 9 samples)
     */
    public static Renderer create(String text, boolean calibrationTarget, int wPx, int hPx,
                                  double wMm, double hMm, double eyeDistMm, double eyeHeightMm,
                                  String themeName, int canvasWidth, int canvasHeight,
                                  int glyphScale, int marginPx, double fill, int samples) {
        if (samples < 1) {
            throw new IllegalArgumentException("Need at least one sample per axis");
        }
        Projector projector = new Projector(wPx, hPx, wMm, hMm, eyeDistMm, eyeHeightMm);

        int cw = Math.max(16, canvasWidth);
        int ch = canvasHeight > 0 ? canvasHeight : projector.idealCanvasHeight(cw);
        ch = Math.max(16, ch);
        Canvas canvas = new Canvas(cw, ch);

        int scale = 1;
        int pad = 0;
        String label = text;
        if (calibrationTarget) {
            TiltSecret.Calibration.paint(canvas);
            label = "(calibration target)";
        } else {
            pad = marginPx > 0 ? marginPx : cw / 12;
            scale = glyphScale > 0 ? glyphScale : fitScale(text, cw, pad, fill);
            canvas.drawMessage(text, scale, pad);
        }

        int[][] dist = DistanceField.compute(canvas.ink);
        Theme theme = Theme.byName(themeName);
        return new Renderer(label, wPx, hPx, projector, canvas, dist, theme, samples, scale, pad);
    }

    /** Renders one wallpaper row, {@code py = 0} being the row nearest the charging port. */
    public int[] renderRow(int py) {
        return projector.renderRow(py, canvas, dist, theme, samples);
    }

    /**
     * Renders the whole wallpaper as {@code 0xFFRRGGBB} pixels in image order.
     *
     * <p>Row 0 is the <em>top</em> of the phone, which is what a bitmap consumer such as
     * {@code android.graphics.Bitmap} expects. The BMP writer wants the opposite order, so it uses
     * {@link #renderRow(int)} directly.</p>
     */
    public int[] renderArgb() {
        int[] out = new int[widthPx * heightPx];
        for (int row = 0; row < heightPx; row++) {
            int[] pixels = renderRow(heightPx - 1 - row);
            int base = row * widthPx;
            for (int px = 0; px < widthPx; px++) {
                out[base + px] = 0xFF000000 | pixels[px];
            }
        }
        return out;
    }

    /** Writes the wallpaper as a 24-bit BMP, byte for byte the same file the CLI produces. */
    public void writeBmp(String path) throws IOException {
        writeBmp(new FileOutputStream(path));
    }

    /**
     * Streams the same bytes as {@link #writeBmp(String)} into an arbitrary stream, which is how
     * the app exports into the gallery (MediaStore) instead of app-private storage.
     *
     * @param sink destination stream; closed by this call
     */
    public void writeBmp(OutputStream sink) throws IOException {
        BmpWriter writer = new BmpWriter(sink, widthPx, heightPx);
        try {
            for (int py = 0; py < heightPx; py++) {
                writer.writeRow(renderRow(py));
            }
        } finally {
            writer.close();
        }
    }

    /**
     * Picks the largest glyph scale whose widest wrapped line still fits inside
     * {@code fill} of the canvas width, so long messages wrap instead of being clipped.
     */
    public static int fitScale(String text, int canvasWidth, int margin, double fill) {
        int usable = Math.max(1, (int) ((canvasWidth - 2 * margin) * fill));
        String[] words = text.trim().split("\\s+");
        int longest = 1;
        for (int i = 0; i < words.length; i++) {
            if (words[i].length() > longest) {
                longest = words[i].length();
            }
        }
        for (int s = 24; s >= 1; s--) {
            int cols = (canvasWidth - 2 * margin) / Canvas.advance(s);
            if (cols < 1) {
                continue;
            }
            String[] lines = Canvas.wrap(text, cols);
            int widest = 0;
            for (int i = 0; i < lines.length; i++) {
                if (lines[i].length() > widest) {
                    widest = lines[i].length();
                }
            }
            if (widest <= cols && longest * Canvas.advance(s) <= usable) {
                return s;
            }
        }
        return 1;
    }

    public String text() {
        return text;
    }

    public int widthPx() {
        return widthPx;
    }

    public int heightPx() {
        return heightPx;
    }

    public Projector projector() {
        return projector;
    }

    public Canvas canvas() {
        return canvas;
    }

    public Theme theme() {
        return theme;
    }

    public int glyphScale() {
        return glyphScale;
    }

    public int marginPx() {
        return marginPx;
    }

    public int inkCount() {
        return canvas.inkCount();
    }

    public int maxDistance() {
        return DistanceField.max(dist);
    }
}
