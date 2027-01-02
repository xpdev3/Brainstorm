package brainstorm.prism;

/**
 * Everything a widget can be told to be.
 *
 * <p>This is the customisation surface: a palette, six numbers and four switches. It is a plain
 * mutable object on purpose — the Android side fills one in from {@code SharedPreferences}, the
 * CLI fills one in from flags, and {@link Renderer} does not care which.</p>
 */
public final class WidgetSpec {

    public String preset;             // name, for reporting
    public Palette palette;

    public int width;                 // px
    public int height;

    public int corner;                // corner radius, px
    public int padding;               // transparent margin around the card, px
    public double weight;             // clock stroke weight as a fraction of digit height
    public int labelScale;            // 5x7 label scale, integer

    public boolean showDate = true;
    public boolean showBar = true;
    public boolean showDots = true;   // page indicator
    public int pages = 2;             // 1 disables the dots

    public WidgetSpec(String preset, Palette palette, int width, int height,
                      int corner, int padding, double weight, int labelScale) {
        this.preset = preset;
        this.palette = palette;
        this.width = width;
        this.height = height;
        this.corner = corner;
        this.padding = padding;
        this.weight = weight;
        this.labelScale = labelScale;
    }

    /** A named look at a given size: the CLI's {@code --preset} and the app's theme picker. */
    public static WidgetSpec byName(String name, int width, int height) {
        String key = name == null ? "" : name.toLowerCase();
        double scale = width / 320.0;         // every number below is authored at 320 px wide
        Palette palette = Palette.byName(key);
        if (key.equals("porcelain")) {
            return new WidgetSpec(key, palette, width, height,
                    round(48 * scale), round(10 * scale), 0.125, Math.max(2, round(2 * scale)));
        }
        if (key.equals("aurora")) {
            return new WidgetSpec(key, palette, width, height,
                    round(64 * scale), round(8 * scale), 0.105, Math.max(2, round(2 * scale)));
        }
        if (key.equals("graphite")) {
            return new WidgetSpec(key, palette, width, height,
                    round(40 * scale), round(12 * scale), 0.135, Math.max(2, round(2 * scale)));
        }
        return new WidgetSpec(key, palette, width, height,        // midnight
                round(52 * scale), round(10 * scale), 0.115, Math.max(2, round(2 * scale)));
    }

    public static String[] presetNames() {
        Palette[] palettes = Palette.presets();
        String[] names = new String[palettes.length];
        for (int i = 0; i < palettes.length; i++) {
            names[i] = palettes[i].name;
        }
        return names;
    }

    public WidgetSpec copy() {
        WidgetSpec copy = new WidgetSpec(preset, palette, width, height, corner, padding, weight,
                labelScale);
        copy.showDate = showDate;
        copy.showBar = showBar;
        copy.showDots = showDots;
        copy.pages = pages;
        return copy;
    }

    private static int round(double value) {
        return (int) Math.round(value);
    }
}
