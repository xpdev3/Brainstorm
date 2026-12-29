package brainstorm.tilt;

import java.util.HashMap;

/**
 * Bit-packed 5x7 pixel font.
 *
 * <p>Core Java has no font API (and TiltSecret refuses {@code java.awt.Font}), so every
 * glyph lives in a {@code HashMap<Character, byte[]>}. Each entry is exactly 7 bytes tall;
 * the 5 low bits of every byte are the pixels of one row, left-to-right, most significant
 * bit first (bit 4 = leftmost column, bit 0 = rightmost column).</p>
 *
 * <p>Runtime cost of a lookup is O(1) average; the whole font is ~1 KB of class data.</p>
 */
public final class GlyphFont {

    /** Width of every glyph cell in virtual pixels (before scaling). */
    public static final int GLYPH_WIDTH = 5;
    /** Height of every glyph cell in virtual pixels (before scaling). */
    public static final int GLYPH_HEIGHT = 7;
    /** Blank columns inserted between two glyphs in virtual pixels. */
    public static final int GLYPH_GAP = 1;

    private static final HashMap<Character, byte[]> FONT = new HashMap<Character, byte[]>();

    static {
        put('A', 0b01110, 0b10001, 0b10001, 0b11111, 0b10001, 0b10001, 0b10001);
        put('B', 0b11110, 0b10001, 0b10001, 0b11110, 0b10001, 0b10001, 0b11110);
        put('C', 0b01110, 0b10001, 0b10000, 0b10000, 0b10000, 0b10001, 0b01110);
        put('D', 0b11110, 0b10001, 0b10001, 0b10001, 0b10001, 0b10001, 0b11110);
        put('E', 0b11111, 0b10000, 0b10000, 0b11110, 0b10000, 0b10000, 0b11111);
        put('F', 0b11111, 0b10000, 0b10000, 0b11110, 0b10000, 0b10000, 0b10000);
        put('G', 0b01110, 0b10001, 0b10000, 0b10111, 0b10001, 0b10001, 0b01111);
        put('H', 0b10001, 0b10001, 0b10001, 0b11111, 0b10001, 0b10001, 0b10001);
        put('I', 0b01110, 0b00100, 0b00100, 0b00100, 0b00100, 0b00100, 0b01110);
        put('J', 0b00111, 0b00010, 0b00010, 0b00010, 0b00010, 0b10010, 0b01100);
        put('K', 0b10001, 0b10010, 0b10100, 0b11000, 0b10100, 0b10010, 0b10001);
        put('L', 0b10000, 0b10000, 0b10000, 0b10000, 0b10000, 0b10000, 0b11111);
        put('M', 0b10001, 0b11011, 0b10101, 0b10101, 0b10001, 0b10001, 0b10001);
        put('N', 0b10001, 0b11001, 0b10101, 0b10011, 0b10001, 0b10001, 0b10001);
        put('O', 0b01110, 0b10001, 0b10001, 0b10001, 0b10001, 0b10001, 0b01110);
        put('P', 0b11110, 0b10001, 0b10001, 0b11110, 0b10000, 0b10000, 0b10000);
        put('Q', 0b01110, 0b10001, 0b10001, 0b10001, 0b10101, 0b10010, 0b01101);
        put('R', 0b11110, 0b10001, 0b10001, 0b11110, 0b10100, 0b10010, 0b10001);
        put('S', 0b01111, 0b10000, 0b10000, 0b01110, 0b00001, 0b00001, 0b11110);
        put('T', 0b11111, 0b00100, 0b00100, 0b00100, 0b00100, 0b00100, 0b00100);
        put('U', 0b10001, 0b10001, 0b10001, 0b10001, 0b10001, 0b10001, 0b01110);
        put('V', 0b10001, 0b10001, 0b10001, 0b10001, 0b10001, 0b01010, 0b00100);
        put('W', 0b10001, 0b10001, 0b10001, 0b10101, 0b10101, 0b11011, 0b10001);
        put('X', 0b10001, 0b10001, 0b01010, 0b00100, 0b01010, 0b10001, 0b10001);
        put('Y', 0b10001, 0b10001, 0b01010, 0b00100, 0b00100, 0b00100, 0b00100);
        put('Z', 0b11111, 0b00001, 0b00010, 0b00100, 0b01000, 0b10000, 0b11111);

        put('0', 0b01110, 0b10001, 0b10011, 0b10101, 0b11001, 0b10001, 0b01110);
        put('1', 0b00100, 0b01100, 0b00100, 0b00100, 0b00100, 0b00100, 0b01110);
        put('2', 0b01110, 0b10001, 0b00001, 0b00010, 0b00100, 0b01000, 0b11111);
        put('3', 0b11111, 0b00010, 0b00100, 0b00010, 0b00001, 0b10001, 0b01110);
        put('4', 0b00010, 0b00110, 0b01010, 0b10010, 0b11111, 0b00010, 0b00010);
        put('5', 0b11111, 0b10000, 0b11110, 0b00001, 0b00001, 0b10001, 0b01110);
        put('6', 0b00110, 0b01000, 0b10000, 0b11110, 0b10001, 0b10001, 0b01110);
        put('7', 0b11111, 0b00001, 0b00010, 0b00100, 0b01000, 0b01000, 0b01000);
        put('8', 0b01110, 0b10001, 0b10001, 0b01110, 0b10001, 0b10001, 0b01110);
        put('9', 0b01110, 0b10001, 0b10001, 0b01111, 0b00001, 0b00010, 0b01100);

        put(' ', 0b00000, 0b00000, 0b00000, 0b00000, 0b00000, 0b00000, 0b00000);
        put('.', 0b00000, 0b00000, 0b00000, 0b00000, 0b00000, 0b01100, 0b01100);
        put(',', 0b00000, 0b00000, 0b00000, 0b00000, 0b01100, 0b00100, 0b01000);
        put(':', 0b00000, 0b01100, 0b01100, 0b00000, 0b01100, 0b01100, 0b00000);
        put(';', 0b00000, 0b01100, 0b01100, 0b00000, 0b01100, 0b00100, 0b01000);
        put('!', 0b00100, 0b00100, 0b00100, 0b00100, 0b00100, 0b00000, 0b00100);
        put('?', 0b01110, 0b10001, 0b00001, 0b00010, 0b00100, 0b00000, 0b00100);
        put('-', 0b00000, 0b00000, 0b00000, 0b11111, 0b00000, 0b00000, 0b00000);
        put('_', 0b00000, 0b00000, 0b00000, 0b00000, 0b00000, 0b00000, 0b11111);
        put('\'', 0b00100, 0b00100, 0b00000, 0b00000, 0b00000, 0b00000, 0b00000);
        put('"', 0b01010, 0b01010, 0b00000, 0b00000, 0b00000, 0b00000, 0b00000);
        put('/', 0b00001, 0b00010, 0b00010, 0b00100, 0b01000, 0b01000, 0b10000);
        put('\\', 0b10000, 0b01000, 0b01000, 0b00100, 0b00010, 0b00010, 0b00001);
        put('+', 0b00000, 0b00100, 0b00100, 0b11111, 0b00100, 0b00100, 0b00000);
        put('=', 0b00000, 0b00000, 0b11111, 0b00000, 0b11111, 0b00000, 0b00000);
        put('(', 0b00010, 0b00100, 0b01000, 0b01000, 0b01000, 0b00100, 0b00010);
        put(')', 0b01000, 0b00100, 0b00010, 0b00010, 0b00010, 0b00100, 0b01000);
        put('[', 0b01110, 0b01000, 0b01000, 0b01000, 0b01000, 0b01000, 0b01110);
        put(']', 0b01110, 0b00010, 0b00010, 0b00010, 0b00010, 0b00010, 0b01110);
        put('#', 0b01010, 0b01010, 0b11111, 0b01010, 0b11111, 0b01010, 0b01010);
        put('*', 0b00000, 0b10101, 0b01110, 0b11111, 0b01110, 0b10101, 0b00000);
        put('@', 0b01110, 0b10001, 0b10111, 0b10101, 0b10111, 0b10000, 0b01110);
        put('&', 0b01100, 0b10010, 0b10100, 0b01000, 0b10101, 0b10010, 0b01101);
        put('<', 0b00010, 0b00100, 0b01000, 0b10000, 0b01000, 0b00100, 0b00010);
        put('>', 0b01000, 0b00100, 0b00010, 0b00001, 0b00010, 0b00100, 0b01000);
        put('%', 0b11001, 0b11010, 0b00010, 0b00100, 0b01000, 0b01011, 0b10011);
        put('|', 0b00100, 0b00100, 0b00100, 0b00100, 0b00100, 0b00100, 0b00100);
        put('~', 0b00000, 0b00000, 0b01000, 0b10101, 0b00010, 0b00000, 0b00000);
        put('^', 0b00100, 0b01010, 0b10001, 0b00000, 0b00000, 0b00000, 0b00000);
        put('$', 0b00100, 0b01111, 0b10100, 0b01110, 0b00101, 0b11110, 0b00100);
    }

