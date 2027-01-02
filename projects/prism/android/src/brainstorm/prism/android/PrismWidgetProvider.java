package brainstorm.prism.android;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.os.Bundle;
import android.widget.RemoteViews;

import brainstorm.prism.R;

/**
 * The widget: one bitmap per card, refreshed on a one-minute cadence.
 *
 * <p>Why an alarm and not {@code updatePeriodMillis}: the system's widget period is in the order of
 * hours, which is fine for a weather card and useless for a clock. An inexact repeating alarm is
 * the cheapest thing that ticks the way a clock should — the platform batches it, it needs no
 * permission on any supported release, and it costs one render per minute while a widget exists.
 * {@code onDisabled} cancels it, so an app with no widgets on the screen schedules nothing.</p>
 *
 * <p>The render itself is the same {@link PrismFrame} the app's preview uses, at the box the
 * launcher reports — so resizing a Prism widget is not a zoom, it is a re-layout: the square card
 * grows its digits, the wide one moves the ring to the right column.</p>
 */
public class PrismWidgetProvider extends AppWidgetProvider {

    /** Our own tick. The system only wakes widgets hourly, which is not a clock. */
    public static final String ACTION_TICK = "brainstorm.prism.action.TICK";

    private static final long TICK_MS = 60L * 1000L;
    private static final int DEFAULT_DP = 110;

    @Override
    public void onUpdate(Context context, AppWidgetManager manager, int[] ids) {
        for (int id : ids) {
            refresh(context, manager, id);
        }
        schedule(context);
    }

    @Override
    public void onAppWidgetOptionsChanged(Context context, AppWidgetManager manager, int id,
                                          Bundle options) {
        refresh(context, manager, id);
    }

    @Override
    public void onEnabled(Context context) {
        schedule(context);
    }

    @Override
    public void onDisabled(Context context) {
        cancel(context);
    }

    @Override
    public void onReceive(Context context, Intent intent) {
        super.onReceive(context, intent);
        String action = intent.getAction();
        if (ACTION_TICK.equals(action)
                || Intent.ACTION_TIME_CHANGED.equals(action)
                || Intent.ACTION_TIMEZONE_CHANGED.equals(action)) {
            refreshAll(context);
        }
    }

    /** Redraws every Prism card on the home screen — used by the theme picker too. */
    static void refreshAll(Context context) {
        AppWidgetManager manager = AppWidgetManager.getInstance(context);
        int[] ids = manager.getAppWidgetIds(new ComponentName(context, PrismWidgetProvider.class));
        for (int id : ids) {
            refresh(context, manager, id);
        }
    }

    private static void refresh(Context context, AppWidgetManager manager, int id) {
        Bundle options = manager.getAppWidgetOptions(id);
        int widthDp = dp(options, AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH);
        int heightDp = dp(options, AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT);

        Bitmap card = PrismFrame.widget(context, widthDp, heightDp);
        RemoteViews views = new RemoteViews(context.getPackageName(), R.layout.prism_widget);
        views.setImageViewBitmap(R.id.prism_card, card);
        views.setOnClickPendingIntent(R.id.prism_card, open(context));
        manager.updateAppWidget(id, views);
    }

    private static int dp(Bundle options, String key) {
        int value = options == null ? 0 : options.getInt(key, 0);
        return value <= 0 ? DEFAULT_DP : value;
    }

    private static PendingIntent open(Context context) {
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

    private static void schedule(Context context) {
        AlarmManager alarms = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        if (alarms == null) {
            return;
        }
        // first fire on the next whole minute, then every minute
        long now = System.currentTimeMillis();
        long nextMinute = now + (TICK_MS - now % TICK_MS);
        alarms.setInexactRepeating(AlarmManager.RTC, nextMinute, TICK_MS, tick(context));
    }

    private static void cancel(Context context) {
        AlarmManager alarms = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        if (alarms != null) {
            alarms.cancel(tick(context));
        }
    }
}
