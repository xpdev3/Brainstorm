package brainstorm.prism;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.zip.CRC32;
import java.util.zip.Deflater;

/**
 * Command-line front end: render one widget, or a contact sheet of every preset.
 *
 * <pre>
 *   java brainstorm.prism.Prism --list
 *   java brainstorm.prism.Prism --preset aurora --time 09:41 --date "MON 29 DEC" --progress 62 \
 *                               --out out.png
 *   java brainstorm.prism.Prism --sheet sheet.png
 * </pre>
 *
 * <p>Pure JDK: {@code java.util.zip.Deflater} writes the PNG, so there is no image library and no
 * BMP-then-convert step. This is the same {@link Renderer} the widget uses on the phone.</p>
 */
public final class Prism {

    private static final String USAGE = ""
            + "usage: Prism [options]\n"
            + "  --preset NAME     midnight | porcelain | aurora | graphite (default midnight)\n"
            + "  --size WxH        widget size in px (default 320x320)\n"
            + "  --time HH:MM      clock text (default 09:41)\n"
            + "  --date TEXT       label under the clock (default \"MON 29 DEC\")\n"
            + "  --progress N      0..100 for the bar (default 62)\n"
            + "  --page N          page to draw, 0 = clock, 1 = detail (default 0)\n"
            + "  --no-date         hide the date label\n"
            + "  --no-bar          hide the progress bar\n"
            + "  --no-dots         hide the page dots\n"
            + "  --out FILE.png    write one widget\n"
            + "  --sheet FILE.png  write every preset at two sizes\n"
            + "  --list            print the preset names\n"
            + "  --verify          audit every preset at four sizes (exit 1 on failure)\n";

    private Prism() {
    }

    public static void main(String[] args) throws IOException {
        String preset = "midnight";
        int width = 320;
        int height = 320;
        String time = "09:41";
        String date = "MON 29 DEC";
        int progress = 62;
        int page = 0;
        boolean showDate = true;
        boolean showBar = true;
        boolean showDots = true;
        String out = null;
        String sheet = null;

        for (int i = 0; i < args.length; i++) {
            String arg = args[i];
            if (arg.equals("--list")) {
                for (String name : WidgetSpec.presetNames()) {
                    System.out.println(name);
                }
                return;
            } else if (arg.equals("--preset")) {
                preset = args[++i];
            } else if (arg.equals("--size")) {
                String[] parts = args[++i].toLowerCase().split("x");
                width = Integer.parseInt(parts[0].trim());
                height = Integer.parseInt(parts[1].trim());
            } else if (arg.equals("--time")) {
                time = args[++i];
            } else if (arg.equals("--date")) {
                date = args[++i];
            } else if (arg.equals("--progress")) {
                progress = Integer.parseInt(args[++i]);
            } else if (arg.equals("--page")) {
                page = Integer.parseInt(args[++i]);
            } else if (arg.equals("--no-date")) {
                showDate = false;
            } else if (arg.equals("--no-bar")) {
                showBar = false;
            } else if (arg.equals("--no-dots")) {
                showDots = false;
            } else if (arg.equals("--out")) {
                out = args[++i];
            } else if (arg.equals("--sheet")) {
                sheet = args[++i];
            } else if (arg.equals("--verify")) {
                verify();
                System.exit(0);
            } else if (arg.equals("--help") || arg.equals("-h")) {
                System.out.print(USAGE);
                return;
            } else {
                System.err.print("unknown option " + arg + "\n" + USAGE);
                System.exit(2);
            }
        }

        if (sheet != null) {
            Frame frame = contactSheet(time, date, progress);
            write(sheet, frame);
            System.out.println("wrote " + sheet + "  " + frame.width + "x" + frame.height);
        }
        if (out != null) {
            WidgetSpec spec = WidgetSpec.byName(preset, width, height);
            spec.showDate = showDate;
            spec.showBar = showBar;
            spec.showDots = showDots;
            Frame frame = new Frame(new Renderer().render(spec, time, date, progress, page),
                    width, height);
            write(out, frame);
            System.out.println("wrote " + out + "  " + width + "x" + height + "  " + preset
                    + "  page " + page);
        }
        if (sheet == null && out == null) {
            System.out.print(USAGE);
        }
    }

    // -- audit ----------------------------------------------------------------

