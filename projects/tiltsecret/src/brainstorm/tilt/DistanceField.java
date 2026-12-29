package brainstorm.tilt;

import java.util.ArrayDeque;

/**
 * Multi-source breadth-first distance field.
 *
 * <p>Every ink pixel of the virtual canvas is pushed into an {@link ArrayDeque} at distance 0 and
 * the BFS floods outwards over the 4-neighbourhood. The result is, for every background pixel, the
 * Manhattan distance in pixels to the nearest letter stroke.</p>
 *
 * <p>Complexity: O(W * H) time and memory, with each pixel enqueued at most once. The queue is a
 * ring buffer internally, so there is no node allocation per pixel beyond the small coordinate
 * arrays that <em>are</em> allocated (one {@code int[2]} per pixel, which keeps the demo readable
 * and is still trivial for a 900x580 canvas).</p>
 *
 * <p>Why it matters: the distance field turns hard black text into soft concentric contour bands, so
 * a straight-on glance at the lockscreen reads as abstract interference art instead of "someone
 * stretched letters".</p>
 */
public final class DistanceField {

    private static final int UNREACHED = -1;
    private static final int[][] NEIGHBOURS = {{-1, 0}, {1, 0}, {0, -1}, {0, 1}};

    private DistanceField() {
    }

    public static int[][] compute(boolean[][] ink) {
        int height = ink.length;
        int width = ink[0].length;
        int[][] dist = new int[height][width];

        ArrayDeque<int[]> queue = new ArrayDeque<int[]>();
        boolean hadSources = false;
        for (int r = 0; r < height; r++) {
            for (int c = 0; c < width; c++) {
                if (ink[r][c]) {
                    dist[r][c] = 0;
                    queue.addLast(new int[]{r, c});
                    hadSources = true;
                } else {
                    dist[r][c] = UNREACHED;
                }
            }
        }

        while (!queue.isEmpty()) {
            int[] cell = queue.removeFirst();
            int r = cell[0];
            int c = cell[1];
            int next = dist[r][c] + 1;
            for (int k = 0; k < NEIGHBOURS.length; k++) {
                int nr = r + NEIGHBOURS[k][0];
                int nc = c + NEIGHBOURS[k][1];
                if (nr < 0 || nr >= height || nc < 0 || nc >= width) {
                    continue;
                }
                if (dist[nr][nc] == UNREACHED) {
                    dist[nr][nc] = next;
                    queue.addLast(new int[]{nr, nc});
                }
            }
        }

        // An empty canvas has no sources: fall back to a border distance so the theme still renders.
        if (!hadSources) {
            for (int r = 0; r < height; r++) {
                for (int c = 0; c < width; c++) {
                    dist[r][c] = Math.min(Math.min(r, height - 1 - r), Math.min(c, width - 1 - c));
                }
            }
        }
        return dist;
    }

    /** Largest stored distance; useful for progress output and tests. */
    public static int max(int[][] dist) {
        int m = 0;
        for (int r = 0; r < dist.length; r++) {
            for (int c = 0; c < dist[r].length; c++) {
                if (dist[r][c] > m) {
                    m = dist[r][c];
                }
            }
        }
        return m;
    }
}
