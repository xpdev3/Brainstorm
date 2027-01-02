package brainstorm.prism.android;

import android.content.Context;
import android.graphics.Bitmap;
import android.text.format.DateFormat;

import java.util.Calendar;

import brainstorm.prism.Renderer;
import brainstorm.prism.WidgetSpec;

/**
 * Turns the clock into a card.
 *
 * <p>This is the whole Android port of the design: {@link Renderer} already returns an ARGB
 * {@code int[]} at the size it is asked for, and {@code Bitmap.createBitmap} is a four-argument
 * wrapper around exactly that. No canvas code, no drawables, no nine-patch — the same renderer that
 * writes the site's preview PNGs draws the home-screen widget, so the two cannot drift.</p>
 *
 * <p>What the frame is told, on every update:</p>
 * <ul>
 *   <li><b>time</b> — the system's 12/24-hour setting is honoured, because a clock that ignores it
 *       is the first thing a user notices;</li>
 *   <li><b>date</b> — "MON 29 DEC", the label under the digits;</li>
 *   <li><b>progress</b> — how much of the day has gone, so the ring and the bar mean something on
 *       a device that has no data source to fetch.</li>
 * </ul>
 *
 * <p>There are two cards, and they are two pages of the same renderer rather than two designs:</p>
 * <ul>
 *   <li>{@link #CLOCK} — the time, the date, the day's progress;</li>
 *   <li>{@link #YEAR} — the plan: the share of the year gone in the ring, the year and the week
 *       under it. The roadmap itself lives in {@link Roadmap} and the day's ticks in
 *       {@link Store}; this only picks the three strings the insight page needs.</li>
 * </ul>
 */
public final class PrismFrame {

    /** Longest side we rasterise for a widget: a BigBitmap in a RemoteViews parcel is a binder risk. */
    static final int WIDGET_MAX_PX = 360;

    /** Longest side we rasterise for the in-app preview. */
    static final int PREVIEW_MAX_PX = 640;

    /** The clock page of the renderer. */
    static final int CLOCK = 0;
    /** The insight page, used here as the year card. */
    static final int YEAR = 1;

    private static final String[] WEEKDAY =
            {"SUN", "MON", "TUE", "WED", "THU", "FRI", "SAT"};
    private static final String[] MONTH =
            {"JAN", "FEB", "MAR", "APR", "MAY", "JUN", "JUL", "AUG", "SEP", "OCT", "NOV", "DEC"};

    private static final Renderer RENDERER = new Renderer();

    private PrismFrame() {
    }

    /** The card for a widget box of {@code widthDp} x {@code heightDp}. */
    static Bitmap widget(Context context, int widthDp, int heightDp, int page) {
        return frame(context, Settings.preset(context), widthDp, heightDp, WIDGET_MAX_PX, page);
    }

    /** The card for the app's preview, at the same aspect ratio the widget will have. */
    static Bitmap preview(Context context, String preset, int widthDp, int heightDp, int page) {
        return frame(context, preset, widthDp, heightDp, PREVIEW_MAX_PX, page);
    }

    static Bitmap frame(Context context, String preset, int widthDp, int heightDp, int maxPx,
                        int page) {
        float density = context.getResources().getDisplayMetrics().density;
        int width = Math.max(1, Math.round(widthDp * density));
        int height = Math.max(1, Math.round(heightDp * density));

        // keep the longer side inside the budget without changing the aspect: the widget's image view
        // is fitXY, so a wrong ratio would stretch the card
        int longest = Math.max(width, height);
        if (longest > maxPx) {
            double scale = maxPx / (double) longest;
            width = Math.max(1, (int) Math.round(width * scale));
            height = Math.max(1, (int) Math.round(height * scale));
        }
        return draw(context, preset, width, height, page);
    }

    private static Bitmap draw(Context context, String preset, int width, int height, int page) {
        Calendar now = Calendar.getInstance();
        WidgetSpec spec = WidgetSpec.byName(preset, width, height);
        // on the insight page the renderer's two strings are the big one first: the year is the
        // headline, the week is the caption under it
        int[] pixels = page == YEAR
                ? RENDERER.render(spec, week(now), String.valueOf(Plan.year(now)),
                        Plan.yearPercent(now), YEAR)
                : RENDERER.render(spec, clock(context, now), label(now), dayProgress(now), CLOCK);
        return Bitmap.createBitmap(pixels, 0, width, width, height, Bitmap.Config.ARGB_8888);
    }

    /** "WEEK 1" — the plan's week, not the ISO one. */
    static String week(Calendar now) {
        return "WEEK " + Plan.weekOf(now);
    }

    /** "09:41" on a 24-hour phone, "9:41" on a 12-hour one. */
    static String clock(Context context, Calendar now) {
        boolean h24 = DateFormat.is24HourFormat(context);
        int hour = now.get(Calendar.HOUR_OF_DAY);
        String text;
        if (h24) {
            text = two(hour) + ":" + two(now.get(Calendar.MINUTE));
        } else {
            int twelve = hour % 12;
            if (twelve == 0) {
                twelve = 12;
            }
            text = twelve + ":" + two(now.get(Calendar.MINUTE));
        }
        return text;
    }

    /** "MON 29 DEC" — the same order the design was drawn with. */
    static String label(Calendar now) {
        return WEEKDAY[now.get(Calendar.DAY_OF_WEEK) - Calendar.SUNDAY]
                + " " + now.get(Calendar.DAY_OF_MONTH)
                + " " + MONTH[now.get(Calendar.MONTH)];
    }

    /** 0..100, the share of the day that has already gone. */
    static int dayProgress(Calendar now) {
        int minutes = now.get(Calendar.HOUR_OF_DAY) * 60 + now.get(Calendar.MINUTE);
        return Math.round(minutes * 100f / 1440f);
    }

    private static String two(int value) {
        return value < 10 ? "0" + value : String.valueOf(value);
    }
}
