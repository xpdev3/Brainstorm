import brainstorm.tilt.GlassSize;
import brainstorm.tilt.Renderer;
import brainstorm.tilt.Theme;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.Arrays;

/**
 * Exercises exactly what the Android app does, on the JVM, so the render path in the APK is tested
 * without a phone: every theme at 1080 x 2400, the ARGB array against the .bmp bytes, awkward
 * messages, and odd screen sizes.
 *
 * <pre>
 * javac -d out projects/tiltsecret/src/brainstorm/tilt/*.java \
 *       projects/tiltsecret/test/RenderSmokeTest.java
 * java -Xmx512m -cp out RenderSmokeTest
 * </pre>
 *
 * Exits non-zero if any check fails.
 */
public final class RenderSmokeTest {

    private static final int W = 1080;
    private static final int H = 2400;
    private static final double W_MM = 70.0;
    private static final double H_MM = 155.0;

    private static int failures;

    private static void check(String what, boolean ok, String detail) {
        System.out.println((ok ? "PASS  " : "FAIL  ") + what + (detail.isEmpty() ? "" : "   " + detail));
        if (!ok) {
            failures++;
        }
    }

    /** Decodes a 24-bit BMP into the row-major 0xFFRRGGBB array the app passes to Bitmap. */
    private static int[] readBmp(String path) throws IOException {
        byte[] bytes = new byte[(int) new File(path).length()];
        try (InputStream in = new FileInputStream(path)) {
            int read = 0;
            while (read < bytes.length) {
                int n = in.read(bytes, read, bytes.length - read);
                if (n < 0) {
                    break;
                }
                read += n;
            }
        }
        int dataOffset = le(bytes, 10);
        int width = le(bytes, 18);
        int height = le(bytes, 22);
        boolean bottomUp = height > 0;
        int rows = Math.abs(height);
        int stride = ((width * 3 + 3) / 4) * 4;
        int[] argb = new int[width * rows];
        for (int y = 0; y < rows; y++) {
            int sourceRow = bottomUp ? rows - 1 - y : y;
            int p = dataOffset + sourceRow * stride;
            for (int x = 0; x < width; x++) {
                int b = bytes[p++] & 0xFF;
                int g = bytes[p++] & 0xFF;
                int r = bytes[p++] & 0xFF;
                argb[y * width + x] = 0xFF000000 | r << 16 | g << 8 | b;
            }
        }
        return argb;
    }

    private static int le(byte[] bytes, int offset) {
        return (bytes[offset] & 0xFF) | (bytes[offset + 1] & 0xFF) << 8
                | (bytes[offset + 2] & 0xFF) << 16 | (bytes[offset + 3] & 0xFF) << 24;
    }

    /** Checks the glass measurement rule: accepted only for believable phones, else the fallback. */
    private static void glass(String label, int wPx, int hPx, float xdpi, float ydpi,
                              boolean expectMeasured, double minWidthMm, double maxWidthMm) {
        GlassSize size = GlassSize.fromMetrics(wPx, hPx, xdpi, ydpi);
        boolean ok = size.measured == expectMeasured
                && size.widthMm >= minWidthMm && size.widthMm <= maxWidthMm
                && size.heightMm > size.widthMm;
        check(label, ok, size.describe() + (expectMeasured ? "" : " (fallback expected)"));
    }

