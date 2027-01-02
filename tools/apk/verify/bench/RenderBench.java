import brainstorm.prism.Renderer;
import brainstorm.prism.WidgetSpec;

/**
 * What a frame costs, and therefore what a tap used to cost.
 *
 * 1.1.0 answered the click by drawing two home-screen cards and three previews on the UI thread.
 * The numbers here are the reason 1.1.1 moved all of it to {@code Work}: no single frame is
 * outrageous, the sum inside a click handler was about a second.
 *
 * Timings are warm and desktop-JVM; a phone is slower, not faster, which makes the point stronger.
 */
public final class RenderBench {

    public static void main(String[] a) {
        int[][] sizes = {{320, 320}, {640, 640}, {640, 282}, {330, 330}};
        for (int page = 0; page < 2; page++) {
            Renderer renderer = new Renderer();
            for (int[] size : sizes) {
                WidgetSpec spec = WidgetSpec.byName("midnight", size[0], size[1]);
                renderer.render(spec, "09:41", "SAT 2 JAN", 75, page);   // warm
                int runs = 5;
                long start = System.nanoTime();
                for (int i = 0; i < runs; i++) {
                    renderer.render(spec, "09:41", "SAT 2 JAN", 75, page);
                }
                long ms = (System.nanoTime() - start) / 1_000_000L / runs;
                System.out.printf("page %d  %4d x %4d  %5d ms%n", page, size[0], size[1], ms);
            }
        }

        // the 1.1.0 click handler: two cards (as the launcher reports them) + three previews
        Renderer renderer = new Renderer();
        long start = System.nanoTime();
        renderer.render(WidgetSpec.byName("midnight", 330, 330), "09:41", "SAT 2 JAN", 75, 0);
        renderer.render(WidgetSpec.byName("midnight", 640, 282), "09:41", "SAT 2 JAN", 75, 0);
        renderer.render(WidgetSpec.byName("midnight", 640, 640), "09:41", "SAT 2 JAN", 75, 0);
        renderer.render(WidgetSpec.byName("midnight", 640, 282), "09:41", "SAT 2 JAN", 75, 0);
        renderer.render(WidgetSpec.byName("midnight", 640, 640), "WEEK 1", "2027", 0, 1);
        long tap = (System.nanoTime() - start) / 1_000_000L;
        System.out.printf("%n1.1.0 tap (2 cards + 3 previews, UI thread): %d ms%n", tap);
        System.out.println("1.1.1 tap: 0 draws on the UI thread; the cards go to Work 150 ms later");
    }
}
