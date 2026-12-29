package brainstorm.tilt;

import java.io.BufferedOutputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;

/**
 * Minimal, streaming 24-bit Windows BMP writer.
 *
 * <p>No {@code java.awt.image.BufferedImage}, no ImageIO, no JARs: a BMP is
 * <pre>
 *   BITMAPFILEHEADER (14 bytes)  "BM", file size, reserved, offset to pixels (54)
 *   BITMAPINFOHEADER (40 bytes)  size, width, height, planes, bpp, compression, ...
 *   pixel array                  rows bottom-to-top, BGR, each row padded to 4 bytes
 * </pre>
 * A positive height means "bottom-up", which is a gift for us: row 0 of the file is the bottom of
 * the phone, exactly the y = 0 edge where the charging port is.</p>
 */
public final class BmpWriter implements java.io.Closeable {

    private final int width;
    private final int height;
    private final OutputStream out;
    private final byte[] rowBuffer;
    private final int stride;
    private int rowsWritten;

    /**
     * @param path   destination file
     * @param width  pixels
     * @param height pixels
     */
    public BmpWriter(String path, int width, int height) throws IOException {
        this(new FileOutputStream(path), width, height);
    }

    /**
     * Writes into any stream, e.g. the {@code OutputStream} behind a MediaStore entry, so the
     * export does not have to go through app-private storage (unreadable by file managers from
     * Android 11 on). The stream is closed by {@link #close()}.
     *
     * @param sink   destination stream, closed by {@link #close()}
     * @param width  pixels
     * @param height pixels
     */
    public BmpWriter(OutputStream sink, int width, int height) throws IOException {
        this.width = width;
        this.height = height;
        int rowBytes = width * 3;
        this.stride = rowBytes + ((4 - (rowBytes % 4)) % 4);
        this.rowBuffer = new byte[stride];
        this.out = new BufferedOutputStream(sink, 1 << 16);

        int pixelDataSize = stride * height;
        int fileSize = 54 + pixelDataSize;

        // BITMAPFILEHEADER
        out.write('B');
        out.write('M');
        writeIntLE(fileSize);
        writeIntLE(0);
        writeIntLE(54);

        // BITMAPINFOHEADER, positive height = bottom-up rows
        writeIntLE(40);
        writeIntLE(width);
        writeIntLE(height);
        writeShortLE(1);      // planes
        writeShortLE(24);     // bits per pixel
        writeIntLE(0);        // BI_RGB, no compression
        writeIntLE(pixelDataSize);
        writeIntLE(2835);     // 72 DPI
        writeIntLE(2835);
        writeIntLE(0);        // colours in palette
        writeIntLE(0);        // important colours
    }

    /**
     * Writes one row of 0xRRGGBB colours. Call order must be file order, i.e. bottom row of the
     * phone first (py = 0 .. height - 1).
     */
    public void writeRow(int[] rgb) throws IOException {
        if (rgb.length != width) {
            throw new IllegalArgumentException("Row width mismatch: " + rgb.length + " vs " + width);
        }
        for (int i = 0; i < width; i++) {
            int px = rgb[i];
            int idx = i * 3;
            rowBuffer[idx] = (byte) (px & 0xFF);          // blue
            rowBuffer[idx + 1] = (byte) ((px >> 8) & 0xFF);  // green
            rowBuffer[idx + 2] = (byte) ((px >> 16) & 0xFF); // red
        }
        for (int p = width * 3; p < stride; p++) {
            rowBuffer[p] = 0;
        }
        out.write(rowBuffer);
        rowsWritten++;
    }

    public void close() throws IOException {
        if (rowsWritten != height) {
            out.close();
            throw new IOException("Incomplete BMP: wrote " + rowsWritten + " of " + height + " rows");
        }
        out.flush();
        out.close();
    }

    public int stride() {
        return stride;
    }

    public int fileSize() {
        return 54 + stride * height;
    }

    private void writeShortLE(int v) throws IOException {
        out.write(v & 0xFF);
        out.write((v >> 8) & 0xFF);
    }

    private void writeIntLE(int v) throws IOException {
        out.write(v & 0xFF);
        out.write((v >> 8) & 0xFF);
        out.write((v >> 16) & 0xFF);
        out.write((v >> 24) & 0xFF);
    }
}
