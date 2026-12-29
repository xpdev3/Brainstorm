package brainstorm.tilt;

import java.util.ArrayList;

/**
 * The hidden message: a virtual, high-resolution monochrome canvas.
 *
 * <p>Coordinates are canvas pixels. Row 0 is the <b>top</b> of the message, which the projector
 * maps to the far edge of the phone; the last row is the bottom of the message and maps near the
 * charging port. Nothing in this class knows anything about the phone or the optics — it just
 * paints ink into a {@code boolean[][]}.</p>
 */
public final class Canvas {

    public final int width;
    public final int height;
    public final boolean[][] ink;

    public Canvas(int width, int height) {
        if (width <= 0 || height <= 0) {
            throw new IllegalArgumentException("Canvas must be at least 1x1");
        }
        this.width = width;
        this.height = height;
        this.ink = new boolean[height][width];
    }

    public void clear() {
        for (int r = 0; r < height; r++) {
            for (int c = 0; c < width; c++) {
                ink[r][c] = false;
            }
        }
    }

    public boolean inside(int r, int c) {
        return r >= 0 && r < height && c >= 0 && c < width;
    }

    public void set(int r, int c) {
        if (inside(r, c)) {
            ink[r][c] = true;
        }
    }

    /** Sets one virtual pixel of a scaled glyph block, i.e. a scale x scale square. */
    private void setBlock(int row, int col, int scale) {
        for (int dy = 0; dy < scale; dy++) {
            for (int dx = 0; dx < scale; dx++) {
                set(row + dy, col + dx);
            }
        }
    }

    /** Width in canvas pixels used by one character, including its trailing gap. */
    public static int advance(int scale) {
        return (GlyphFont.GLYPH_WIDTH + GlyphFont.GLYPH_GAP) * scale;
    }

    /** Draws a single line of text with the top-left corner of the first cell at (x, y). */
    public void stampLine(String line, int x, int y, int scale) {
        int cursor = x;
        for (int i = 0; i < line.length(); i++) {
            byte[] rows = GlyphFont.glyph(line.charAt(i));
            for (int gy = 0; gy < GlyphFont.GLYPH_HEIGHT; gy++) {
                for (int gx = 0; gx < GlyphFont.GLYPH_WIDTH; gx++) {
                    if (GlyphFont.pixel(rows[gy], gx)) {
                        setBlock(y + gy * scale, cursor + gx * scale, scale);
                    }
                }
            }
            cursor += advance(scale);
        }
    }

    /**
     * Greedy word wrap.
     *
     * <p>Keeps adding words to the current line while the measured width (characters * advance)
     * still fits in {@code maxColumns}; a single word longer than the line is hard-split so we can
     * never loop forever.</p>
     */
    public static String[] wrap(String text, int maxColumns) {
        if (maxColumns < 1) {
            maxColumns = 1;
        }
        String[] words = text.trim().split("\\s+");
        ArrayList<String> lines = new ArrayList<String>();
        StringBuilder line = new StringBuilder();
        for (int i = 0; i < words.length; i++) {
            String word = words[i];
            while (word.length() > maxColumns) {
                if (line.length() > 0) {
                    lines.add(line.toString());
                    line.setLength(0);
                }
                lines.add(word.substring(0, maxColumns));
                word = word.substring(maxColumns);
            }
            if (line.length() == 0) {
                line.append(word);
            } else if (line.length() + 1 + word.length() <= maxColumns) {
                line.append(' ').append(word);
            } else {
                lines.add(line.toString());
                line.setLength(0);
                line.append(word);
            }
        }
        if (line.length() > 0) {
            lines.add(line.toString());
        }
        if (lines.isEmpty()) {
            lines.add("");
        }
        return lines.toArray(new String[lines.size()]);
    }

    /**
     * Lays the message out on the canvas: greedy wrap to the available width, vertical centring,
     * and per-line horizontal centring. Returns the number of lines drawn.
     */
    public int drawMessage(String text, int scale, int margin) {
        if (scale < 1) {
            scale = 1;
        }
        int usable = width - 2 * margin;
        int maxColumns = Math.max(1, usable / advance(scale));
        String[] lines = wrap(text, maxColumns);

        int lineHeight = (GlyphFont.GLYPH_HEIGHT + 3) * scale;
        int blockHeight = lines.length * lineHeight - 3 * scale;
        int y = (height - blockHeight) / 2;
        if (y < 0) {
            y = 0;
        }
        for (int i = 0; i < lines.length; i++) {
            int lineWidth = Math.max(0, lines[i].length() * advance(scale) - GlyphFont.GLYPH_GAP * scale);
            int x = (width - lineWidth) / 2;
            stampLine(lines[i], Math.max(0, x), y + i * lineHeight, scale);
        }
        return lines.length;
    }

    /** Euclid-style filled/outlined disc used by the calibration target. */
    public void outlineCircle(int cx, int cy, int radius, int thickness) {
        for (int r = cy - radius - thickness; r <= cy + radius + thickness; r++) {
            for (int c = cx - radius - thickness; c <= cx + radius + thickness; c++) {
                double dr = r - cy;
                double dc = c - cx;
                double d = Math.sqrt(dr * dr + dc * dc);
                if (d >= radius - thickness && d <= radius + thickness) {
                    set(r, c);
                }
            }
        }
    }

    public void filledRect(int r0, int c0, int r1, int c1) {
        for (int r = r0; r <= r1; r++) {
            for (int c = c0; c <= c1; c++) {
                set(r, c);
            }
        }
    }

    public void line(int r0, int c0, int r1, int c1, int thickness) {
        int steps = Math.max(Math.abs(r1 - r0), Math.abs(c1 - c0));
        if (steps == 0) {
            set(r0, c0);
            return;
        }
        for (int s = 0; s <= steps; s++) {
            double t = (double) s / (double) steps;
            int r = (int) Math.round(r0 + (r1 - r0) * t);
            int c = (int) Math.round(c0 + (c1 - c0) * t);
            for (int dr = -thickness / 2; dr <= thickness / 2; dr++) {
                for (int dc = -thickness / 2; dc <= thickness / 2; dc++) {
                    set(r + dr, c + dc);
                }
            }
        }
    }

    /** Counts ink pixels, used for sanity checks in the CLI and in tests. */
    public int inkCount() {
        int n = 0;
        for (int r = 0; r < height; r++) {
            for (int c = 0; c < width; c++) {
                if (ink[r][c]) {
                    n++;
                }
            }
        }
        return n;
    }
}
