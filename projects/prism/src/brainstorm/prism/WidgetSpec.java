package brainstorm.prism;

/**
 * Everything a widget can be told to be.
 *
 * <p>This is the customisation surface: a palette, seven numbers and five switches. It is a plain
 * mutable object on purpose — the Android side fills one in from {@code SharedPreferences}, the CLI
 * fills one in from flags, and {@link Renderer} does not care which.</p>
 */
public final class WidgetSpec {

    public String preset;             // name, for reporting
    public Palette palette;

    public int width;                 // px
    public int height;

    public int corner;                // corner radius, px
    public int padding;               // transparent margin around the card, px
    public double weight;             // clock stroke weight as a fraction of digit height
    public double tracking;           // label letter-spacing, in font units

    public double grain = 0.55;       // 0..1, surface noise
    public double sheen = 1.0;        // 0..1, the glass highlight
    public double shadow = 1.0;       // 0..1, the short drop shadow inside the margin

    public boolean showDate = true;
    public boolean showBar = true;
    public boolean showDots = true;   // page indicator
    public int pages = 2;             // 1 disables the dots
    public boolean accented = false;  // the monochrome "tinted home screen" rendering

    public WidgetSpec(String preset, Palette palette, int width, int height,
                      int corner, int padding, double weight, double tracking) {
        this.preset = preset;
        this.palette = palette;
        this.width = width;
        this.height = height;
        this.corner = corner;
        this.padding = padding;
        this.weight = weight;
        this.tracking = tracking;
    }

    /** A named look at a given size: the CLI's {@code --preset} and the app's theme picker. */
    public static WidgetSpec byName(String name, int width, int height) {
        String key = name == null ? "" : name.toLowerCase();
        double scale = width / 320.0;         // every number below is authored at 320 px wide
        Palette palette = Palette.byName(key);

        double corner = 74;
        int padding = 12;
        double weight = 0.108;
        double tracking = 1.7;
        if (key.equals("obsidian")) {
            corner = 68;
            weight = 0.100;
            tracking = 2.0;
        } else if (key.equals("aurora")) {
            corner = 80;
            padding = 10;
            weight = 0.104;
            tracking = 1.8;
        } else if (key.equals("porcelain")) {
            corner = 72;
            weight = 0.112;
            tracking = 1.6;
        } else if (key.equals("sakura")) {
            corner = 76;
            weight = 0.106;
            tracking = 1.9;
        }

        int pad = Math.max(2, (int) Math.round(padding * scale));
        int radius = (int) Math.round(corner * scale);
        // a wide card cannot carry a square card's radius without turning into a capsule
        int ceiling = Math.max(8, (int) Math.round((height - 2.0 * pad) * 0.44));
        radius = Math.min(radius, ceiling);
        return new WidgetSpec(key, palette, width, height, radius, pad, weight, tracking);
    }

    public static String[] presetNames() {
        Palette[] palettes = Palette.presets();
        String[] names = new String[palettes.length];
        for (int i = 0; i < palettes.length; i++) {
            names[i] = palettes[i].name;
        }
        return names;
    }

    /**
     * The palette actually drawn.
     *
     * <p>iOS 26 can flatten a widget to a tinted mode where colour disappears and the system draws
     * the glass. Designing that version alongside the full-colour one is the difference between a
     * widget that survives a themed home screen and one that turns into mud, so it is a spec switch
     * rather than an afterthought: no blooms, no sheen, no colour, hierarchy from weight and size
     * only.</p>
     */
    public Palette effectivePalette() {
        if (!accented) {
            return palette;
        }
        boolean light = palette.isLight();
        int bgTop = light ? 0xEBEDF1 : 0x22262E;
        int bgBottom = light ? 0xDBDEE3 : 0x13151A;
        int ink = light ? 0x14161B : 0xFFFFFF;
        int dim = light ? 0x4E535C : 0xB8BEC9;
        return new Palette("accented", bgTop, bgBottom, ink, dim, ink, ink,
                light ? 0xFFFFFF : 0x000000);
    }

    public WidgetSpec copy() {
        WidgetSpec copy = new WidgetSpec(preset, palette, width, height, corner, padding, weight,
                tracking);
        copy.grain = grain;
        copy.sheen = sheen;
        copy.shadow = shadow;
        copy.showDate = showDate;
        copy.showBar = showBar;
        copy.showDots = showDots;
        copy.pages = pages;
        copy.accented = accented;
        return copy;
    }
}