    /**
     * Renders every preset at four sizes through {@link Audit} and prints the measurements.
     *
     * <p>Exit code is 0 only when every line passes, so this is usable as a build gate.</p>
     */
    private static void verify() {
        int[][] sizes = {{320, 320}, {320, 160}, {240, 240}, {160, 160}};
        boolean ok = true;
        String[] names = WidgetSpec.presetNames();
        for (int[] size : sizes) {
            for (String name : names) {
                Audit.Report report = Audit.of(WidgetSpec.byName(name, size[0], size[1]));
                System.out.println(report.line());
                ok = ok && report.passes();
            }
        }
        System.out.println(ok ? "audit: PASS" : "audit: FAIL");
        if (!ok) {
            System.exit(1);
        }
    }

    // -- contact sheet --------------------------------------------------------

    /**
     * Every preset, twice: the clock page square on top, the detail page wide underneath.
     *
     * <p>Top row answers "what does it look like", bottom row answers "is there a second page".</p>
     */
    private static Frame contactSheet(String time, String date, int progress) {
        String[] names = WidgetSpec.presetNames();
        int cell = 320;
        int wide = 160;
        int margin = 44;
        int gap = 40;
        int labelGap = 30;

        int width = margin * 2 + names.length * cell + (names.length - 1) * gap;
        int height = margin * 2 + labelGap + cell + gap + labelGap + wide;

        int[] px = new int[width * height];
        for (int y = 0; y < height; y++) {
            // gentle vertical wash so the sheet itself looks like a wallpaper
            px[y * width + 0] = 0;
            int row = Renderer.lerp(0x14151A, 0x0A0B0E, (double) y / height);
            for (int x = 0; x < width; x++) {
                px[y * width + x] = 0xFF000000 | row;
            }
        }

        Renderer renderer = new Renderer();
        for (int i = 0; i < names.length; i++) {
            int x = margin + i * (cell + gap);

            WidgetSpec square = WidgetSpec.byName(names[i], cell, cell);
            blit(px, width, height, x, margin + labelGap,
                    renderer.render(square, time, date, progress, 0), cell, cell);

            WidgetSpec wideSpec = WidgetSpec.byName(names[i], cell, wide);
            wideSpec.pages = 2;
            blit(px, width, height, x, margin + labelGap + cell + gap + labelGap,
                    renderer.render(wideSpec, time, date, progress, 1), cell, wide);

            drawLabel(px, width, height, names[i].toUpperCase(), x, margin - 6, cell, 2,
                    0xB9C0CF);
        }
        return new Frame(px, width, height);
    }

    /** Pixels plus the size they were rendered at. */
    static final class Frame {
        final int[] pixels;
        final int width;
        final int height;

        Frame(int[] pixels, int width, int height) {
            this.pixels = pixels;
            this.width = width;
            this.height = height;
        }
    }

    private static void drawLabel(int[] px, int width, int height, String text, int cx, int y,
                                  int cellWidth, int pixel, int colour) {
        int textWidth = Glyphs.textWidth(text) * pixel;
        int x = cx + (cellWidth - textWidth) / 2;
        blitText(px, width, height, text, x, y, pixel, colour);
    }

    static void blitText(int[] px, int width, int height, String text, int x, int y, int pixel,
                         int colour) {
        int cursor = x;
        for (int i = 0; i < text.length(); i++) {
            byte[] glyph = Glyphs.glyph(text.charAt(i));
            if (glyph != null) {
                for (int row = 0; row < glyph.length; row++) {
                    for (int col = 0; col < Glyphs.WIDTH; col++) {
                        if ((glyph[row] & (1 << (Glyphs.WIDTH - 1 - col))) != 0) {
                            fillRect(px, width, height, cursor + col * pixel, y + row * pixel,
                                    pixel, pixel, colour);
                        }
                    }
                }
            }
            cursor += (Glyphs.WIDTH + 1) * pixel;
        }
    }

    private static void fillRect(int[] px, int width, int height, int x, int y, int w, int h,
                                 int colour) {
        for (int yy = Math.max(0, y); yy < Math.min(height, y + h); yy++) {
            for (int xx = Math.max(0, x); xx < Math.min(width, x + w); xx++) {
                px[yy * width + xx] = 0xFF000000 | colour;
            }
        }
    }

