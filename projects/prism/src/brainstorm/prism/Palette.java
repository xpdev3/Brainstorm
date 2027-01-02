package brainstorm.prism;

/**
 * One widget's colour scheme.
 *
 * <p>Seven colours now, and each has a job: two background stops (the vertical ramp), the ink for
 * display type, a dim for labels and tracks, an accent and a partner for gradients along a bar or a
 * ring, and a bloom — the colour of the "wallpaper" that shows through the glass in the upper-left.
 * A new look is still one entry here.</p>
 */
public final class Palette {

    public final String name;
    public final int backgroundTop;   // 0xRRGGBB
    public final int backgroundBottom;
    public final int ink;             // the clock and the numbers
    public final int dim;             // labels, the track behind the bar and the ring
    public final int accent;          // the start of a fill, the active page dot
    public final int accent2;         // the far end of a fill gradient
    public final int bloom;           // the light behind the glass

    public Palette(String name, int backgroundTop, int backgroundBottom,
                   int ink, int dim, int accent) {
        this(name, backgroundTop, backgroundBottom, ink, dim, accent, accent, accent);
    }

    public Palette(String name, int backgroundTop, int backgroundBottom,
                   int ink, int dim, int accent, int accent2, int bloom) {
        this.name = name;
        this.backgroundTop = backgroundTop;
        this.backgroundBottom = backgroundBottom;
        this.ink = ink;
        this.dim = dim;
        this.accent = accent;
        this.accent2 = accent2;
        this.bloom = bloom;
    }

    /** True when the type is darker than the surface, which flips the edge and sheen maths. */
    public boolean isLight() {
        return luminance(ink) < luminance(backgroundTop);
    }

    /** Looks a palette up by name; unknown names fall back to midnight rather than throwing. */
    public static Palette byName(String name) {
        String key = name == null ? "" : name.toLowerCase();
        Palette found = presets()[0];
        for (Palette palette : presets()) {
            if (palette.name.equals(key)) {
                found = palette;
            }
        }
        return found;
    }

    public static Palette[] presets() {
        return new Palette[]{
                // deep blue-black, lit by an electric bloom; the reference look
                new Palette("midnight", 0x0A0E1C, 0x101A31,
                        0xEEF3FF, 0x94A3C8, 0x6C8CFF, 0xA98BFF, 0x2A46B8),
                // near-black and silver: monochrome, no colour to lean on
                new Palette("obsidian", 0x08090C, 0x15171D,
                        0xF5F7FA, 0x9099A9, 0xD6DEEA, 0x9AA7BE, 0x3C4557),
                // dark teal, mint into violet
                new Palette("aurora", 0x04191E, 0x0A2B33,
                        0xE8FFFB, 0x8FC0C4, 0x37E3C0, 0x7C6BFF, 0x0E8A78),
                // warm paper and terracotta: the light look that is not just white
                new Palette("porcelain", 0xFCFAF6, 0xEEE7D9,
                        0x16171B, 0x6A6553, 0xC2410C, 0xE88B3C, 0xFFD9A8),
                // blush paper and rose
                new Palette("sakura", 0xFFF7F4, 0xF3DED8,
                        0x2A1720, 0x7C5A60, 0xD6336C, 0xF2A05C, 0xFFC9B8),
        };
    }

    /** WCAG relative luminance, shared with {@link Audit}. */
    public static double luminance(int colour) {
        return 0.2126 * channel((colour >> 16) & 0xFF)
                + 0.7152 * channel((colour >> 8) & 0xFF)
                + 0.0722 * channel(colour & 0xFF);
    }

    private static double channel(int value) {
        double c = value / 255.0;
        return c <= 0.03928 ? c / 12.92 : Math.pow((c + 0.055) / 1.055, 2.4);
    }

    public String hex(int colour) {
        return String.format("#%06X", colour & 0xFFFFFF);
    }
}
