package brainstorm.tilt;

import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.PrintWriter;
import java.io.InputStream;
import java.util.HashMap;
import java.util.Map;

/**
 * TiltSecret — the anamorphic lockscreen illusion engine.
 *
 * <p>A pure Core Java console program: it paints a secret message on a virtual billboard, computes a
 * BFS distance field for camouflage, inverse-raycasts it onto a phone-sized wallpaper and writes a
 * 24-bit BMP. Look at the phone flat on a desk and you see abstract stripes; put your eye down by
 * the charging port and the message snaps upright off the glass.</p>
 *
 * <p>No Swing, no AWT, no ImageIO, no Android SDK, no external JARs.</p>
 *
 * <pre>
 * javac -d out src/brainstorm/tilt/*.java
 * java -cp out brainstorm.tilt.TiltSecret --text "STAY CURIOUS" \
 *      --wpx 1080 --hpx 2400 --wmm 70 --hmm 155 --out secret.bmp
 * </pre>
 */
public final class TiltSecret {

    private static final String VERSION = "1.1.0";

    // ---- defaults for a typical 6.5" phone at a comfortable tilt ----
    private static final int DEFAULT_WPX = 1080;
    private static final int DEFAULT_HPX = 2400;
    private static final double DEFAULT_WMM = 70.0;
    private static final double DEFAULT_HMM = 155.0;
    private static final double DEFAULT_EYE_DIST = 120.0;
    private static final double DEFAULT_EYE_HEIGHT = 35.0;

    private TiltSecret() {
    }

    public static void main(String[] args) throws Exception {
        Map<String, String> opt = parse(args);
        if (opt.containsKey("help") || opt.containsKey("h")) {
            usage();
            return;
        }

        String text = text(opt);
        int wPx = intOpt(opt, "wpx", DEFAULT_WPX);
        int hPx = intOpt(opt, "hpx", DEFAULT_HPX);
        double wMm = doubleOpt(opt, "wmm", DEFAULT_WMM);
        double hMm = doubleOpt(opt, "hmm", DEFAULT_HMM);
        double eyeDist = doubleOpt(opt, "d", DEFAULT_EYE_DIST);
        double eyeHeight = doubleOpt(opt, "h", DEFAULT_EYE_HEIGHT);
        String themeName = opt.containsKey("theme") ? opt.get("theme") : "slate";
        String out = opt.containsKey("out") ? opt.get("out") : "tiltsecret.bmp";
        int scale = intOpt(opt, "scale", 0);          // 0 = auto
        int samples = intOpt(opt, "samples", 2);
        int margin = intOpt(opt, "margin", 0);        // 0 = auto
        boolean calibrate = opt.containsKey("calibrate");
        String sqlPath = opt.get("sql");

        Logo.print();

        Projector projector = new Projector(wPx, hPx, wMm, hMm, eyeDist, eyeHeight);

        // ---- 1. the hidden canvas, sized so glyphs are square from the eye's point of view ----
        int canvasWidth = intOpt(opt, "cw", 900);
        int canvasHeight = opt.containsKey("ch") ? intOpt(opt, "ch", 0) : projector.idealCanvasHeight(canvasWidth);
        if (canvasHeight < 16) {
            canvasHeight = 16;
        }
        Canvas canvas = new Canvas(canvasWidth, canvasHeight);

        if (calibrate) {
            Calibration.paint(canvas);
            text = "(calibration target)";
        } else {
            int pad = margin > 0 ? margin : canvasWidth / 12;
            double fill = doubleOpt(opt, "fill", 0.72);
            int glyphScale = scale > 0 ? scale : fitScale(text, canvasWidth, pad, fill);
            System.out.println("  layout      : glyph scale " + glyphScale + ", margin " + pad + " px");
            canvas.drawMessage(text, glyphScale, pad);
        }

        // ---- 2. multi-source BFS distance field for the camouflage rings ----
        int[][] dist = DistanceField.compute(canvas.ink);

        // ---- 3. inverse raycast every wallpaper pixel, 4x supersampled ----
        Theme theme = Theme.byName(themeName);
        BmpWriter writer = new BmpWriter(out, wPx, hPx);
        try {
            for (int py = 0; py < hPx; py++) {
                int[] row = projector.renderRow(py, canvas, dist, theme, samples);
                writer.writeRow(row);
                if (py % 200 == 0) {
                    System.out.println("  row " + py + " / " + hPx);
                }
            }
        } finally {
            writer.close();
        }

        // ---- 4. report ----
        System.out.println();
        System.out.println("  device      : " + wPx + " x " + hPx + " px  (" + wMm + " x " + hMm + " mm)");
        System.out.println("  eye         : d = " + eyeDist + " mm, h = " + eyeHeight + " mm");
        System.out.println("  tilt        : " + fmt(projector.grazingAngleDeg()) + " deg at the port, "
                + fmt(projector.farAngleDeg()) + " deg at the top");
        System.out.println("  canvas      : " + canvasWidth + " x " + canvasHeight + " px (ideal height "
                + projector.idealCanvasHeight(canvasWidth) + ")");
        System.out.println("  billboard   : " + fmt(projector.virtualHeightMm()) + " mm tall");
        System.out.println("  ink pixels  : " + canvas.inkCount() + " / " + (canvasWidth * canvasHeight)
                + ", max BFS distance " + DistanceField.max(dist));
        System.out.println("  theme       : " + theme.name);
        System.out.println("  output      : " + out + "  (" + writer.fileSize() + " bytes, " + writer.stride()
                + "-byte stride)");
        if (!calibrate) {
            System.out.println("  message     : \"" + text + "\"");
        }
        System.out.println();
        System.out.println("  Next: copy the .bmp to the phone, set it as the lockscreen with");
        System.out.println("  'Original / do not crop', then look along the screen from the port side.");

        if (sqlPath != null) {
            writeSql(sqlPath, opt.containsKey("device") ? opt.get("device") : "my-phone",
                    wPx, hPx, wMm, hMm, eyeDist, eyeHeight, text, theme.name, out);
            System.out.println("  sql         : " + sqlPath);
        }
    }

