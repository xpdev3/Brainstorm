package brainstorm.prism.android;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadFactory;

/**
 * The one thread the app renders on.
 *
 * <p>A frame is not cheap: the renderer supersamples 3× and averages down, so a 640 px card is
 * nine times the pixels it shows — around 400 ms on a desktop JVM and more on a phone. 1.1.0 drew
 * the home-screen cards *and* three previews inside the click handler, which is why a tap took
 * about a second before anything moved. Nothing about drawing needs the UI thread: the frame is an
 * {@code int[]}, the widget update is a binder call and the preview is a bitmap handed to an
 * {@code ImageView}.</p>
 *
 * <p>One thread, not a pool: the jobs are a minute tick and the occasional tap, and serialising
 * them means a flurry of taps cannot have four renders racing over the same pixels.</p>
 */
final class Work {

    private static final ExecutorService POOL =
            Executors.newSingleThreadExecutor(new ThreadFactory() {
                @Override
                public Thread newThread(Runnable runnable) {
                    Thread thread = new Thread(runnable, "prism-render");
                    // the system can kill the process whenever it likes; never hold it open for us
                    thread.setDaemon(true);
                    thread.setPriority(Thread.NORM_PRIORITY - 1);
                    return thread;
                }
            });

    private Work() {
    }

    static void run(Runnable task) {
        POOL.execute(task);
    }
}
