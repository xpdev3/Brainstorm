package brainstorm.tilt;

/**
 * The anamorphic optics: 3D inverse ray casting from the phone glass to a virtual billboard.
 *
 * <h2>Coordinate system (millimetres)</h2>
 * <ul>
 *   <li>The phone lies on the desk, screen up, in the plane <b>z = 0</b>.</li>
 *   <li>x = 0 is the middle of the phone, x in [-W/2, +W/2].</li>
 *   <li>y = 0 is the charging port; y = H is the top speaker.</li>
 *   <li>The eye sits behind the port and above the desk: E = (0, -d, h).</li>
 *   <li>The hidden message lives on the vertical plane <b>y = H</b> (the "billboard"), hanging
 *       downwards from z = 0 to z = -h*H/d. Its height is therefore h*H/d millimetres, which is
 *       exactly the aspect ratio the canvas should use for zero distortion.</li>
 * </ul>
 *
 * <h2>Why inverse (backward) mapping</h2>
 * We iterate over destination pixels of the wallpaper and ask "which hidden pixel lands here?".
 * A ray from the eye through the glass point P(x, y, 0) hits y = H after
 * <pre>  t = (H + d) / (y + d)</pre>
 * and the hit maps to normalized billboard coordinates
 * <pre>
 *   sx = 0.5 + (x * t) / W      // 0..1 across the message
 *   sy = (y * t) / H            // 0 at the port .. 1 at the far edge
 * </pre>
 * Because t grows as y shrinks, the near part of the message is magnified: the letters come out as
 * a trapezoid whose sides are parallel to the line of sight. Reading the canvas back with
 * {@code row = (1 - sy) * (Hsrc - 1)} puts the top of the text at the far edge, which is what makes
 * the message stand upright when you look along the glass from the charging port.
 */
public final class Projector {

    private final int wPx;
    private final int hPx;
    private final double wMm;
    private final double hMm;
    private final double eyeDistMm;
    private final double eyeHeightMm;

    public Projector(int wPx, int hPx, double wMm, double hMm, double eyeDistMm, double eyeHeightMm) {
        if (wPx <= 0 || hPx <= 0) {
            throw new IllegalArgumentException("Screen must be at least 1x1 px");
        }
        if (wMm <= 0.0 || hMm <= 0.0) {
            throw new IllegalArgumentException("Screen must be at least 1x1 mm");
        }
        if (eyeDistMm <= 0.0 || eyeHeightMm <= 0.0) {
            throw new IllegalArgumentException("Eye must be in front of and above the glass");
        }
        this.wPx = wPx;
        this.hPx = hPx;
        this.wMm = wMm;
        this.hMm = hMm;
        this.eyeDistMm = eyeDistMm;
        this.eyeHeightMm = eyeHeightMm;
    }

    /** Height of the virtual billboard in mm: h * H / d. */
    public double virtualHeightMm() {
        return eyeHeightMm * hMm / eyeDistMm;
    }

    /** Aspect ratio (height / width) a distortion-free canvas must have for these optics. */
    public double idealAspect() {
        return virtualHeightMm() / wMm;
    }

    /** Canvas height in pixels that keeps glyphs square for a given canvas width. */
    public int idealCanvasHeight(int canvasWidth) {
        int h = (int) Math.round(canvasWidth * idealAspect());
        return Math.max(16, h);
    }

    /**
     * Maps a sub-pixel sample of the wallpaper to normalized billboard coordinates.
     *
     * @param sampleX screen x in pixel units, may be fractional
     * @param sampleY screen y in pixel units, 0 = charging port, hPx = top edge
     * @return {sx, sy}; sx or sy outside [0, 1) means the ray missed the message
     */
    public double[] toSource(double sampleX, double sampleY) {
        double xMm = (sampleX / (double) wPx - 0.5) * wMm;
        double yMm = (sampleY / (double) hPx) * hMm;
        double t = (hMm + eyeDistMm) / (yMm + eyeDistMm);
        double sx = 0.5 + (xMm * t) / wMm;
        double sy = (yMm * t) / hMm;
        return new double[]{sx, sy};
    }

    /** Forward map used by the preview tool: billboard (u,z) -> glass (x,y). */
    public double[] billboardToGlass(double uMm, double zMm) {
        double lambda = eyeHeightMm / (eyeHeightMm - zMm);
        double x = lambda * uMm;
        double y = -eyeDistMm + lambda * (hMm + eyeDistMm);
        return new double[]{x, y};
    }

    /**
     * Renders one wallpaper row.
     *
     * @param py      screen row index with py = 0 at the charging port
     * @param canvas  virtual message canvas
     * @param dist    BFS distance field of that canvas
     * @param theme   palette
     * @param samples supersampling grid per axis (2 = 4 samples, 3 = 9 samples)
     * @return array of 0xRRGGBB colours, one per column
     */
    public int[] renderRow(int py, Canvas canvas, int[][] dist, Theme theme, int samples) {
        int[] row = new int[wPx];
        int srcW = canvas.width;
        int srcH = canvas.height;
        double step = 1.0 / samples;
        int total = samples * samples;
        for (int px = 0; px < wPx; px++) {
            int rSum = 0;
            int gSum = 0;
            int bSum = 0;
            for (int sy = 0; sy < samples; sy++) {
                for (int sx = 0; sx < samples; sx++) {
                    double sampleX = px + (sx + 0.5) * step;
                    double sampleY = py + (sy + 0.5) * step;
                    double[] s = toSource(sampleX, sampleY);
                    int rgb;
                    if (s[0] < 0.0 || s[0] >= 1.0 || s[1] < 0.0 || s[1] >= 1.0) {
                        rgb = theme.sample(false, 0, px, py, true);
                    } else {
                        int c = (int) (s[0] * (srcW - 1));
                        int r = (int) ((1.0 - s[1]) * (srcH - 1));
                        if (c < 0) {
                            c = 0;
                        }
                        if (c > srcW - 1) {
                            c = srcW - 1;
                        }
                        if (r < 0) {
                            r = 0;
                        }
                        if (r > srcH - 1) {
                            r = srcH - 1;
                        }
                        rgb = theme.sample(canvas.ink[r][c], dist[r][c], px, py, false);
                    }
                    rSum += (rgb >> 16) & 0xFF;
                    gSum += (rgb >> 8) & 0xFF;
                    bSum += rgb & 0xFF;
                }
            }
            int r = rSum / total;
            int g = gSum / total;
            int b = bSum / total;
            row[px] = (r << 16) | (g << 8) | b;
        }
        return row;
    }

    public int screenWidthPx() {
        return wPx;
    }

    public int screenHeightPx() {
        return hPx;
    }

    public double screenWidthMm() {
        return wMm;
    }

    public double screenHeightMm() {
        return hMm;
    }

    public double eyeDistanceMm() {
        return eyeDistMm;
    }

    public double eyeHeightMillimetres() {
        return eyeHeightMm;
    }

    /** Grazing angle at the charging port, in degrees: atan(h / d). */
    public double grazingAngleDeg() {
        return Math.toDegrees(Math.atan(eyeHeightMm / eyeDistMm));
    }

    /** Grazing angle at the far edge, in degrees. */
    public double farAngleDeg() {
        return Math.toDegrees(Math.atan(eyeHeightMm / (eyeDistMm + hMm)));
    }
}
