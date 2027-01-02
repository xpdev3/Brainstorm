package brainstorm.prism;

import java.util.HashMap;

/**
 * A stroke font: every glyph is a set of polylines in a 4 x 6 box, drawn with round caps.
 *
 * <p>{@link Glyphs} is a 5x7 bitmap — honest, tiny, and visibly retro once it is scaled up. Premium
 * widget type is the opposite: a grotesk skeleton with even strokes and wide tracking. There is no
 * font engine in core Java, so the letters live here as geometry instead of bytes, and the renderer
 * draws each segment as a capsule. That means the type is crisp at any size and the weight is a
 * parameter rather than a second font.</p>
 *
 * <p>Coordinates: x 0..4 left to right, y 0..6 top to bottom. {@code ;} separates polylines and a
 * space separates points. Adding a glyph is adding one string.</p>
 */
public final class Strokes {

    /** Glyph cell, in font units. A cap is 6 units tall, so cap height = 6 units. */
    public static final double CELL_W = 4.0;
    public static final double CELL_H = 6.0;

    private static final double[][] NONE = new double[0][];
    private static final HashMap<Character, double[][]> FONT = new HashMap<Character, double[][]>();
    private static final HashMap<Character, Double> ADVANCE = new HashMap<Character, Double>();

    static {
        put('A', 4.0, "0,6 0,1.8 2,0 4,1.8 4,6;0.6,3.9 3.4,3.9");
        put('B', 4.0, "0,6 0,0;0,0 2.7,0 3.7,0.9 3.7,2.1 2.7,2.9 0,2.9;2.7,2.9 3.9,3.8 3.9,5.1 2.8,6 0,6");
        put('C', 4.0, "4,1 3,0 1.4,0 0.4,1 0.4,5 1.4,6 3,6 4,5");
        put('D', 4.0, "0,0 0,6;0,0 2.3,0 3.8,1.2 3.8,4.8 2.3,6 0,6");
        put('E', 4.0, "4,0 0,0 0,6 4,6;0,3 3.2,3");
        put('F', 4.0, "4,0 0,0 0,6;0,3 3.2,3");
        put('G', 4.0, "4,1 3,0 1.4,0 0.4,1 0.4,5 1.4,6 2.8,6 4,5.1 4,3.6 2.5,3.6");
        put('H', 4.0, "0,0 0,6;4,0 4,6;0,3 4,3");
        put('I', 3.2, "1.6,0 1.6,6;0.9,0 2.3,0;0.9,6 2.3,6");
        put('J', 4.0, "4,0 4,4.7 3.1,6 1.3,6 0.4,5.2");
        put('K', 4.0, "0,0 0,6;4,0 0.5,3.3;1.6,2.4 4,6");
        put('L', 4.0, "0,0 0,6 4,6");
        put('M', 4.2, "0,6 0,0 2.1,2.7 4.2,0 4.2,6");
        put('N', 4.0, "0,6 0,0 4,6 4,0");
        put('O', 4.0, "2,0 3.3,0.9 4,3 3.3,5.1 2,6 0.7,5.1 0,3 0.7,0.9 2,0");
        put('P', 4.0, "0,6 0,0;0,0 2.8,0 3.8,0.9 3.8,2.4 2.8,3.3 0,3.3");
        put('Q', 4.0, "2,0 3.3,0.9 4,3 3.3,5.1 2,6 0.7,5.1 0,3 0.7,0.9 2,0;2.7,4.4 4.2,6");
        put('R', 4.0, "0,6 0,0;0,0 2.8,0 3.8,0.9 3.8,2.4 2.8,3.3 0,3.3;2.4,3.3 4,6");
        put('S', 4.0, "4,0.9 2.9,0 1.3,0 0.4,0.8 0.4,2.2 1.3,2.9 3.1,3.2 4,4 4,5.2 3,6 1.3,6 0.4,5.1");
        put('T', 4.0, "0,0 4,0;2,0 2,6");
        put('U', 4.0, "0,0 0,4.8 0.9,6 3.1,6 4,4.8 4,0");
        put('V', 4.0, "0,0 2,6 4,0");
        put('W', 4.4, "0,0 1,6 2.2,1.9 3.4,6 4.4,0");
        put('X', 4.0, "0,0 4,6;4,0 0,6");
        put('Y', 4.0, "0,0 2,3.1 4,0;2,3.1 2,6");
        put('Z', 4.0, "0,0 4,0 0,6 4,6");

        put('0', 4.0, "2,0 3.3,0.9 4,3 3.3,5.1 2,6 0.7,5.1 0,3 0.7,0.9 2,0");
        put('1', 3.2, "1,1.1 2.2,0 2.2,6;0.9,6 3.3,6");
        put('2', 4.0, "0.5,1.1 1.5,0.1 2.9,0.1 3.9,1.1 3.9,2.2 0.5,6 4,6");
        put('3', 4.0, "0.5,0.8 1.5,0 2.8,0 3.8,0.8 3.8,1.9 2.9,2.7 1.7,2.7;2.9,2.7 3.9,3.5 3.9,5.2 2.9,6 1.4,6 0.4,5.2");
        put('4', 4.0, "3,6 3,0 0.4,4.2 4,4.2");
        put('5', 4.0, "3.9,0 0.8,0 0.6,2.7 2.6,2.4 3.8,3.3 3.8,5.2 2.8,6 1.3,6 0.4,5.2");
        put('6', 4.0, "3.6,0.8 2.7,0 1.5,0 0.5,1.1 0.4,4.6 1.3,6 2.9,6 3.9,5 3.9,3.7 2.9,2.7 1.2,2.7 0.4,3.6");
        put('7', 4.0, "0.4,0 4,0 1.6,6");
        put('8', 4.0, "2,0 1,0.8 1,2 2,2.7 3,2 3,0.8 2,0;2,2.7 0.6,3.6 0.5,5.2 1.5,6 2.9,6 3.9,5.2 3.8,3.6 2,2.7");
        put('9', 4.0, "0.4,5.2 1.3,6 2.5,6 3.5,4.9 3.6,1.4 2.7,0 1.1,0 0.1,1 0.1,2.3 1.1,3.3 2.8,3.3 3.6,2.4");

        put('%', 4.6, "0.4,6 3.8,0;1.3,0.2 1.9,0.7 1.9,1.5 1.3,2 0.7,1.5 0.7,0.7 1.3,0.2;2.9,4 3.5,4.5 3.5,5.3 2.9,5.8 2.3,5.3 2.3,4.5 2.9,4");
        put('.', 1.8, "0.9,5.7 1.0,5.7");
        put(',', 1.8, "1.0,5.6 0.7,6.4");
        put(':', 1.8, "0.9,1.5 0.95,1.5;0.9,4.5 0.95,4.5");
        put('-', 3.0, "0.3,3 2.7,3");
        put('+', 3.4, "0.4,3 3,3;1.7,1.7 1.7,4.3");
        put('/', 3.4, "0.3,6 3.1,0");
        put('\u00B7', 1.8, "0.9,3 0.95,3");
        put('\u2014', 4.2, "0.2,3 4,3");
        put('\u00B0', 2.2, "1.1,0.1 1.7,0.6 1.1,1.1 0.5,0.6 1.1,0.1");
        put(' ', 2.2, "");
    }

