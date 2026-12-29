package brainstorm.tilt;

import java.util.HashMap;

/**
 * Colour themes for the camouflage layer.
 *
 * <p>Every theme is just four 24-bit colours plus a stripe width. The renderer decides
 * <em>which</em> colour a sample gets; the theme only decides <em>what</em> those colours are, which
 * keeps the optics code free of palette logic.</p>
 */
public final class Theme {

    public final String name;
    public final int ink;          // the hidden letters
    public final int band;         // distance-field contour band around the letters
    public final int backgroundA;  // screen-space stripe, even
    public final int backgroundB;  // screen-space stripe, odd
    public final int stripeWidth;  // px per stripe
    public final int bandRadius;   // how far the contour field reaches (virtual px)
    public final int bandWidth;    // px per contour ring
    public final int comb;         // >0: dice the ink into horizontal bands this tall (px)
    public final boolean softBand; // true: the contour ring is a smooth ramp, not a hard band

    private static final HashMap<String, Theme> THEMES = new HashMap<String, Theme>();

    static {
        // 1.0 - 1.2.3 themes: hard contour rings, solid ink. Their output must not change.
        register(new Theme("slate", 0xEAEFF5, 0x243247, 0x10141A, 0x1E2633, 6, 120, 4));
        register(new Theme("ember", 0xFFE9D0, 0x3A2418, 0x140D0A, 0x241812, 6, 120, 4));
        register(new Theme("matrix", 0xCFFFD6, 0x123B1E, 0x06120A, 0x0C2414, 6, 140, 3));
        register(new Theme("mono", 0xFFFFFF, 0x2A2A2A, 0x000000, 0x1A1A1A, 5, 110, 4));
        register(new Theme("paper", 0x141414, 0xD8D2C4, 0xF2EFE6, 0xE4DFD2, 7, 130, 5));

        // 1.3 calibres of the same trick: a wide soft halo instead of a hard hexagon, and three
        // ink treatments from loud to invisible. Same optics, different camouflage.
        register(new Theme("sculpt", 0xDCE6F4, 0x2C3A52, 0x10141A, 0x1E2633, 6, 200, 7, 0, true));
        register(new Theme("dusk", 0xEAEFF5, 0x2C3A52, 0x10141A, 0x1E2633, 6, 200, 7, 8, true));
        register(new Theme("veil", 0x6E4630, 0x252D3B, 0x10141A, 0x1E2633, 6, 200, 7, 0, true));
    }

    public Theme(String name, int ink, int band, int backgroundA, int backgroundB,
                 int stripeWidth, int bandRadius, int bandWidth) {
        this(name, ink, band, backgroundA, backgroundB, stripeWidth, bandRadius, bandWidth, 0, false);
    }

    /**
     * @param comb     dice the letters into horizontal bands this tall, 0 to leave them solid —
     *                 at the eye the bands are compressed below one pixel and merge, while a flat
     *                 glance sees dashes instead of letters
     * @param softBand draw the contour field as a continuous ramp (an embossed halo) rather than
     *                 alternating rings
     */
    public Theme(String name, int ink, int band, int backgroundA, int backgroundB,
                 int stripeWidth, int bandRadius, int bandWidth, int comb, boolean softBand) {
        this.name = name;
        this.ink = ink;
        this.band = band;
        this.backgroundA = backgroundA;
        this.backgroundB = backgroundB;
        this.stripeWidth = stripeWidth;
        this.bandRadius = bandRadius;
        this.bandWidth = bandWidth;
        this.comb = comb;
        this.softBand = softBand;
    }

    private static void register(Theme t) {
        THEMES.put(t.name, t);
    }

    public static Theme byName(String name) {
        Theme t = THEMES.get(name == null ? "" : name.toLowerCase());
        if (t == null) {
            t = THEMES.get("slate");
        }
        return t;
    }

    public static String[] names() {
        return THEMES.keySet().toArray(new String[THEMES.size()]);
    }

    /**
     * Picks the colour of one sample.
     *
     * @param isInk      whether the virtual canvas has ink at this sample
     * @param dist       BFS distance of the sample to the nearest stroke
     * @param screenX    screen pixel column (for the camouflage stripes)
     * @param screenY    screen pixel row
     * @param outside    true when the sample missed the virtual canvas entirely
     */
    public int sample(boolean isInk, int dist, int screenX, int screenY, boolean outside) {
        // Screen-space background: diagonal stripes, so a straight-on glance reads as wallpaper.
        int diagonal = (screenX + screenY / 3) / stripeWidth;
        int background = (diagonal % 2 == 0) ? backgroundA : backgroundB;
        if (!outside && isInk) {
            if (comb > 0) {
                // Dice the stroke into bands: merged from the eye, dashes from everywhere else.
                return (screenY % comb) < (comb / 2) ? ink : background;
            }
            return ink;
        }
        if (!outside && dist > 0 && dist <= bandRadius) {
            if (softBand) {
                // A continuous ring ramp: light falling off the letters, no hard contour edges.
                double falloff = 1.0 - (double) dist / bandRadius;
                double ring = 0.5 + 0.5 * Math.cos(dist * Math.PI / bandWidth);
                return blend(background, band, falloff * (0.35 + 0.65 * ring));
            }
            if ((dist / bandWidth) % 2 == 1) {
                return band;
            }
        }
        return background;
    }

    /** Linear blend between two 24-bit colours, {@code t} held to 0..1. */
    private static int blend(int from, int to, double t) {
        if (t <= 0) {
            return from;
        }
        if (t >= 1) {
            return to;
        }
        int r = (int) Math.round(((from >> 16) & 0xFF) * (1 - t) + ((to >> 16) & 0xFF) * t);
        int g = (int) Math.round(((from >> 8) & 0xFF) * (1 - t) + ((to >> 8) & 0xFF) * t);
        int b = (int) Math.round((from & 0xFF) * (1 - t) + (to & 0xFF) * t);
        return (r << 16) | (g << 8) | b;
    }
}