    private GlyphFont() {
    }

    private static void put(char c, int r0, int r1, int r2, int r3, int r4, int r5, int r6) {
        FONT.put(Character.valueOf(c),
                new byte[]{(byte) r0, (byte) r1, (byte) r2, (byte) r3, (byte) r4, (byte) r5, (byte) r6});
    }

    /**
     * Returns the 7 row bitmasks of a glyph. Unknown characters fall back to '?' so a typo can
     * never crash a batch render of hundreds of wallpapers.
     */
    public static byte[] glyph(char c) {
        byte[] rows = FONT.get(Character.valueOf(Character.toUpperCase(c)));
        if (rows == null) {
            rows = FONT.get(Character.valueOf('?'));
        }
        return rows;
    }

    public static boolean has(char c) {
        return FONT.containsKey(Character.valueOf(Character.toUpperCase(c)));
    }

    /** Number of supported glyphs (handy for the CLI banner). */
    public static int size() {
        return FONT.size();
    }

    /**
     * Reads a single pixel out of a glyph row.
     *
     * @param rowByte one of the seven rows of {@link #glyph(char)}
     * @param col     column index, 0 (left) to 4 (right)
     * @return true when the pixel is ink
     */
    public static boolean pixel(byte rowByte, int col) {
        return ((rowByte >> (GLYPH_WIDTH - 1 - col)) & 1) == 1;
    }
}
