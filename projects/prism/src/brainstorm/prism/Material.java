package brainstorm.prism;

/**
 * The material: what a widget's surface is made of, before any content lands on it.
 *
 * <p>The first version of Prism drew a two-stop vertical ramp and a flat 6% rim, and it looked like
 * a gradient rectangle. What makes a dark card read as a physical object is a small, fixed set of
 * moves borrowed from current widget design:</p>
 *
 * <ul>
 *   <li><b>One light, from above.</b> The ramp brightens towards the top and nowhere else.</li>
 *   <li><b>A wall of colour behind the glass.</b> A wide radial bloom of the palette's bloom colour
 *       in the upper-left, plus a much fainter counter-tint lower-right — the "wallpaper" showing
 *       through, which is what makes a translucent card look expensive instead of grey.</li>
 *   <li><b>A sheen, capped.</b> A white vertical gradient over the top third at roughly 10%, not
 *       the 35% that reads as plastic shine.</li>
 *   <li><b>An edge, two pixels.</b> One light line along the top edge and one dark line along the
 *       bottom. Most recreations skip this and that is why they look pasted on.</li>
 *   <li><b>Grain, about 2%.</b> Deterministic noise that kills gradient banding on OLED.</li>
 *   <li><b>A short shadow.</b> Tight, downward, inside the transparent margin — a long blurred
 *       shadow reads as floating, not resting.</li>
 * </ul>
 *
 * <p>Everything here is a pure function of the palette, the position and a couple of knobs, so
 * {@link Audit} can subtract it and tell content apart from material.</p>
 */
final class Material {

    private Material() {
    }

    /**
     * The surface colour at a point of the card.
     *
     * @param u     0 at the left edge, 1 at the right
     * @param v     0 at the top edge, 1 at the bottom
     * @param sheen 0..1, the strength of the glass highlight
     * @param light true for a light palette (ink darker than the background)
     * @param flat  accented/flat mode: no bloom, no sheen, just the ramp
     */
    static int background(Palette palette, double u, double v, double sheen, boolean light,
                          boolean flat) {
        int base = Renderer.lerp(palette.backgroundTop, palette.backgroundBottom,
                v * 0.94 + 0.03);
        if (flat) {
            return base;
        }

        // the wall behind the glass: one big light in the upper left
        double primary = Math.exp(-3.0 * ellipse(u, v, 0.06, -0.14, 1.02, 0.92));
        base = Renderer.blend(base, palette.bloom, primary * (light ? 0.30 : 0.52));

        // and a faint counter-tint in the lower right, so it does not read as one flat glow
        double counter = Math.exp(-4.2 * ellipse(u, v, 1.02, 1.06, 0.82, 0.78));
        base = Renderer.blend(base, palette.accent2, counter * (light ? 0.10 : 0.16));

        // the sheen: bright at the very top, gone by 45% of the card
        if (sheen > 0) {
            double fall = Math.max(0, 1 - v / 0.62);
            base = Renderer.blend(base, 0xFFFFFF, sheen * fall * fall * (light ? 0.30 : 0.11));
        }
        return base;
    }

    /** Normalised radial distance from an ellipse centre; 0 at the centre, 1 on the ellipse. */
    private static double ellipse(double u, double v, double cx, double cy, double rx, double ry) {
        double dx = (u - cx) / rx;
        double dy = (v - cy) / ry;
        return Math.sqrt(dx * dx + dy * dy);
    }

    /**
     * The two-pixel edge: a light line along the top and left, a dark line along the bottom and right.
     *
     * <p>Runs at final resolution, after the downsample, so the lines are one device pixel and stay
     * one device pixel at every size. On a rounded corner both cases apply and the two mix, which is
     * what a real bevel does.</p>
     */
    static void edge(int[] argb, int width, int height, boolean lightSurface, double strength) {
        if (strength <= 0) {
            return;
        }
        byte[] alpha = new byte[width * height];
        for (int i = 0; i < alpha.length; i++) {
            alpha[i] = (byte) ((argb[i] >>> 24) & 0xFF);
        }
        int lightColour = 0xFFFFFF;
        int darkColour = 0x000000;
        double lightAmount = (lightSurface ? 0.55 : 0.17) * strength;
        double darkAmount = (lightSurface ? 0.10 : 0.26) * strength;

        int[] copy = argb.clone();
        for (int y = 1; y < height - 1; y++) {
            for (int x = 1; x < width - 1; x++) {
                int index = y * width + x;
                if ((copy[index] >>> 24) != 255) {
                    continue;
                }
                boolean openAbove = (alpha[index - width] & 0xFF) < 250;
                boolean openBelow = (alpha[index + width] & 0xFF) < 250;
                boolean openLeft = (alpha[index - 1] & 0xFF) < 250;
                boolean openRight = (alpha[index + 1] & 0xFF) < 250;
                if (!openAbove && !openBelow && !openLeft && !openRight) {
                    continue;
                }
                double lit = (openAbove ? 1.0 : 0) + (openLeft ? 0.55 : 0);
                double shade = (openBelow ? 1.0 : 0) + (openRight ? 0.55 : 0);
                lit = Math.min(1.0, lit);
                shade = Math.min(1.0, shade);
                int colour = copy[index] | 0xFF000000;
                if (lit > 0) {
                    colour = Renderer.blend(colour & 0xFFFFFF, lightColour, lightAmount * lit) | 0xFF000000;
                }
                if (shade > 0) {
                    colour = Renderer.blend(colour & 0xFFFFFF, darkColour, darkAmount * shade) | 0xFF000000;
                }
                argb[index] = colour;
            }
        }
    }

