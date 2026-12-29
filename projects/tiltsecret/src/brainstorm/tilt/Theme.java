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

    private static final HashMap<String, Theme> THEMES = new HashMap<String, Theme>();

    static {
        register(new Theme("slate", 0xEAEFF5, 0x243247, 0x10141A, 0x1E2633, 6, 120, 4));
        register(new Theme("ember", 0xFFE9D0, 0x3A2418, 0x140D0A, 0x241812, 6, 120, 4));
        register(new Theme("matrix", 0xCFFFD6, 0x123B1E, 0x06120A, 0x0C2414, 6, 140, 3));
        register(new Theme("mono", 0xFFFFFF, 0x2A2A2A, 0x000000, 0x1A1A1A, 5, 110, 4));
        register(new Theme("paper", 0x141414, 0xD8D2C4, 0xF2EFE6, 0xE4DFD2, 7, 130, 5));
    }

    public Theme(String name, int ink, int band, int backgroundA, int backgroundB,
                 int stripeWidth, int bandRadius, int bandWidth) {
        this.name = name;
        this.ink = ink;
        this.band = band;
        this.backgroundA = backgroundA;
        this.backgroundB = backgroundB;
        this.stripeWidth = stripeWidth;
        this.bandRadius = bandRadius;
        this.bandWidth = bandWidth;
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
        if (!outside && isInk) {
            return ink;
        }
        if (!outside && dist > 0 && dist <= bandRadius) {
            if ((dist / bandWidth) % 2 == 1) {
                return band;
            }
        }
        // Screen-space background: diagonal stripes, so a straight-on glance reads as wallpaper.
        int diagonal = (screenX + screenY / 3) / stripeWidth;
        return (diagonal % 2 == 0) ? backgroundA : backgroundB;
    }
}
