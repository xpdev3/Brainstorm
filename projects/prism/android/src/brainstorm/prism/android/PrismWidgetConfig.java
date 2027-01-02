package brainstorm.prism.android;

import android.app.Activity;
import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.content.Intent;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/**
 * What should this card be?
 *
 * <p>Shown by the system when a Prism widget is dropped on the home screen, and by the launcher's own
 * pin flow. It exists because of a real failure: with one receiver per card, a launcher that listed
 * only the first one made the year card impossible to place. One entry, four choices, and the answer
 * is stored against the widget id so the card survives a reboot.</p>
 *
 * <p>Cancel out (back, or the system's own "add" being undone) and the widget is not added.</p>
 */
public class PrismWidgetConfig extends Activity {

    private static final int BG = 0xFF07080B;
    private static final int CARD = 0xFF11141C;
    private static final int INK = 0xFFEEF3FF;
    private static final int DIM = 0xFF94A3C8;
    private static final int ACCENT = 0xFF6C8CFF;

    private int widgetId = AppWidgetManager.INVALID_APPWIDGET_ID;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);

        // the platform's contract: unless we say otherwise, the widget is not added
        setResult(RESULT_CANCELED, null);

        widgetId = getIntent().getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID,
                AppWidgetManager.INVALID_APPWIDGET_ID);

        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(BG);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(22), dp(34), dp(22), dp(28));
        scroll.addView(root, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        TextView title = text("What should this card be?", 26, INK, Typeface.SANS_SERIF, true);
        root.addView(title);

        TextView sub = text("You can add as many as you like — each one keeps its own answer.",
                13, DIM, Typeface.SANS_SERIF, false);
        sub.setPadding(0, dp(8), 0, dp(20));
        sub.setLineSpacing(dp(3), 1f);
        root.addView(sub);

        root.addView(option("Clock", "The time, the date, and how much of the day has gone.",
                Settings.CLOCK));
        root.addView(option("Year", "How much of 2027 has gone, and which week the plan is on.",
                Settings.YEAR));
        root.addView(option("This week", "The week's title and its three deliverables, tickable.",
                Settings.WEEK));
        root.addView(option("Today's tasks", "Four tasks with checkmarks. Tick them from the home "
                + "screen.", Settings.TODAY));

        TextView note = text("Long-press a card afterwards to resize it. The task cards read best "
                + "at 4 × 2.", 11, DIM, Typeface.SANS_SERIF, false);
        note.setLineSpacing(dp(3), 1f);
        note.setPadding(0, dp(22), 0, 0);
        root.addView(note);

        setContentView(scroll);
    }

    private View option(String name, String detail, final int kind) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable shape = new GradientDrawable();
        shape.setCornerRadius(dp(18));
        shape.setColor(CARD);
        shape.setStroke(dp(1), 0x22FFFFFF);
        card.setBackground(shape);
        card.setPadding(dp(18), dp(16), dp(18), dp(16));

        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        params.bottomMargin = dp(12);
        card.setLayoutParams(params);
        card.setClickable(true);
        card.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                choose(kind);
            }
        });

        TextView heading = text(name, 17, INK, Typeface.SANS_SERIF, true);
        card.addView(heading);

        TextView line = text(detail, 12, DIM, Typeface.SANS_SERIF, false);
        line.setLineSpacing(dp(3), 1f);
        line.setPadding(0, dp(6), 0, 0);
        card.addView(line);

        return card;
    }

    private void choose(int kind) {
        if (widgetId != AppWidgetManager.INVALID_APPWIDGET_ID) {
            Settings.setKind(this, widgetId, kind);

            AppWidgetManager manager = AppWidgetManager.getInstance(this);
            manager.updateAppWidget(widgetId,
                    kind == Settings.WEEK || kind == Settings.TODAY
                            ? PrismWidgetProvider.text(this, widgetId, kind, dp(170))
                            : clockOrYear(kind));

            // and make sure the minute alarm is alive even if this is the first card
            PrismWidgetProvider.schedule(this);

            Intent result = new Intent();
            result.putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId);
            setResult(RESULT_OK, result);
        }
        finish();
    }

    /** A one-off render for a bitmap card, at a sensible first size. */
    private android.widget.RemoteViews clockOrYear(int kind) {
        android.widget.RemoteViews views =
                new android.widget.RemoteViews(getPackageName(), brainstorm.prism.R.layout.prism_widget);
        android.graphics.Bitmap card = PrismFrame.widget(this, 160, 160,
                kind == Settings.YEAR ? PrismFrame.YEAR : PrismFrame.CLOCK);
        views.setImageViewBitmap(brainstorm.prism.R.id.prism_card, card);
        views.setOnClickPendingIntent(brainstorm.prism.R.id.prism_card,
                PrismWidgetProvider.open(this));
        return views;
    }

    private TextView text(String value, float sizeSp, int colour, Typeface base, boolean bold) {
        TextView view = new TextView(this);
        view.setText(value);
        view.setTextSize(TypedValue.COMPLEX_UNIT_SP, sizeSp);
        view.setTextColor(colour);
        view.setTypeface(base, bold ? Typeface.BOLD : Typeface.NORMAL);
        view.setGravity(Gravity.START);
        return view;
    }

    private int dp(float value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