    /** Deterministic grain, +-3 levels at full strength: enough to kill banding, invisible as noise. */
    static void grain(int[] argb, int width, int height, double amount) {
        if (amount <= 0) {
            return;
        }
        double amplitude = 3.0 * Math.max(0, Math.min(1, amount));
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                int index = y * width + x;
                if ((argb[index] >>> 24) == 0) {
                    continue;
                }
                double noise = hash(x, y) * amplitude;
                int r = clamp(((argb[index] >> 16) & 0xFF) + noise);
                int g = clamp(((argb[index] >> 8) & 0xFF) + noise);
                int b = clamp((argb[index] & 0xFF) + noise);
                argb[index] = (argb[index] & 0xFF000000) | (r << 16) | (g << 8) | b;
            }
        }
    }

    /** -1..1 from a pair of coordinates: stable across runs, so a build is reproducible. */
    private static double hash(int x, int y) {
        int h = x * 374761393 + y * 668265263;
        h = (h ^ (h >>> 13)) * 1274126177;
        h ^= h >>> 16;
        return ((h & 0xFF) / 127.5) - 1.0;
    }

    /**
     * A short shadow under the card, drawn inside the transparent margin.
     *
     * <p>Blurs the card's own alpha channel, pushes it down a couple of pixels and composites it
     * underneath. The blur radius is clamped by the padding so the outermost pixels of the frame
     * stay fully transparent — {@link Audit} checks that, and a widget that bleeds into its own
     * grid cell is a bug on the launcher, not a style.</p>
     */
    static void shadow(int[] argb, int width, int height, double amount, int padding) {
        if (amount <= 0 || padding < 4) {
            return;
        }
        int radius = Math.max(1, Math.min(width / 56, (padding - 3) / 2));
        float[] source = new float[width * height];
        for (int i = 0; i < source.length; i++) {
            source[i] = ((argb[i] >>> 24) & 0xFF) / 255f;
        }
        int offset = Math.max(1, Math.round(padding * 0.35f));
        float[] blurred = new float[width * height];
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                int sy = y - offset;
                if (sy < 0) {
                    continue;
                }
                blurred[y * width + x] = source[sy * width + x];
            }
        }
        blurred = boxBlur(blurred, width, height, radius);
        blurred = boxBlur(blurred, width, height, radius);

        double strength = 0.62 * Math.max(0, Math.min(1, amount));
        for (int i = 0; i < argb.length; i++) {
            double shade = blurred[i] * strength;
            if (shade <= 0.002) {
                continue;
            }
            int pixel = argb[i];
            double alpha = ((pixel >>> 24) & 0xFF) / 255.0;
            double outAlpha = alpha + shade * (1 - alpha);
            int r = (int) Math.round(((pixel >> 16) & 0xFF) * alpha / outAlpha);
            int g = (int) Math.round(((pixel >> 8) & 0xFF) * alpha / outAlpha);
            int b = (int) Math.round((pixel & 0xFF) * alpha / outAlpha);
            argb[i] = ((int) Math.round(outAlpha * 255) << 24)
                    | (clamp(r) << 16) | (clamp(g) << 8) | clamp(b);
        }
    }

    private static float[] boxBlur(float[] source, int width, int height, int radius) {
        float[] horizontal = new float[source.length];
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                float sum = 0;
                int count = 0;
                for (int k = -radius; k <= radius; k++) {
                    int sx = x + k;
                    if (sx < 0 || sx >= width) {
                        continue;
                    }
                    sum += source[y * width + sx];
                    count++;
                }
                horizontal[y * width + x] = sum / count;
            }
        }
        float[] vertical = new float[source.length];
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                float sum = 0;
                int count = 0;
                for (int k = -radius; k <= radius; k++) {
                    int sy = y + k;
                    if (sy < 0 || sy >= height) {
                        continue;
                    }
                    sum += horizontal[sy * width + x];
                    count++;
                }
                vertical[y * width + x] = sum / count;
            }
        }
        return vertical;
    }

    private static int clamp(double value) {
        int rounded = (int) Math.round(value);
        return rounded < 0 ? 0 : (rounded > 255 ? 255 : rounded);
    }
}
