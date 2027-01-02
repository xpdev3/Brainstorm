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
 *   java brainstorm.prism.Prism --verify
 * </pre>
 *
 * <p>Pure JDK: {@code java.util.zip.Deflater} writes the PNG, so there is no image library and no
 * BMP-then-convert step. This is the same {@link Renderer} the widget uses on the phone.</p>
 */
public final class Prism {

    private Prism() {
    }

    private static String usage() {
        StringBuilder names = new StringBuilder();
        for (String name : WidgetSpec.presetNames()) {
            if (names.length() > 0) {
                names.append(" | ");
            }
            names.append(name);
        }
        return ""
                + "usage: Prism [options]\n"
                + "  --preset NAME     " + names + " (default midnight)\n"
                + "  --size WxH        widget size in px (default 320x320)\n"
                + "  --time HH:MM      clock text (default 09:41)\n"
                + "  --date TEXT       label under the clock (default \"MON 29 DEC\")\n"
                + "  --progress N      0..100 for the ring and the bar (default 62)\n"
                + "  --page N          page to draw, 0 = clock, 1 = insight (default 0)\n"
                + "  --tracking X      label letter-spacing in font units (default: preset's)\n"
                + "  --grain X         0..1 surface grain (default 0.55)\n"
                + "  --accented        draw the monochrome tinted-home-screen version\n"
                + "  --no-date         hide the date label\n"
                + "  --no-bar          hide the progress bar\n"
                + "  --no-dots         hide the page dots\n"
                + "  --no-shadow       hide the short drop shadow\n"
                + "  --no-sheen        hide the glass highlight\n"
                + "  --describe        print this preset's numbers and exit\n"
                + "  --out FILE.png    write one widget\n"
                + "  --sheet FILE.png  write every preset at two sizes\n"
                + "  --list            print the preset names\n"
                + "  --verify          audit every preset at four sizes (exit 1 on failure)\n";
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
        boolean describe = false;
        String out = null;
        String sheet = null;

        // read the flags that only adjust a spec first, so --describe reports the real numbers
        WidgetSpec spec = WidgetSpec.byName(preset, width, height);
        for (int i = 0; i < args.length; i++) {
            String arg = args[i];
            if (arg.equals("--list")) {
                for (String name : WidgetSpec.presetNames()) {
                    System.out.println(name);
                }
                return;
            } else if (arg.equals("--preset")) {
                preset = args[++i];
                spec = WidgetSpec.byName(preset, width, height);
            } else if (arg.equals("--size")) {
                String[] parts = args[++i].toLowerCase().split("x");
                width = Integer.parseInt(parts[0].trim());
                height = Integer.parseInt(parts[1].trim());
                spec = WidgetSpec.byName(preset, width, height);
            } else if (arg.equals("--time")) {
                time = args[++i];
            } else if (arg.equals("--date")) {
                date = args[++i];
            } else if (arg.equals("--progress")) {
                progress = Integer.parseInt(args[++i]);
            } else if (arg.equals("--page")) {
                page = Integer.parseInt(args[++i]);
            } else if (arg.equals("--tracking")) {
                spec.tracking = Double.parseDouble(args[++i]);
            } else if (arg.equals("--grain")) {
                spec.grain = Double.parseDouble(args[++i]);
            } else if (arg.equals("--accented")) {
                spec.accented = true;
            } else if (arg.equals("--no-date")) {
                showDate = false;
            } else if (arg.equals("--no-bar")) {
                showBar = false;
            } else if (arg.equals("--no-dots")) {
                showDots = false;
            } else if (arg.equals("--no-shadow")) {
                spec.shadow = 0;
            } else if (arg.equals("--no-sheen")) {
                spec.sheen = 0;
            } else if (arg.equals("--describe")) {
                describe = true;
            } else if (arg.equals("--out")) {
                out = args[++i];
            } else if (arg.equals("--sheet")) {
                sheet = args[++i];
            } else if (arg.equals("--verify")) {
                verify();
                System.exit(0);
            } else if (arg.equals("--help") || arg.equals("-h")) {
                System.out.print(usage());
                return;
            } else {
                System.err.print("unknown option " + arg + "\n" + usage());
                System.exit(2);
            }
        }
        spec.showDate = showDate;
        spec.showBar = showBar;
        spec.showDots = showDots;

        if (describe) {
            System.out.println(describe(spec));
            return;
        }
        if (sheet != null) {
            Frame frame = contactSheet(time, date, progress);
            write(sheet, frame);
            System.out.println("wrote " + sheet + "  " + frame.width + "x" + frame.height);
        }
        if (out != null) {
            Frame frame = new Frame(
                    new Renderer().render(spec, time, date, progress, page), width, height);
            write(out, frame);
            System.out.println("wrote " + out + "  " + width + "x" + height + "  " + preset
                    + (spec.accented ? " (accented)" : "") + "  page " + page);
        }
        if (sheet == null && out == null) {
            System.out.print(usage());
        }
    }