    /** Alpha-composites a widget over the sheet. */
    private static void blit(int[] sheet, int sheetWidth, int sheetHeight, int x, int y,
                             int[] pixels, int width, int height) {
        for (int row = 0; row < height; row++) {
            int sy = y + row;
            if (sy < 0 || sy >= sheetHeight) {
                continue;
            }
            for (int col = 0; col < width; col++) {
                int sx = x + col;
                if (sx < 0 || sx >= sheetWidth) {
                    continue;
                }
                int src = pixels[row * width + col];
                int alpha = (src >>> 24) & 0xFF;
                if (alpha == 0) {
                    continue;
                }
                int dst = sheet[sy * sheetWidth + sx];
                int r = (((src >> 16) & 0xFF) * alpha + ((dst >> 16) & 0xFF) * (255 - alpha)) / 255;
                int g = (((src >> 8) & 0xFF) * alpha + ((dst >> 8) & 0xFF) * (255 - alpha)) / 255;
                int b = ((src & 0xFF) * alpha + (dst & 0xFF) * (255 - alpha)) / 255;
                sheet[sy * sheetWidth + sx] = 0xFF000000 | (r << 16) | (g << 8) | b;
            }
        }
    }

    // -- PNG ------------------------------------------------------------------

    private static void write(String path, Frame frame) throws IOException {
        File file = new File(path);
        File parent = file.getAbsoluteFile().getParentFile();
        if (parent != null && !parent.exists()) {
            parent.mkdirs();
        }
        byte[] png = encode(frame.pixels, frame.width, frame.height);
        FileOutputStream out = new FileOutputStream(file);
        try {
            out.write(png);
        } finally {
            out.close();
        }
    }

    static byte[] encode(int[] pixels, int width, int height) throws IOException {
        byte[] raw = new byte[height * (width * 4 + 1)];
        int at = 0;
        for (int y = 0; y < height; y++) {
            raw[at++] = 0;                       // filter: none
            for (int x = 0; x < width; x++) {
                int c = pixels[y * width + x];
                raw[at++] = (byte) ((c >> 16) & 0xFF);
                raw[at++] = (byte) ((c >> 8) & 0xFF);
                raw[at++] = (byte) (c & 0xFF);
                raw[at++] = (byte) ((c >>> 24) & 0xFF);
            }
        }

        Deflater deflater = new Deflater(Deflater.BEST_COMPRESSION);
        deflater.setInput(raw);
        deflater.finish();
        byte[] buffer = new byte[64 * 1024];
        java.io.ByteArrayOutputStream compressed = new java.io.ByteArrayOutputStream();
        while (!deflater.finished()) {
            int n = deflater.deflate(buffer);
            compressed.write(buffer, 0, n);
        }
        deflater.end();

        java.io.ByteArrayOutputStream png = new java.io.ByteArrayOutputStream();
        png.write(new byte[]{(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n'});
        byte[] header = new byte[13];
        putInt(header, 0, width);
        putInt(header, 4, height);
        header[8] = 8;                       // bit depth
        header[9] = 6;                       // colour type: RGBA
        header[10] = 0;                      // deflate
        header[11] = 0;                      // adaptive filtering
        header[12] = 0;                      // no interlace
        chunk(png, "IHDR", header);
        chunk(png, "IDAT", compressed.toByteArray());
        chunk(png, "IEND", new byte[0]);
        return png.toByteArray();
    }

    private static void putInt(byte[] target, int offset, int value) {
        target[offset] = (byte) (value >>> 24);
        target[offset + 1] = (byte) (value >>> 16);
        target[offset + 2] = (byte) (value >>> 8);
        target[offset + 3] = (byte) value;
    }

    private static void chunk(java.io.ByteArrayOutputStream png, String type, byte[] data) {
        putInt(png, data.length);
        byte[] typeBytes = type.getBytes(java.nio.charset.Charset.forName("US-ASCII"));
        png.write(typeBytes, 0, typeBytes.length);
        png.write(data, 0, data.length);
        CRC32 crc = new CRC32();
        crc.update(typeBytes);
        crc.update(data);
        byte[] sum = new byte[4];
        putInt(sum, 0, (int) crc.getValue());
        png.write(sum, 0, 4);
    }

    private static void putInt(java.io.ByteArrayOutputStream out, int value) {
        out.write((value >>> 24) & 0xFF);
        out.write((value >>> 16) & 0xFF);
        out.write((value >>> 8) & 0xFF);
        out.write(value & 0xFF);
    }
}
