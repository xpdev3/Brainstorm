package brainstorm.prism;

/**
 * One widget's colour scheme.
 *
 * <p>Four colours and nothing else. The renderer decides where they go; the palette only decides
 * what they are, which is what makes a new look a one-line change rather than a new drawing.</p>
 */
public final class Palette {

    public final String name;
    public final int backgroundTop;   // 0xRRGGBB
    public final int backgroundBottom;
    public final int ink;             // the clock
    public final int dim;             // labels, the track behind the bar
    public final int accent;          // the bar, the active page dot

    public Palette(String name, int backgroundTop, int backgroundBottom,
                   int ink, int dim, int accent) {
        this.name = name;
        this.backgroundTop = backgroundTop;
        this.backgroundBottom = backgroundBottom;
        this.ink = ink;
        this.dim = dim;
        this.accent = accent;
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
                new Palette("midnight", 0x0B1020, 0x1A2440, 0xEAF0FF, 0x8493BA, 0x6C8CFF),
                new Palette("porcelain", 0xFBF9F5, 0xE8E3D8, 0x17181C, 0x66614F, 0xC2410C),
                new Palette("aurora", 0x07222B, 0x10454F, 0xE6FFFA, 0x86BBC0, 0x3EE0C0),
                new Palette("graphite", 0x17181B, 0x24262B, 0xF2F3F5, 0x8D929C, 0xC3CAD6),
        };
    }
}