    public static void main(String[] args) throws Exception {
        System.out.println("== every theme at " + W + "x" + H + " (what onCreate renders) ==");
        for (String name : Theme.names()) {
            long started = System.currentTimeMillis();
            Renderer renderer = Renderer.create("STAY CURIOUS", W, H, W_MM, H_MM, name);
            int[] pixels = renderer.renderArgb();
            long renderMs = System.currentTimeMillis() - started;

            File bmp = File.createTempFile("tilt_" + name + "_", ".bmp");
            renderer.writeBmp(bmp.getAbsolutePath());
            int[] fromBmp = readBmp(bmp.getAbsolutePath());
            boolean identical = Arrays.equals(fromBmp, pixels);
            long differing = 0;
            for (int i = 0; i < pixels.length; i++) {
                if (pixels[i] != fromBmp[i]) {
                    differing++;
                }
            }
            check("theme " + name + ": renders " + W + "x" + H,
                    pixels.length == W * H && (pixels[0] >>> 24) == 0xFF,
                    renderMs + " ms, ink " + renderer.inkCount());
            check("theme " + name + ": saved .bmp equals the previewed pixels", identical,
                    identical ? bmp.length() + " bytes" : differing + " of " + pixels.length + " px differ");

            // The gallery export streams into a ContentResolver OutputStream; the bytes must not
            // depend on the destination, otherwise the phone would save a different wallpaper.
            ByteArrayOutputStream sink = new ByteArrayOutputStream();
            renderer.writeBmp(sink);
            byte[] fileBytes = java.nio.file.Files.readAllBytes(bmp.toPath());
            boolean sameBytes = Arrays.equals(sink.toByteArray(), fileBytes);
            check("theme " + name + ": streamed export is byte-identical to the file", sameBytes,
                    sameBytes ? sink.size() + " bytes both ways" : "bytes differ");
            bmp.delete();
        }

        System.out.println();
        System.out.println("== messages a user can actually type ==");
        String[] messages = {
                "STAY CURIOUS", "I", "DOUBLE  SPACED", "lowercase stays lowercase",
                "1234567890 !?.,:;'\"-+()",
                "a very long sentence that the greedy wrapper has to fold into several lines",
                "h\u00e9llo", "\u65e5\u672c\u8a9e", "emoji \ud83d\ude00 test", "", "   ", "////", "%%%",
        };
        for (String message : messages) {
            String label = "message [" + message + "]";
            try {
                Renderer renderer = Renderer.create(message, 360, 800, W_MM, H_MM, "slate");
                int[] pixels = renderer.renderArgb();
                check(label, pixels.length == 360 * 800,
                        "ink " + renderer.inkCount() + ", glyph scale " + renderer.glyphScale());
            } catch (Throwable t) {
                check(label, false, t.getClass().getName() + ": " + t.getMessage());
            }
        }

        System.out.println();
        System.out.println("== glass size from the display metrics ==");
        glass("1080x2400 @ 394 dpi (Pixel-ish)", 1080, 2400, 394f, 394f, true, 65, 72);
        glass("1440x3200 @ 515 dpi (big flagship)", 1440, 3200, 515f, 515f, true, 66, 76);
        glass("1080x2400 @ 420 dpi (logical dpi reported)", 1080, 2400, 420f, 420f, true, 60, 70);
        glass("1080x2400 @ 1000 dpi (nonsense: 2\" phone)", 1080, 2400, 1000f, 1000f, false, 70, 70);
        glass("1080x2400 @ 200 dpi (nonsense: 13\" tablet)", 1080, 2400, 200f, 200f, false, 70, 70);
        glass("800x1280 @ 0 dpi (no data)", 800, 1280, 0f, 0f, false, 70, 70);
        glass("600x1024 @ -1 dpi (garbage)", 600, 1024, -1f, -1f, false, 70, 70);

        System.out.println();
        System.out.println("== screen sizes ==");
        int[][] sizes = {{320, 480}, {480, 800}, {720, 1280}, {1080, 1920}, {1440, 3200}, {100, 100}};
        for (int[] size : sizes) {
            try {
                Renderer renderer = Renderer.create("OK", size[0], size[1], W_MM, H_MM, "slate");
                check(size[0] + "x" + size[1], renderer.renderArgb().length == size[0] * size[1],
                        "ink " + renderer.inkCount());
            } catch (Throwable t) {
                check(size[0] + "x" + size[1], false, t.getClass().getName() + ": " + t.getMessage());
            }
        }

        System.out.println();
        System.out.println(failures == 0 ? "ALL CHECKS PASSED" : failures + " CHECK(S) FAILED");
        if (failures != 0) {
            System.exit(1);
        }
    }
}