    /** Writes a runnable SQLite/PostgreSQL script describing the profile and the render. */
    public static void writeSql(String path, String device, int wPx, int hPx, double wMm, double hMm,
                                double eyeDist, double eyeHeight, String text, String theme, String output)
            throws IOException {
        PrintWriter w = new PrintWriter(new FileOutputStream(path), true);
        try {
            w.println("-- TiltSecret device & vault tracker (SQLite in Termux: sqlite3 tilt.db < this.sql)");
            w.println("CREATE TABLE IF NOT EXISTS device_profiles (");
            w.println("    device_name TEXT PRIMARY KEY,");
            w.println("    width_px    INTEGER NOT NULL,");
            w.println("    height_px   INTEGER NOT NULL,");
            w.println("    width_mm    REAL NOT NULL,");
            w.println("    height_mm   REAL NOT NULL,");
            w.println("    eye_dist_mm REAL DEFAULT 120.0,");
            w.println("    eye_ht_mm   REAL DEFAULT 35.0");
            w.println(");");
            w.println("CREATE TABLE IF NOT EXISTS tilt_vault (");
            w.println("    id          INTEGER PRIMARY KEY AUTOINCREMENT,");
            w.println("    device_name TEXT REFERENCES device_profiles(device_name),");
            w.println("    secret_text TEXT NOT NULL,");
            w.println("    theme_mode  TEXT NOT NULL,");
            w.println("    output_file TEXT NOT NULL,");
            w.println("    created_at  TEXT DEFAULT CURRENT_TIMESTAMP");
            w.println(");");
            w.println();
            w.println("INSERT OR REPLACE INTO device_profiles");
            w.println("    (device_name, width_px, height_px, width_mm, height_mm, eye_dist_mm, eye_ht_mm)");
            w.println("VALUES ('" + escape(device) + "', " + wPx + ", " + hPx + ", " + wMm + ", " + hMm
                    + ", " + eyeDist + ", " + eyeHeight + ");");
            w.println();
            w.println("INSERT INTO tilt_vault (device_name, secret_text, theme_mode, output_file)");
            w.println("VALUES ('" + escape(device) + "', '" + escape(text) + "', '" + escape(theme)
                    + "', '" + escape(output) + "');");
            w.println();
            w.println("-- Inspect the vault:");
            w.println("-- SELECT v.id, v.device_name, v.secret_text, v.theme_mode, v.created_at");
            w.println("--   FROM tilt_vault v JOIN device_profiles d USING (device_name)");
            w.println("--   ORDER BY v.created_at DESC;");
        } finally {
            w.close();
        }
    }