    // -- describe -------------------------------------------------------------

    /**
     * The resolved numbers behind one look, as {@code key=value} lines.
     *
     * <p>The preview page parses this instead of keeping its own copy of the geometry, so the page
     * cannot drift away from the engine it is showing.</p>
     */
    private static String describe(WidgetSpec spec) {
        Palette palette = spec.effectivePalette();
        StringBuilder text = new StringBuilder();
        text.append("size=").append(spec.width).append(" x ").append(spec.height).append('\n');
        text.append("corner=").append(spec.corner).append(" px\n");
        text.append("padding=").append(spec.padding).append(" px\n");
        text.append("weight=").append(String.format("%.3f", spec.weight))
                .append(" of digit height\n");
        text.append("tracking=").append(String.format("%.2f", spec.tracking))
                .append(" font units\n");
        text.append("grain=").append(String.format("%.2f", spec.grain)).append('\n');
        text.append("sheen=").append(String.format("%.2f", spec.sheen)).append('\n');
        text.append("shadow=").append(String.format("%.2f", spec.shadow)).append('\n');
        text.append("mode=").append(spec.accented ? "accented (mono)" : "full colour").append('\n');
        text.append("palette=").append(palette.name).append(" ")
                .append(palette.hex(palette.backgroundTop)).append(" -> ")
                .append(palette.hex(palette.backgroundBottom)).append('\n');
        text.append("accent=").append(palette.hex(palette.accent)).append(" -> ")
                .append(palette.hex(palette.accent2)).append('\n');
        text.append("bloom=").append(palette.hex(palette.bloom)).append('\n');
        return text.toString();
    }

    // -- audit ----------------------------------------------------------------

    /**
     * Renders every preset at four sizes through {@link Audit} and prints the measurements.
     *
     * <p>Exit code is 0 only when every line passes, so this is usable as a build gate. The second
     * block repeats the 320 square in accented mode: a widget that only works in full colour is half
     * a widget.</p>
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
        for (String name : names) {
            WidgetSpec accented = WidgetSpec.byName(name, 320, 320);
            accented.accented = true;
            Audit.Report report = Audit.of(accented);
            System.out.println(report.line());
            ok = ok && report.passes();
        }
        System.out.println(ok ? "audit: PASS" : "audit: FAIL");
        if (!ok) {
            System.exit(1);
        }
    }

    // -- contact sheet --------------------------------------------------------

    /**
     * Every preset, twice: the clock page square on top, the insight page wide underneath.
     *
     * <p>Top row answers "what does it look like", bottom row answers "is there a second page".</p>
     */
    private static Frame contactSheet(String time, String date, int progress) {
        String[] names = WidgetSpec.presetNames();
        int cell = 320;
        int wide = 160;
        int margin = 48;
        int gap = 36;
        int labelGap = 44;

        int width = margin * 2 + names.length * cell + (names.length - 1) * gap;
        int height = margin * 2 + labelGap + cell + gap + labelGap + wide;

        int[] px = new int[width * height];
        for (int y = 0; y < height; y++) {
            // a wallpaper-ish wash, so the sheet reads as a home screen rather than a spec sheet
            int row = Renderer.lerp(0x14151A, 0x08090C, (double) y / height);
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
            blit(px, width, height, x, margin + labelGap + cell + gap + labelGap,
                    renderer.render(wideSpec, time, date, progress, 1), cell, wide);

            int[] caption = Renderer.caption(names[i].toUpperCase(), cell, 22, 9.5, 2.6, 0xB9C0CF);
            blit(px, width, height, x, margin - 4, caption, cell, 22);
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
