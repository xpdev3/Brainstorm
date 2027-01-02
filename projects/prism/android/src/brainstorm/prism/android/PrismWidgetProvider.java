package brainstorm.prism.android;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.Bundle;
import android.view.View;
import android.widget.RemoteViews;

import java.util.Calendar;

import brainstorm.prism.Palette;
import brainstorm.prism.R;

/**
 * The widget: four cards, one provider, a tick every minute.
 *
 * <p>1.1.x had two providers — a clock and a year — and on a real launcher only the first was
 * pickable, which is how the year card ended up unplaceable. So the card is now a property of the
 * <em>widget</em>, not of the receiver: {@link PrismWidgetConfig} asks which of the four it should
 * be when the widget is dropped, and the answer is stored per widget id. One entry in the launcher's
 * picker, four cards, and any number of each on the home screen.</p>
 *
 * <p>Two of them are pictures ({@link PrismFrame} draws the clock and the year and the result becomes
 * a bitmap) and two are real widgets ({@link TextCard} fills a layout so each line can be tapped).
 * The split is deliberate: a picture is the only way to get the glass surface and the ring, and a
 * layout is the only way to get a checkbox that answers a touch.</p>
 *
 * <p>Why an alarm and not {@code updatePeriodMillis}: the system's widget period is in the order of
 * hours, which is fine for a weather card and useless for a clock. An inexact repeating alarm is the
 * cheapest thing that ticks the way a clock should — the platform batches it, it needs no permission
 * on any supported release, and it costs one update per minute while a widget exists.
 * {@code onDisabled} cancels it, so an app with no widgets on the screen schedules nothing.</p>
 */
public class PrismWidgetProvider extends AppWidgetProvider {

    /** Our own tick. The system only wakes widgets hourly, which is not a clock. */
    public static final String ACTION_TICK = "brainstorm.prism.action.TICK";
    /** A tick line was tapped, on the home screen. */
    public static final String ACTION_TOGGLE = "brainstorm.prism.action.TOGGLE";
    /** The launcher has finished pinning a card; the intent carries which card was asked for. */
    public static final String ACTION_PINNED = "brainstorm.prism.action.PINNED";

    /** Which card a pin request asked for. */
    public static final String EXTRA_KIND = "kind";

    private static final String EXTRA_ID = "widgetId";
    private static final String EXTRA_BIT = "bit";
    private static final String EXTRA_WEEK = "week";

    private static final long TICK_MS = 60L * 1000L;
    private static final int DEFAULT_DP = 110;

    static final int[] ROWS = {R.id.row1, R.id.row2, R.id.row3, R.id.row4};
    static final int[] TICKS = {R.id.row1_tick, R.id.row2_tick, R.id.row3_tick, R.id.row4_tick};
    static final int[] LABELS =
            {R.id.row1_label, R.id.row2_label, R.id.row3_label, R.id.row4_label};

    /** The card this provider defaults to when a widget was never configured. */
    int defaultKind() {
        return Settings.CLOCK;
    }

    @Override
    public void onUpdate(Context context, AppWidgetManager manager, int[] ids) {
        for (int id : ids) {
            refresh(context, manager, id, defaultKind());
        }
        schedule(context);
    }

    @Override
    public void onAppWidgetOptionsChanged(Context context, AppWidgetManager manager, int id,
                                          Bundle options) {
        refresh(context, manager, id, defaultKind());
    }

    @Override
    public void onEnabled(Context context) {
        schedule(context);
    }

    @Override
    public void onDisabled(Context context) {
        cancelIfIdle(context);
    }

    @Override
    public void onDeleted(Context context, int[] ids) {
        for (int id : ids) {
            Settings.forgetKind(context, id);
        }
    }

