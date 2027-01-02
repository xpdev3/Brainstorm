package brainstorm.prism.android;

import android.app.Activity;
import android.appwidget.AppWidgetManager;
import android.content.ComponentName;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.Locale;

import brainstorm.prism.Palette;

/**
 * The picker: two previews of what will land on the home screen, the five palettes, and the pin.
 *
 * <p>Built in code rather than inflated from a layout because every measurement here is a function
 * of the screen (the previews are as wide as the screen allows) and because a hand-rolled build has
 * no layout inflater in it — the widget's one layout is the only XML the app ships.</p>
 *
 * <p>The previews are the real renderer at the real aspect ratios, refreshed on the minute, so what
 * the user picks here is what the alarm will draw.</p>
 */
public class PrismActivity extends Activity {

    private static final int BG = 0xFF07080B;
    private static final int INK = 0xFFEEF3FF;
    private static final int DIM = 0xFF94A3C8;

    private static final Typeface LIGHT = Typeface.create("sans-serif-light", Typeface.NORMAL);
    private static final Typeface MEDIUM = Typeface.create("sans-serif-medium", Typeface.NORMAL);

    private ImageView squareView;
    private ImageView wideView;
    private TextView caption;
    private LinearLayout chips;
    private String shownPreset;
    private int sideDp = 260;

    private final Handler handler = new Handler();
    private final Runnable minute = new Runnable() {
        @Override
        public void run() {
            render();
            scheduleMinute();
        }
    };

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        int screenDp = getResources().getConfiguration().screenWidthDp;
        sideDp = Math.max(180, Math.min(272, screenDp - 48));
        setContentView(buildUi());
    }

    @Override
    protected void onResume() {
        super.onResume();
        render();
        scheduleMinute();
    }

    @Override
    protected void onPause() {
        super.onPause();
        handler.removeCallbacks(minute);
    }

    // -- ui -------------------------------------------------------------------

    private View buildUi() {
        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(BG);
        scroll.setFillViewport(true);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(24), dp(44), dp(24), dp(32));
        scroll.addView(root, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        TextView title = text("Prism", 44, INK, LIGHT);
        title.setLetterSpacing(0.05f);
        root.addView(title);

        TextView sub = text("A glass clock for your home screen.", 15, DIM, LIGHT);
        sub.setPadding(0, dp(8), 0, dp(26));
        root.addView(sub);

        squareView = preview();
        root.addView(squareView, centred(dp(sideDp), dp(sideDp)));
        root.addView(measure("2 × 2"));

        wideView = preview();
        int wideH = Math.round(sideDp * 110f / 250f);
        LinearLayout.LayoutParams wideParams = centred(dp(sideDp), dp(wideH));
        wideParams.topMargin = dp(22);
        root.addView(wideView, wideParams);
        root.addView(measure("4 × 2"));

        caption = text("", 11, DIM, MEDIUM);
        caption.setLetterSpacing(0.22f);
        caption.setPadding(0, dp(34), 0, dp(14));
        root.addView(caption);

        chips = new LinearLayout(this);
        chips.setOrientation(LinearLayout.HORIZONTAL);
        root.addView(chips);

        TextView pin = text("Add to home screen", 16, BG, MEDIUM);
        pin.setGravity(Gravity.CENTER);
        pin.setBackground(round(0xFF6C8CFF, dp(18)));
        pin.setClickable(true);
        pin.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                pin();
            }
        });
        LinearLayout.LayoutParams pinParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(56));
        pinParams.topMargin = dp(34);
        root.addView(pin, pinParams);

        TextView note = text("Long-press the widget to resize it. Tap it any time to change the theme.",
                13, DIM, LIGHT);
        note.setLineSpacing(dp(4), 1f);
        note.setPadding(0, dp(18), 0, 0);
        root.addView(note);

        return scroll;
    }

    private ImageView preview() {
        ImageView view = new ImageView(this);
        view.setAdjustViewBounds(false);
        view.setScaleType(ImageView.ScaleType.FIT_XY);
        view.setContentDescription(getString(brainstorm.prism.R.string.widget_label));
        return view;
    }

    private TextView measure(String label) {
        TextView view = text(label, 11, DIM, MEDIUM);
        view.setLetterSpacing(0.22f);
        view.setGravity(Gravity.CENTER);
        view.setPadding(0, dp(10), 0, 0);
        return view;
    }

    private LinearLayout.LayoutParams centred(int width, int height) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(width, height);
        params.gravity = Gravity.CENTER_HORIZONTAL;
        return params;
    }

    // -- state ----------------------------------------------------------------

    private void render() {
        String preset = Settings.preset(this);

        squareView.setImageBitmap(PrismFrame.preview(this, preset, sideDp, sideDp));
        int wideH = Math.round(sideDp * 110f / 250f);
        wideView.setImageBitmap(PrismFrame.preview(this, preset, sideDp, wideH));

        caption.setText("THEME · " + preset.toUpperCase(Locale.US));
        if (!preset.equals(shownPreset)) {
            populateChips(preset);
            shownPreset = preset;
        }
    }

    private void populateChips(String preset) {
        if (chips == null) {
            return;
        }
        chips.removeAllViews();
        Palette[] palettes = Palette.presets();
        for (int i = 0; i < palettes.length; i++) {
            final Palette palette = palettes[i];
            boolean selected = palette.name.equals(preset);

            GradientDrawable shape = new GradientDrawable();
            shape.setShape(GradientDrawable.OVAL);
            shape.setColor(palette.backgroundTop);
            shape.setStroke(selected ? dp(2.5f) : dp(1.5f), selected ? INK : palette.accent);

            View chip = new View(this);
            chip.setBackground(shape);
            chip.setAlpha(selected ? 1f : 0.7f);
            chip.setContentDescription(palette.name);
            chip.setClickable(true);
            chip.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View view) {
                    choose(palette.name);
                }
            });

            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(dp(42), dp(42));
            params.rightMargin = dp(16);
            chips.addView(chip, params);
        }
    }

    private void choose(String name) {
        Settings.setPreset(this, name);
        render();
        PrismWidgetProvider.refreshAll(this);
    }

    private void pin() {
        AppWidgetManager manager = AppWidgetManager.getInstance(this);
        ComponentName provider = new ComponentName(this, PrismWidgetProvider.class);
        if (manager.isRequestPinAppWidgetSupported()) {
            manager.requestPinAppWidget(provider, null, null);
            return;
        }
        Toast.makeText(this, "Open your launcher's widget list and pick Prism.",
                Toast.LENGTH_LONG).show();
    }

    private void scheduleMinute() {
        handler.removeCallbacks(minute);
        long now = System.currentTimeMillis();
        handler.postDelayed(minute, 60000L - now % 60000L + 120L);
    }

    // -- helpers --------------------------------------------------------------

    private TextView text(String value, float sizeSp, int colour, Typeface face) {
        TextView view = new TextView(this);
        view.setText(value);
        view.setTextSize(TypedValue.COMPLEX_UNIT_SP, sizeSp);
        view.setTextColor(colour);
        view.setTypeface(face);
        return view;
    }

    private GradientDrawable round(int colour, int radius) {
        GradientDrawable shape = new GradientDrawable();
        shape.setShape(GradientDrawable.RECTANGLE);
        shape.setCornerRadius(radius);
        shape.setColor(colour);
        return shape;
    }

    private int dp(float value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