    /**
     * Picks the largest glyph scale whose widest wrapped line still fits inside
     * {@code fill} of the canvas width, so long messages wrap instead of being clipped.
     */
    static int fitScale(String text, int canvasWidth, int margin, double fill) {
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

    private static String escape(String s) {        return s == null ? "" : s.replace("'", "''");
    }

    private static String fmt(double v) {
        long scaled = Math.round(v * 100.0);
        return (scaled / 100) + "." + pad2((scaled % 100 + 100) % 100);
    }

    private static String pad2(long v) {
        return v < 10 ? "0" + v : String.valueOf(v);
    }

    private static String text(Map<String, String> opt) {
        if (opt.containsKey("text")) {
            return opt.get("text");
        }
        if (opt.containsKey("message")) {
            return opt.get("message");
        }
        if (opt.containsKey("_")) {
            return opt.get("_");
        }
        return "STAY CURIOUS";
    }

    private static int intOpt(Map<String, String> opt, String key, int dflt) {
        String v = opt.get(key);
        if (v == null) {
            return dflt;
        }
        try {
            return Integer.parseInt(v.trim());
        } catch (NumberFormatException e) {
            return dflt;
        }
    }

    private static double doubleOpt(Map<String, String> opt, String key, double dflt) {
        String v = opt.get(key);
        if (v == null) {
            return dflt;
        }
        try {
            return Double.parseDouble(v.trim());
        } catch (NumberFormatException e) {
            return dflt;
        }
    }

    /** Parses "--key value" pairs, "-flag" switches and one free-standing positional string. */
    private static Map<String, String> parse(String[] args) {
        Map<String, String> map = new HashMap<String, String>();
        StringBuilder positional = new StringBuilder();
        for (int i = 0; i < args.length; i++) {
            String a = args[i];
            if (a.startsWith("--")) {
                String key = a.substring(2);
                if (i + 1 < args.length && !args[i + 1].startsWith("--")) {
                    map.put(key, args[i + 1]);
                    i++;
                } else {
                    map.put(key, "true");
                }
            } else if (a.startsWith("-") && a.length() > 1) {
                map.put(a.substring(1), "true");
            } else {
                if (positional.length() > 0) {
                    positional.append(' ');
                }
                positional.append(a);
            }
        }
        if (positional.length() > 0) {
            map.put("_", positional.toString());
        }
        return map;
    }

    private static void usage() {
        System.out.println("TiltSecret " + VERSION + " — anamorphic lockscreen illusion engine");
        System.out.println();
        System.out.println("  java -cp out brainstorm.tilt.TiltSecret [options] [\"message\"]");
        System.out.println();
        System.out.println("  --text <s>       secret phrase (default: STAY CURIOUS)");
        System.out.println("  --wpx, --hpx     wallpaper size in pixels (default " + DEFAULT_WPX + " x " + DEFAULT_HPX + ")");
        System.out.println("  --wmm, --hmm     physical screen size in millimetres (default 70 x 155)");
        System.out.println("  --d, --h         eye distance behind the port / height above the desk (120 / 35)");
        System.out.println("  --cw, --ch       virtual canvas size in px (default 900 x ideal)");
        System.out.println("  --scale          glyph scale factor (default: auto)");
        System.out.println("  --margin         horizontal canvas margin in px (default: auto)");
        System.out.println("  --samples        supersampling per axis, 2 = 4 samples (default 2)");
        System.out.println("  --theme          " + java.util.Arrays.toString(Theme.names()));
        System.out.println("  --out            output .bmp path (default tiltsecret.bmp)");
        System.out.println("  --calibrate      render the circle + grid calibration target instead of text");
        System.out.println("  --sql <path>     also export the device/vault SQL script");
        System.out.println("  --device <name>  device name used in the SQL export");
        System.out.println();
        System.out.println("  Examples");
        System.out.println("    java -cp out brainstorm.tilt.TiltSecret \"MEET ME AT 9\" --out secret.bmp");
        System.out.println("    java -cp out brainstorm.tilt.TiltSecret --calibrate --out calib.bmp");
        System.out.println("    java -cp out brainstorm.tilt.TiltSecret \"HI\" --theme matrix --sql vault.sql");
    }

    /** Tiny ASCII banner so the console output looks like a tool, not a stack trace. */
    static final class Logo {
        private Logo() {
        }

        static void print() {
            System.out.println("  _____ _ _ _ _____                     _   ");
            System.out.println(" |_   _(_) | |_   _|__ ___ ___ ___ _ _  | |_ ");
            System.out.println("   | | | | | __|| |/ -_|_-<_-</ _ \\ '_| |  _|");
            System.out.println("   |_| |_|_|\\__||_|\\___/__/__/\\___/_|    \\__|  v" + VERSION);
            System.out.println();
            System.out.println("  anamorphic lockscreen illusion engine — pure core Java");
            System.out.println("  " + GlyphFont.size() + " glyphs, " + Theme.names().length + " themes");
            System.out.println();
        }
    }

    /** Writes the calibration target: a virtual circle plus a measuring grid. */
    static final class Calibration {
        private Calibration() {
        }

        static void paint(Canvas canvas) {
            int cx = canvas.width / 2;
            int cy = canvas.height / 2;
            int r = (int) (Math.min(canvas.width, canvas.height) * 0.42);
            int ring = Math.max(2, r / 40);
            canvas.outlineCircle(cx, cy, r, ring);
            canvas.outlineCircle(cx, cy, r / 2, Math.max(1, ring / 2));
            canvas.outlineCircle(cx, cy, r / 4, Math.max(1, ring / 2));
            canvas.line(cy, 0, cy, canvas.width - 1, Math.max(1, ring / 2));
            canvas.line(0, cx, canvas.height - 1, cx, Math.max(1, ring / 2));
            int step = canvas.width / 10;
            for (int i = 1; i < 10; i++) {
                canvas.filledRect(cy - i * step - ring, cx, cy - i * step + ring, cx + canvas.width / 3);
            }
        }
    }

    /** Reads back the first 54 bytes of a BMP and checks the header we just wrote. */
    public static boolean verifyBmp(String path, int expectedWidth, int expectedHeight) throws IOException {
        InputStream in = new FileInputStream(path);
        try {
            byte[] head = new byte[54];
            int read = in.read(head);
            if (read < 54 || head[0] != 'B' || head[1] != 'M') {
                return false;
            }
            int declared = le32(head, 2);
            int width = le32(head, 18);
            int height = le32(head, 22);
            int bpp = (head[28] & 0xFF) | ((head[29] & 0xFF) << 8);
            int stride = expectedWidth * 3 + ((4 - (expectedWidth * 3) % 4) % 4);
            return width == expectedWidth && height == expectedHeight && bpp == 24
                    && declared == 54 + stride * expectedHeight;
        } finally {
            in.close();
        }
    }

    private static int le32(byte[] b, int off) {
        return (b[off] & 0xFF) | ((b[off + 1] & 0xFF) << 8) | ((b[off + 2] & 0xFF) << 16)
                | ((b[off + 3] & 0xFF) << 24);
    }
}
