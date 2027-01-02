package brainstorm.prism.android;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Checks the one promise {@link Work} makes: a tap never waits for a render.
 *
 * The 1.1.0 bug was not that a frame is slow — it is — but that five of them ran inside the click
 * handler. So the test asserts the properties that made the difference, on the same class the APK
 * ships:
 *
 * <ul>
 *   <li>a task runs on a thread that is not the caller's, and it is a daemon;</li>
 *   <li>submitting returns immediately even when the queue already holds a long job;</li>
 *   <li>tasks run one at a time, in the order they were submitted.</li>
 * </ul>
 */
public final class WorkCheck {

    private static int fails = 0;

    private static void check(String what, boolean ok, String detail) {
        if (!ok) {
            fails++;
        }
        System.out.println((ok ? "  ok   " : "  FAIL ") + what + (detail.isEmpty() ? "" : " -> " + detail));
    }

    public static void main(String[] a) throws Exception {
        // -- where does it run -------------------------------------------------
        final CountDownLatch started = new CountDownLatch(1);
        final AtomicReference<Thread> ran = new AtomicReference<Thread>();
        Work.run(new Runnable() {
            @Override
            public void run() {
                ran.set(Thread.currentThread());
                started.countDown();
            }
        });
        check("the task runs", started.await(5, TimeUnit.SECONDS), "");
        Thread worker = ran.get();
        check("on a different thread", worker != Thread.currentThread(), worker.getName());
        check("named prism-render", "prism-render".equals(worker.getName()), worker.getName());
        check("as a daemon", worker.isDaemon(), "");
        check("below normal priority", worker.getPriority() < Thread.NORM_PRIORITY,
                String.valueOf(worker.getPriority()));

        // -- submitting does not block -----------------------------------------
        final CountDownLatch slowDone = new CountDownLatch(1);
        Work.run(new Runnable() {
            @Override
            public void run() {
                sleep(300);
                slowDone.countDown();
            }
        });
        sleep(30);   // let it start, so the next submit lands behind a running job
        long before = System.nanoTime();
        final CountDownLatch queued = new CountDownLatch(1);
        Work.run(new Runnable() {
            @Override
            public void run() {
                queued.countDown();
            }
        });
        long took = (System.nanoTime() - before) / 1_000_000;
        check("submit behind a 300 ms job returns at once", took < 20, took + " ms");
        check("and the queued job still runs", queued.await(5, TimeUnit.SECONDS), "");
        check("after the slow one", slowDone.getCount() == 0, "");

        // -- one at a time, in order -------------------------------------------
        final int count = 200;
        final AtomicInteger inside = new AtomicInteger();
        final AtomicInteger overlaps = new AtomicInteger();
        final List<Integer> order = Collections.synchronizedList(new ArrayList<Integer>());
        final CountDownLatch allDone = new CountDownLatch(count);
        for (int i = 0; i < count; i++) {
            final int index = i;
            Work.run(new Runnable() {
                @Override
                public void run() {
                    if (inside.incrementAndGet() != 1) {
                        overlaps.incrementAndGet();
                    }
                    order.add(index);
                    inside.decrementAndGet();
                    allDone.countDown();
                }
            });
        }
        check("200 jobs all run", allDone.await(10, TimeUnit.SECONDS), "");
        check("never two at once", overlaps.get() == 0, overlaps.get() + " overlaps");
        boolean ordered = true;
        for (int i = 0; i < order.size(); i++) {
            if (order.get(i) != i) {
                ordered = false;
                break;
            }
        }
        check("in submission order", ordered, order.isEmpty() ? "empty" : order.get(0) + "…");

        System.out.println(fails == 0 ? "ALL PASS" : fails + " FAILURES");
        System.exit(fails == 0 ? 0 : 1);
    }

    private static void sleep(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        }
    }
}
