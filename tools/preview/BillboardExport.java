import brainstorm.tilt.Canvas;
import brainstorm.tilt.DistanceField;
import brainstorm.tilt.Renderer;

import java.io.BufferedOutputStream;
import java.io.FileOutputStream;
import java.io.OutputStream;

/**
 * Exports the <em>hidden</em> side of the illusion for the browser demo.
 *
 * <p>The web page cannot run the Java renderer, so the engine writes the two arrays the projection
 * needs — the ink mask and the BFS distance field — as one PPM. Every pixel is
 * {@code R = ink ? 255 : 0, G = min(distance, 255), B = 0}. {@code tools/preview/make_illusion_assets.py}
 * turns that into a PNG and the demo's {@code illusion.js} samples it with the same inverse
 * projection {@code Projector} uses, so the page shows the real thing rather than a mock-up.</p>
 *
 * <p>Usage: {@code java BillboardExport <text> <wMm> <hMm> <eyeDistMm> <eyeHeightMm> <canvasWidth> <out.ppm>}</p>
 */
public final class BillboardExport {

    private BillboardExport() {
    }

    public static void main(String[] args) throws Exception {
        if (args.length < 7) {
            System.err.println("usage: BillboardExport <text> <wMm> <hMm> <eyeDist> <eyeHeight>"
                    + " <canvasWidth> <out.ppm>");
            System.exit(2);
        }
        String text = args[0];
        double wMm = Double.parseDouble(args[1]);
        double hMm = Double.parseDouble(args[2]);
        double eyeDist = Double.parseDouble(args[3]);
        double eyeHeight = Double.parseDouble(args[4]);
        int canvasWidth = Integer.parseInt(args[5]);
        String out = args[6];

        // Same construction path as the CLI and the phone, so the exported mask is the real one.
        Renderer renderer = Renderer.create(text, false, 1080, 2400, wMm, hMm, eyeDist, eyeHeight,
                "slate", canvasWidth, 0, 0, 0, Renderer.DEFAULT_FILL, 2);
        Canvas canvas = renderer.canvas();
        int[][] dist = DistanceField.compute(canvas.ink);

        OutputStream output = new BufferedOutputStream(new FileOutputStream(out));
        try {
            output.write(("P6\n" + canvas.width + " " + canvas.height + "\n255\n").getBytes("US-ASCII"));
            byte[] row = new byte[canvas.width * 3];
            for (int r = 0; r < canvas.height; r++) {
                for (int c = 0; c < canvas.width; c++) {
                    row[c * 3] = (byte) (canvas.ink[r][c] ? 255 : 0);
                    row[c * 3 + 1] = (byte) Math.min(255, dist[r][c]);
                    row[c * 3 + 2] = 0;
                }
                output.write(row);
            }
        } finally {
            output.close();
        }

        System.out.println("billboard   : " + canvas.width + " x " + canvas.height
                + " px, glyph scale " + renderer.glyphScale() + ", ink " + renderer.inkCount()
                + " px, max distance " + renderer.maxDistance());
        System.out.println("written     : " + out);
    }
}