    @Override
    public void onReceive(Context context, Intent intent) {
        super.onReceive(context, intent);
        String action = intent.getAction();

        if (ACTION_TOGGLE.equals(action)) {
            toggle(context, intent);
            return;
        }
        if (ACTION_PINNED.equals(action)) {
            // the system hands us the new widget's id here, so the card the user tapped in the app
            // is the card that lands — no dependence on a launcher running the configure screen
            int id = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID,
                    AppWidgetManager.INVALID_APPWIDGET_ID);
            if (id != AppWidgetManager.INVALID_APPWIDGET_ID) {
                int kind = intent.getIntExtra(EXTRA_KIND, defaultKind());
                Settings.setKind(context, id, kind);
                refresh(context, AppWidgetManager.getInstance(context), id, kind);
                schedule(context);
            }
            return;
        }
        if (ACTION_TICK.equals(action)
                || Intent.ACTION_TIME_CHANGED.equals(action)
                || Intent.ACTION_TIMEZONE_CHANGED.equals(action)) {
            refreshAll(context);
        }
    }

    /** A tick line was tapped: write it, then repaint just that card. */
    private static void toggle(Context context, Intent intent) {
        int id = intent.getIntExtra(EXTRA_ID, AppWidgetManager.INVALID_APPWIDGET_ID);
        int bit = intent.getIntExtra(EXTRA_BIT, 0);
        if (id == AppWidgetManager.INVALID_APPWIDGET_ID || bit == 0) {
            return;
        }
        boolean week = intent.getBooleanExtra(EXTRA_WEEK, false);
        Calendar now = Calendar.getInstance();

        Store store = Store.load(context);
        if (week) {
            store.toggleWeek(Plan.weekOf(now), bit);
        } else {
            store.toggle(Plan.key(now), bit);
        }
        store.save(context);

        refresh(context, AppWidgetManager.getInstance(context), id,
                Settings.kind(context, id, Settings.TODAY));
    }

    /** Redraws every Prism card on the home screen — used by the app's tick marks and theme row. */
    static void refreshAll(Context context) {
        refreshAll(context, PrismWidgetProvider.class, Settings.CLOCK);
        refreshAll(context, YearWidgetProvider.class, Settings.YEAR);
    }

    private static void refreshAll(Context context, Class<?> provider, int fallback) {
        AppWidgetManager manager = AppWidgetManager.getInstance(context);
        int[] ids = manager.getAppWidgetIds(new ComponentName(context, provider));
        for (int id : ids) {
            refresh(context, manager, id, fallback);
        }
    }

    private static void refresh(Context context, AppWidgetManager manager, int id, int fallback) {
        int kind = Settings.kind(context, id, fallback);
        // remembering it once means a tap after a reboot still knows what this card is
        Settings.setKind(context, id, kind);

        Bundle options = manager.getAppWidgetOptions(id);
        int widthDp = dp(options, AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH);
        int heightDp = dp(options, AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT);

        if (kind == Settings.CLOCK || kind == Settings.YEAR) {
            Bitmap card = PrismFrame.widget(context, widthDp, heightDp,
                    kind == Settings.YEAR ? PrismFrame.YEAR : PrismFrame.CLOCK);
            RemoteViews views = new RemoteViews(context.getPackageName(), R.layout.prism_widget);
            views.setImageViewBitmap(R.id.prism_card, card);
            views.setOnClickPendingIntent(R.id.prism_card, open(context));
            manager.updateAppWidget(id, views);
            return;
        }
        manager.updateAppWidget(id, text(context, id, kind, heightDp));
    }

    /** The week card or the today card, as a layout the launcher can show. */
    static RemoteViews text(Context context, int id, int kind, int heightDp) {
        Store store = Store.load(context);
        Calendar now = Calendar.getInstance();
        Palette palette = Palette.byName(Settings.preset(context));
        TextCard card = kind == Settings.WEEK ? TextCard.week(store, now)
                : TextCard.today(store, now);

        RemoteViews views = new RemoteViews(context.getPackageName(), R.layout.prism_text);
        views.setInt(R.id.prism_text_root, "setBackgroundResource", TextSkin.background(palette.name));

        views.setTextViewText(R.id.text_header, card.header);
        views.setInt(R.id.text_header, "setTextColor", TextSkin.dim(palette));
        views.setTextViewText(R.id.text_title, card.title);
        views.setInt(R.id.text_title, "setTextColor", TextSkin.ink(palette));
        views.setTextViewText(R.id.text_footer, card.footer);
        views.setInt(R.id.text_footer, "setTextColor", TextSkin.dim(palette));

        // a short box loses the second title line and the footer before it loses a task
        if (heightDp < 140) {
            views.setInt(R.id.text_title, "setMaxLines", 1);
        }
        if (heightDp < 120) {
            views.setViewVisibility(R.id.text_footer, View.GONE);
        }

        int rows = card.rowsFor(heightDp);
        for (int i = 0; i < TextCard.ROWS; i++) {
            boolean shown = i < rows;
            views.setViewVisibility(ROWS[i], shown ? View.VISIBLE : View.GONE);
            if (!shown) {
                continue;
            }
            views.setTextViewText(TICKS[i], TextCard.glyph(card.done[i]));
            views.setInt(TICKS[i], "setTextColor", TextSkin.accent(palette));
            views.setTextViewText(LABELS[i], card.labels[i]);
            views.setInt(LABELS[i], "setTextColor",
                    card.done[i] ? TextSkin.dim(palette) : TextSkin.ink(palette));
            views.setOnClickPendingIntent(ROWS[i], toggleIntent(context, id, card, i));
        }
        return views;
    }

    /**
     * The intent behind one tick line.
     *
     * The data URI is what makes the four rows four different {@code PendingIntent}s: without it the
     * extras would be ignored and every line would toggle whichever was built last.
     */
    private static PendingIntent toggleIntent(Context context, int id, TextCard card, int row) {
        Intent intent = new Intent(context, PrismWidgetProvider.class);
        intent.setAction(ACTION_TOGGLE);
        intent.setData(Uri.parse("prism://toggle/" + id + "/" + row));
        intent.putExtra(EXTRA_ID, id);
        intent.putExtra(EXTRA_BIT, card.bits[row]);
        intent.putExtra(EXTRA_WEEK, card.week);
        return PendingIntent.getBroadcast(context, id * 8 + row, intent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    private static int dp(Bundle options, String key) {
        int value = options == null ? 0 : options.getInt(key, 0);
        return value <= 0 ? DEFAULT_DP : value;
    }

    static PendingIntent open(Context context) {
        Intent intent = new Intent(context, PrismActivity.class);
        intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        return PendingIntent.getActivity(context, 0, intent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    private static PendingIntent tick(Context context) {
        Intent intent = new Intent(context, PrismWidgetProvider.class);
        intent.setAction(ACTION_TICK);
        return PendingIntent.getBroadcast(context, 0, intent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    /** Cancels the shared minute tick, but only when no Prism card is left on any home screen. */
    static void cancelIfIdle(Context context) {
        if (count(context, PrismWidgetProvider.class) + count(context, YearWidgetProvider.class)
                == 0) {
            AlarmManager alarms = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
            if (alarms != null) {
                alarms.cancel(tick(context));
            }
        }
    }

    private static int count(Context context, Class<?> provider) {
        return AppWidgetManager.getInstance(context)
                .getAppWidgetIds(new ComponentName(context, provider)).length;
    }

    static void schedule(Context context) {
        AlarmManager alarms = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        if (alarms == null) {
            return;
        }
        // first fire on the next whole minute, then every minute
        long now = System.currentTimeMillis();
        long nextMinute = now + (TICK_MS - now % TICK_MS);
        alarms.setInexactRepeating(AlarmManager.RTC, nextMinute, TICK_MS, tick(context));
    }
}