    private Strokes() {
    }

    /** Adds one glyph. {@code paths} is {@code "x,y x,y;x,y x,y"} in the 4 x 6 cell. */
    private static void put(char glyph, double advance, String paths) {
        ADVANCE.put(glyph, advance);
        if (paths.isEmpty()) {
            FONT.put(glyph, NONE);
            return;
        }
        String[] polylines = paths.split(";");
        double[][] out = new double[polylines.length][];
        for (int i = 0; i < polylines.length; i++) {
            String[] points = polylines[i].trim().split(" ");
            double[] coords = new double[points.length * 2];
            for (int p = 0; p < points.length; p++) {
                String[] pair = points[p].split(",");
                coords[p * 2] = Double.parseDouble(pair[0]);
                coords[p * 2 + 1] = Double.parseDouble(pair[1]);
            }
            out[i] = coords;
        }
        FONT.put(glyph, out);
    }

    /** The polylines of one glyph, in the 4 x 6 cell; empty when the character has no shape. */
    public static double[][] paths(char glyph) {
        double[][] found = FONT.get(Character.toUpperCase(glyph));
        return found == null ? NONE : found;
    }

    /** Cell width of one glyph in font units, tracking excluded. */
    public static double advance(char glyph) {
        Double found = ADVANCE.get(Character.toUpperCase(glyph));
        return found == null ? CELL_W : found;
    }

    /**
     * Width of a whole string in px.
     *
     * @param capHeight height of a capital letter in px
     * @param tracking  extra space between letters, in font units (1.6 is the widget's wide setting)
     */
    public static double width(String text, double capHeight, double tracking) {
        if (text == null || text.isEmpty()) {
            return 0;
        }
        double units = 0;
        for (int i = 0; i < text.length(); i++) {
            units += advance(text.charAt(i));
            if (i < text.length() - 1) {
                units += tracking;
            }
        }
        return units * (capHeight / CELL_H);
    }
}
