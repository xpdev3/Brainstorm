package brainstorm.prism.android;

import android.app.Activity;
import android.appwidget.AppWidgetManager;
import android.content.ComponentName;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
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

import java.util.Calendar;
import java.util.Locale;

import brainstorm.prism.Palette;

/**
 * The app: the tracker, the year, and the picker — in that order.
 *
 * <p>1.0.1 opened on a clock and nothing else, which is not what the plan is. This build answers the
 * question the user actually has — <em>where am I in the year, and what is this week</em> — before it
 * offers the home-screen card:</p>
 *
 * <ul>
 *   <li><b>Tracker</b> — the year and the day, the share of the year gone, this week's deliverables
 *       from {@link Roadmap}, today's four tasks, the DSA count against the 500 target, and the
 *       streak. Every tick writes through {@link Store} and redraws the widgets, so the card and the
 *       app can never show different numbers.</li>
 *   <li><b>Year</b> — all 52 weeks grouped by phase, current week marked, so the plan is in the
 *       phone and not only on the web page it was written on.</li>
 *   <li><b>Widget</b> — the five palettes, the two cards, and the pin.</li>
 * </ul>
 *
 * <p>Built in code rather than inflated from a layout: every measurement is a function of the
 * screen, and the widget's one layout is the only XML the app ships.</p>
 */
public class PrismActivity extends Activity {

    private static final int BG = 0xFF07080B;
    private static final int CARD = 0xFF11141C;
    private static final int INK = 0xFFEEF3FF;
    private static final int DIM = 0xFF94A3C8;
    private static final int ACCENT = 0xFF6C8CFF;
    private static final int HAIRLINE = 0x1AFFFFFF;

    private static final int TRACKER = 0;
    private static final int YEAR = 1;
    private static final int WIDGET = 2;

    private static final Typeface LIGHT = Typeface.create("sans-serif-light", Typeface.NORMAL);
    private static final Typeface MEDIUM = Typeface.create("sans-serif-medium", Typeface.NORMAL);

    private final Handler handler = new Handler();
    private final Runnable minute = new Runnable() {
        @Override
        public void run() {
            boolean newDay = !today().equals(today);
            if (newDay) {
                // the date rolled over while the app was open: the page is now yesterday's
                refresh();
            }
            // on the minute the clock cards move; the year card only when the date does
            renderPreviews(newDay);
            scheduleMinute();
        }
    };

    /** The widget push, debounced: a burst of taps is one redraw, not one per tap. */
    private final Runnable pushWidgetsTask = new Runnable() {
        @Override
        public void run() {
            final Context app = getApplicationContext();
            Work.run(new Runnable() {
                @Override
                public void run() {
                    PrismWidgetProvider.refreshAll(app);
                }
            });
        }
    };

    private Store store;
    private String today;

    private LinearLayout[] panes = new LinearLayout[3];
    private TextView[] tabs = new TextView[3];
    private boolean widgetShown;

    private TextView yearValue;
    private TextView dayValue;
    private TextView yearCaption;
    private TextView weekCaption;
    private TextView weekTitle;
    private LinearLayout weekItems;
    private LinearLayout tickRows;
    private TextView todayCaption;
    private TextView dsaValue;
    private TextView dsaCaption;
    private Bar goalBar;
    private TextView streakValue;
    private TextView doneValue;
    private Bar yearBar;

    private LinearLayout yearList;
    private int listedWeek;

    private ImageView squareView;
    private ImageView wideView;
    private ImageView yearView;
    private LinearLayout textPreviews;
    private TextView themeCaption;
    private LinearLayout chips;
    private String shownPreset;
    private int sideDp = 260;
    /** Bumped per request; a render that finishes late is dropped instead of painted. */
    private int previewGeneration;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        int screenDp = getResources().getConfiguration().screenWidthDp;
        sideDp = Math.max(180, Math.min(268, screenDp - 64));
        store = Store.load(this);
        today = today();
        setContentView(buildUi());
        select(TRACKER);
        refresh();
    }

    @Override
    protected void onResume() {
        super.onResume();
        store = Store.load(this);
        refresh();
        // the clock moved while the app was away, so the previews are stale even though the tab is
        renderPreviews(true);
        scheduleMinute();
    }

    @Override
    protected void onPause() {
        super.onPause();
        handler.removeCallbacks(minute);
    }

    // -- shell ----------------------------------------------------------------

    private View buildUi() {
        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(BG);
        scroll.setFillViewport(true);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(22), dp(40), dp(22), dp(36));
        scroll.addView(root, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        TextView title = text("Prism", 40, INK, LIGHT);
        title.setLetterSpacing(0.05f);
        root.addView(title);

        TextView sub = text("The year, week by week.", 14, DIM, LIGHT);
        sub.setPadding(0, dp(6), 0, dp(20));
        root.addView(sub);

        root.addView(buildTabs());

        panes[TRACKER] = buildTracker();
        panes[YEAR] = buildYearPane();
        panes[WIDGET] = buildWidgetPane();
        for (LinearLayout pane : panes) {
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            params.topMargin = dp(22);
            root.addView(pane, params);
        }
        return scroll;
    }

    private View buildTabs() {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setBackground(round(0xFF10131B, dp(14)));
        row.setPadding(dp(4), dp(4), dp(4), dp(4));

        String[] names = {"Tracker", "Year", "Widget"};
        for (int i = 0; i < names.length; i++) {
            final int index = i;
            TextView tab = text(names[i], 13, DIM, MEDIUM);
            tab.setGravity(Gravity.CENTER);
            tab.setPadding(0, dp(10), 0, dp(10));
            tab.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View view) {
                    select(index);
                }
            });
            row.addView(tab, new LinearLayout.LayoutParams(0,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            tabs[i] = tab;
        }
        return row;
    }

    private void select(int index) {
        for (int i = 0; i < panes.length; i++) {
            boolean active = i == index;
            panes[i].setVisibility(active ? View.VISIBLE : View.GONE);
            tabs[i].setTextColor(active ? BG : DIM);
            tabs[i].setBackground(active ? round(ACCENT, dp(11)) : null);
        }
        widgetShown = index == WIDGET;
        if (widgetShown) {
            renderPreviews(true);
        }
        if (index == YEAR) {
            buildYear();
        }
    }

    // -- tracker --------------------------------------------------------------

    private LinearLayout buildTracker() {
        LinearLayout pane = column();

        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.BOTTOM);
        yearValue = text("", 34, INK, LIGHT);
        header.addView(yearValue, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        dayValue = text("", 11, DIM, MEDIUM);
        dayValue.setLetterSpacing(0.16f);
        dayValue.setGravity(Gravity.END);
        header.addView(dayValue);
        pane.addView(header);

        yearBar = new Bar(this);
        LinearLayout.LayoutParams barParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(6));
        barParams.topMargin = dp(12);
        pane.addView(yearBar, barParams);

        yearCaption = text("", 12, DIM, LIGHT);
        yearCaption.setPadding(0, dp(10), 0, 0);
        pane.addView(yearCaption);

        // this week's plan
        LinearLayout week = card();
        LinearLayout.LayoutParams weekParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        weekParams.topMargin = dp(22);
        pane.addView(week, weekParams);

        weekCaption = text("", 10, ACCENT, MEDIUM);
        weekCaption.setLetterSpacing(0.18f);
        week.addView(weekCaption);

        weekTitle = text("", 19, INK, LIGHT);
        weekTitle.setPadding(0, dp(8), 0, dp(10));
        week.addView(weekTitle);

        weekItems = column();
        week.addView(weekItems);

        // today
        todayCaption = text("", 10, DIM, MEDIUM);
        todayCaption.setLetterSpacing(0.18f);
        LinearLayout.LayoutParams todayParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        todayParams.topMargin = dp(26);
        pane.addView(todayCaption, todayParams);

        tickRows = column();
        LinearLayout.LayoutParams tickParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tickParams.topMargin = dp(6);
        pane.addView(tickRows, tickParams);

        // dsa
        LinearLayout dsa = card();
        LinearLayout.LayoutParams dsaParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        dsaParams.topMargin = dp(18);
        pane.addView(dsa, dsaParams);

        LinearLayout dsaRow = new LinearLayout(this);
        dsaRow.setOrientation(LinearLayout.HORIZONTAL);
        dsaRow.setGravity(Gravity.CENTER_VERTICAL);
        dsa.addView(dsaRow);

        LinearLayout dsaText = column();
        dsaRow.addView(dsaText, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView dsaLabel = text("DSA PROBLEMS", 10, DIM, MEDIUM);
        dsaLabel.setLetterSpacing(0.18f);
        dsaText.addView(dsaLabel);

        dsaValue = text("", 26, INK, LIGHT);
        dsaValue.setPadding(0, dp(4), 0, 0);
        dsaText.addView(dsaValue);

        dsaRow.addView(step("-", -1), stepParams());
        dsaRow.addView(step("+", 1), stepParams());

        goalBar = new Bar(this);
        LinearLayout.LayoutParams goalParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(5));
        goalParams.topMargin = dp(14);
        dsa.addView(goalBar, goalParams);

        dsaCaption = text("", 12, DIM, LIGHT);
        dsaCaption.setPadding(0, dp(10), 0, 0);
        dsa.addView(dsaCaption);

        // streak
        LinearLayout stats = new LinearLayout(this);
        stats.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams statsParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        statsParams.topMargin = dp(18);
        pane.addView(stats, statsParams);

        LinearLayout streak = card();
        LinearLayout.LayoutParams half = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        stats.addView(streak, half);

        TextView streakLabel = text("STREAK", 10, DIM, MEDIUM);
        streakLabel.setLetterSpacing(0.18f);
        streak.addView(streakLabel);
        streakValue = text("", 24, INK, LIGHT);
        streak.addView(streakValue);

        LinearLayout done = card();
        LinearLayout.LayoutParams otherHalf = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        otherHalf.leftMargin = dp(12);
        stats.addView(done, otherHalf);

        TextView doneLabel = text("DAYS DONE", 10, DIM, MEDIUM);
        doneLabel.setLetterSpacing(0.18f);
        done.addView(doneLabel);
        doneValue = text("", 24, INK, LIGHT);
        done.addView(doneValue);

        return pane;
    }

    private View step(String glyph, final int delta) {
        TextView button = text(glyph, 20, INK, MEDIUM);
        button.setGravity(Gravity.CENTER);
        button.setBackground(round(0xFF1B2130, dp(20)));
        button.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                Store fresh = Store.load(PrismActivity.this);
                fresh.addProblems(today, delta);
                fresh.save(PrismActivity.this);
                commit(fresh);
            }
        });
        return button;
    }

    private LinearLayout.LayoutParams stepParams() {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(dp(44), dp(44));
        params.leftMargin = dp(10);
        return params;
    }

    // -- year -----------------------------------------------------------------

    private LinearLayout buildYearPane() {
        LinearLayout pane = column();
        yearList = column();
        pane.addView(yearList);
        return pane;
    }

    /** All 52 weeks, grouped by phase, current week marked. Rebuilt only when it can change. */
    private void buildYear() {
        int week = Plan.weekOf(Calendar.getInstance());
        if (yearList.getChildCount() > 0 && listedWeek == week) {
            return;
        }
        listedWeek = week;
        yearList.removeAllViews();

        String phase = null;
        for (int number = 1; number <= Roadmap.weeks(); number++) {
            String[] row = Roadmap.week(number);
            if (!row[0].equals(phase)) {
                phase = row[0];
                TextView heading = text(phase.toUpperCase(Locale.US), 10, ACCENT, MEDIUM);
                heading.setLetterSpacing(0.2f);
                LinearLayout.LayoutParams headingParams = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                headingParams.topMargin = dp(number == 1 ? 0 : 22);
                headingParams.bottomMargin = dp(8);
                yearList.addView(heading, headingParams);
            }

            boolean current = number == week;
            LinearLayout line = new LinearLayout(this);
            line.setOrientation(LinearLayout.HORIZONTAL);
            line.setPadding(0, dp(7), 0, dp(7));

            TextView index = text(String.format(Locale.US, "W%02d", number), 11,
                    current ? ACCENT : DIM, MEDIUM);
            index.setLetterSpacing(0.1f);
            line.addView(index, new LinearLayout.LayoutParams(dp(44),
                    ViewGroup.LayoutParams.WRAP_CONTENT));

            LinearLayout body = column();
            line.addView(body, new LinearLayout.LayoutParams(0,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            TextView name = text(row[1], 14, current ? INK : 0xFFC3CCE0, LIGHT);
            body.addView(name);

            if (current) {
                TextView marker = text("THIS WEEK", 9, ACCENT, MEDIUM);
                marker.setLetterSpacing(0.2f);
                marker.setPadding(0, dp(3), 0, dp(4));
                body.addView(marker);
                for (int i = 2; i < row.length; i++) {
                    TextView item = text("· " + row[i], 12, DIM, LIGHT);
                    item.setLineSpacing(dp(3), 1f);
                    body.addView(item);
                }
            }

            yearList.addView(line, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

            View rule = new View(this);
            rule.setBackgroundColor(HAIRLINE);
            yearList.addView(rule, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, 1));
        }
    }

    // -- widget ---------------------------------------------------------------

    private LinearLayout buildWidgetPane() {
        LinearLayout pane = column();

        themeCaption = text("", 10, DIM, MEDIUM);
        themeCaption.setLetterSpacing(0.2f);
        pane.addView(themeCaption);

        chips = new LinearLayout(this);
        chips.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams chipParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        chipParams.topMargin = dp(12);
        pane.addView(chips, chipParams);

        pane.addView(pinButton("Add today's tasks", Settings.TODAY, true), pinParams(24));

        LinearLayout secondRow = new LinearLayout(this);
        secondRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams secondParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        secondParams.topMargin = dp(10);
        pane.addView(secondRow, secondParams);
        secondRow.addView(pinButton("Add this week", Settings.WEEK, false), halfButton(0));
        secondRow.addView(pinButton("Add clock", Settings.CLOCK, false), halfButton(10));

        pane.addView(pinButton("Add year", Settings.YEAR, false), pinParams(10));

        TextView pick = text("Each button adds one card, straight to the kind it says. Long-press "
                + "a card afterwards to resize it — the task cards open up at 4 × 2.",
                12, DIM, LIGHT);
        pick.setLineSpacing(dp(4), 1f);
        pick.setPadding(0, dp(12), 0, 0);
        pane.addView(pick);

        // -- the four cards, in the shapes they land in -------------------------
        squareView = preview();
        LinearLayout.LayoutParams squareParams = centred(dp(sideDp), dp(sideDp));
        squareParams.topMargin = dp(26);
        pane.addView(squareView, squareParams);
        pane.addView(measure("CLOCK · 2 × 2"));

        wideView = preview();
        int wideH = Math.round(sideDp * 110f / 250f);
        LinearLayout.LayoutParams wideParams = centred(dp(sideDp), dp(wideH));
        wideParams.topMargin = dp(20);
        pane.addView(wideView, wideParams);
        pane.addView(measure("CLOCK · 4 × 2"));

        yearView = preview();
        LinearLayout.LayoutParams yearParams = centred(dp(sideDp), dp(sideDp));
        yearParams.topMargin = dp(20);
        pane.addView(yearView, yearParams);
        pane.addView(measure("YEAR · 2 × 2"));

        // the two task cards are the real layout, filled the way the widget fills it, so ticking a
        // line here is the same code path as ticking it on the home screen
        textPreviews = column();
        LinearLayout.LayoutParams textParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        textParams.topMargin = dp(20);
        pane.addView(textPreviews, textParams);

        TextView note = text("Long-press a card to resize it; the task cards read best at 4 × 2. "
                + "Ticking a line here changes the same store the widget writes to.",
                12, DIM, LIGHT);
        note.setLineSpacing(dp(4), 1f);
        note.setPadding(0, dp(22), 0, 0);
        pane.addView(note);

        return pane;
    }

    /** The two text cards, live: the same XML, the same fills, the same toggles as the widget. */
    private void bindTextPreviews() {
        if (textPreviews == null) {
            return;
        }
        Store store = Store.load(this);
        Calendar now = Calendar.getInstance();
        Palette palette = Palette.byName(Settings.preset(this));

        textPreviews.removeAllViews();
        addTextPreview(TextCard.week(store, now), palette, "THIS WEEK · 4 × 2");
        addTextPreview(TextCard.today(store, now), palette, "TODAY · 4 × 2");
    }

    private void addTextPreview(final TextCard card, Palette palette, String caption) {
        int heightDp = Math.round(sideDp * 0.64f);
        View root = getLayoutInflater().inflate(brainstorm.prism.R.layout.prism_text, textPreviews,
                false);
        root.setBackgroundResource(TextSkin.background(palette.name));

        ((TextView) root.findViewById(brainstorm.prism.R.id.text_header)).setText(card.header);
        ((TextView) root.findViewById(brainstorm.prism.R.id.text_header)).setTextColor(TextSkin.dim(palette));
        ((TextView) root.findViewById(brainstorm.prism.R.id.text_title)).setText(card.title);
        ((TextView) root.findViewById(brainstorm.prism.R.id.text_title)).setTextColor(TextSkin.ink(palette));
        ((TextView) root.findViewById(brainstorm.prism.R.id.text_footer)).setText(card.footer);
        ((TextView) root.findViewById(brainstorm.prism.R.id.text_footer)).setTextColor(TextSkin.dim(palette));

        int rows = card.rowsFor(heightDp);
        for (int i = 0; i < TextCard.ROWS; i++) {
            View row = root.findViewById(PrismWidgetProvider.ROWS[i]);
            if (i >= rows) {
                row.setVisibility(View.GONE);
                continue;
            }
            TextView tick = (TextView) root.findViewById(PrismWidgetProvider.TICKS[i]);
            tick.setText(TextCard.glyph(card.done[i]));
            tick.setTextColor(TextSkin.accent(palette));

            TextView label = (TextView) root.findViewById(PrismWidgetProvider.LABELS[i]);
            label.setText(card.labels[i]);
            label.setTextColor(card.done[i] ? TextSkin.dim(palette) : TextSkin.ink(palette));

            final int bit = card.bits[i];
            row.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View view) {
                    toggleRow(card.week, bit);
                }
            });
        }

        LinearLayout.LayoutParams params = centred(dp(sideDp), dp(heightDp));
        params.topMargin = dp(20);
        textPreviews.addView(root, params);
        textPreviews.addView(measure(caption));
    }

    /** Writes a tick from a preview row into the same store the widget's broadcast writes. */
    private void toggleRow(boolean week, int bit) {
        Store fresh = Store.load(this);
        if (week) {
            fresh.toggleWeek(Plan.weekOf(Calendar.getInstance()), bit);
        } else {
            fresh.toggle(today, bit);
        }
        fresh.save(this);
        store = fresh;
        refresh();
        bindTextPreviews();
        pushWidgets();
    }

    private View pinButton(String label, final int kind, boolean primary) {
        TextView view = text(label, 14, primary ? BG : INK, MEDIUM);
        view.setGravity(Gravity.CENTER);
        if (primary) {
            view.setBackground(round(ACCENT, dp(17)));
        } else {
            GradientDrawable outline = round(0x00000000, dp(17));
            outline.setStroke(dp(1.2f), 0x66FFFFFF);
            view.setBackground(outline);
        }
        view.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View clicked) {
                pin(kind);
            }
        });
        return view;
    }

    private LinearLayout.LayoutParams halfButton(int startMarginDp) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, dp(52), 1f);
        params.leftMargin = dp(startMarginDp);
        return params;
    }

    private LinearLayout.LayoutParams pinParams(int topMarginDp) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(54));
        params.topMargin = dp(topMarginDp);
        return params;
    }

    private ImageView preview() {
        ImageView view = new ImageView(this);
        view.setAdjustViewBounds(false);
        view.setScaleType(ImageView.ScaleType.FIT_XY);
        view.setContentDescription(getString(brainstorm.prism.R.string.widget_label));
        return view;
    }

    private TextView measure(String label) {
        TextView view = text(label, 10, DIM, MEDIUM);
        view.setLetterSpacing(0.2f);
        view.setGravity(Gravity.CENTER);
        view.setPadding(0, dp(10), 0, 0);
        return view;
    }

    private void renderPreviews(boolean yearToo) {
        // the minute tick calls this whether or not the page is on screen; three 640 px renders a
        // minute behind an invisible view is battery for nothing
        if (squareView == null || !widgetShown) {
            return;
        }
        final String preset = Settings.preset(this);
        final int side = sideDp;
        final int generation = ++previewGeneration;
        final Context app = getApplicationContext();

        // the caption and the chips are free; they react on the tap that caused them
        themeCaption.setText("THEME · " + preset.toUpperCase(Locale.US));
        if (!preset.equals(shownPreset)) {
            populateChips(preset);
            shownPreset = preset;
        }
        bindTextPreviews();

        Work.run(new Runnable() {
            @Override
            public void run() {
                final int wideH = Math.round(side * 110f / 250f);
                show(generation, squareView,
                        PrismFrame.preview(app, preset, side, side, PrismFrame.CLOCK));
                show(generation, wideView,
                        PrismFrame.preview(app, preset, side, wideH, PrismFrame.CLOCK));
                if (yearToo) {
                    show(generation, yearView,
                            PrismFrame.preview(app, preset, side, side, PrismFrame.YEAR));
                }
            }
        });
    }

    /** Hands one finished bitmap to the UI thread, unless a newer render has superseded it. */
    private void show(final int generation, final ImageView view, final Bitmap bitmap) {
        handler.post(new Runnable() {
            @Override
            public void run() {
                if (generation == previewGeneration) {
                    view.setImageBitmap(bitmap);
                }
            }
        });
    }

    private void populateChips(String preset) {
        if (chips == null) {
            return;
        }
        chips.removeAllViews();
        Palette[] palettes = Palette.presets();
        for (final Palette palette : palettes) {
            boolean selected = palette.name.equals(preset);

            LinearLayout column = column();
            column.setGravity(Gravity.CENTER_HORIZONTAL);

            ChipView chip = new ChipView(this);
            chip.bind(palette, selected);
            chip.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View view) {
                    choose(palette.name);
                }
            });
            column.addView(chip, new LinearLayout.LayoutParams(dp(42), dp(42)));

            TextView name = text(palette.name, 9, selected ? INK : DIM, MEDIUM);
            name.setLetterSpacing(0.08f);
            name.setGravity(Gravity.CENTER);
            name.setPadding(0, dp(7), 0, 0);
            column.addView(name);

            chips.addView(column, new LinearLayout.LayoutParams(0,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        }
    }

    private void choose(String name) {
        Settings.setPreset(this, name);
        shownPreset = null;
        renderPreviews(true);
        pushWidgets();
    }

    /**
     * Pins one card.
     *
     * The third argument is the point: the launcher answers it with the new widget's id, and that is
     * the only moment the app can say *which* of the four cards this placement is. Passing null here
     * — which 1.1.x did — means "whatever the provider defaults to", and on a launcher that lists one
     * provider that is why only the clock could ever be added.
     */
    private void pin(int kind) {
        AppWidgetManager manager = AppWidgetManager.getInstance(this);
        if (!manager.isRequestPinAppWidgetSupported()) {
            Toast.makeText(this, "This launcher cannot pin widgets. Add one from its widget list "
                    + "and choose the card there.", Toast.LENGTH_LONG).show();
            return;
        }
        Intent callback = new Intent(this, PrismWidgetProvider.class);
        callback.setAction(PrismWidgetProvider.ACTION_PINNED);
        callback.putExtra(PrismWidgetProvider.EXTRA_KIND, kind);
        PendingIntent success = PendingIntent.getBroadcast(this, 100 + kind, callback,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        manager.requestPinAppWidget(new ComponentName(this, PrismWidgetProvider.class), null,
                success);
    }

    // -- state ----------------------------------------------------------------

    private String today() {
        return Plan.key(Calendar.getInstance());
    }

    private void refresh() {
        today = today();
        Calendar now = Calendar.getInstance();
        int year = Plan.year(now);
        int days = Plan.daysInYear(year);
        int day = Plan.dayOfYear(now);
        int percent = Plan.yearPercent(now);

        yearValue.setText(String.valueOf(year));
        dayValue.setText("DAY " + day + " / " + days);
        yearBar.set(percent / 100f, 0xFF232838, ACCENT);
        yearCaption.setText(percent + "% gone · " + (days - day + 1) + " days left");

        int week = Plan.weekOf(now);
        String[] plan = Roadmap.week(week);
        weekCaption.setText("WEEK " + week + " OF " + Roadmap.weeks() + " · "
                + plan[0].toUpperCase(Locale.US));
        weekTitle.setText(plan[1]);
        weekItems.removeAllViews();
        for (int i = 2; i < plan.length; i++) {
            TextView item = text("· " + plan[i], 13, DIM, LIGHT);
            item.setLineSpacing(dp(4), 1f);
            item.setPadding(0, 0, 0, dp(4));
            weekItems.addView(item);
        }

        buildTicks();
        int mask = store.todayMask(today);
        int done = 0;
        for (int bit = 0; bit < 4; bit++) {
            if ((mask & (1 << bit)) != 0) {
                done++;
            }
        }
        todayCaption.setText("TODAY · " + done + " OF 4");

        int problems = store.total();
        dsaValue.setText(problems + " / " + Store.DSA_GOAL);
        goalBar.set(Math.min(1f, problems / (float) Store.DSA_GOAL), 0xFF232838, ACCENT);
        int todayProblems = store.problems(today);
        dsaCaption.setText(todayProblems + " today · " + Math.max(0, Store.DSA_MISSION - todayProblems)
                + " to go for today's mission");

        int streak = store.streak(now);
        streakValue.setText(streak + (streak == 1 ? " day" : " days"));
        int complete = store.completeDays(year);
        doneValue.setText(complete + (complete == 1 ? " day" : " days"));
    }

    private void buildTicks() {
        tickRows.removeAllViews();

        // the DSA line is a counter, not a switch: it is done when two problems are logged, and
        // tapping it logs one — the same gesture the web app's tap target has
        int problems = store.problems(today);
        tickRows.addView(line("DSA · " + Store.DSA_MISSION + " problems",
                        problems >= Store.DSA_MISSION || store.ticked(today, Store.DSA_TICK),
                        new View.OnClickListener() {
                            @Override
                            public void onClick(View view) {
                                edit(true);
                            }
                        }),
                new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT));

        tickRows.addView(line("Learn", store.ticked(today, Store.LEARN), toggle(Store.LEARN)),
                new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT));
        tickRows.addView(line("Revise", store.ticked(today, Store.REVISE), toggle(Store.REVISE)),
                new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT));
        tickRows.addView(line("GitHub commit", store.ticked(today, Store.GITHUB),
                        toggle(Store.GITHUB)),
                new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT));
    }

    private View.OnClickListener toggle(final int bit) {
        return new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                Store fresh = Store.load(PrismActivity.this);
                fresh.toggle(today, bit);
                fresh.save(PrismActivity.this);
                commit(fresh);
            }
        };
    }

    /**
     * Persists an edit: the page repaints immediately, the home screen within a beat.
     *
     * The tick, the count and the streak are text, so they cost nothing — they go on screen before
     * the click handler returns. The widget cards are a render each, so they are pushed off the UI
     * thread and debounced; a tap that used to block for about a second now blocks for none of it.
     */
    private void commit(Store fresh) {
        store = fresh;
        refresh();
        pushWidgets();
    }

    private void pushWidgets() {
        handler.removeCallbacks(pushWidgetsTask);
        handler.postDelayed(pushWidgetsTask, 150);
    }

    /** Logs one more problem for today. Shared by the + button and the DSA line. */
    private void edit(boolean addProblem) {
        Store fresh = Store.load(this);
        fresh.addProblems(today, addProblem ? 1 : -1);
        commit(fresh);
    }

    private LinearLayout line(String label, boolean on, View.OnClickListener click) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, dp(9), 0, dp(9));

        TickView tick = new TickView(this);
        tick.setOn(on);
        row.addView(tick, new LinearLayout.LayoutParams(dp(24), dp(24)));

        TextView name = text(label, 14, on ? INK : 0xFFC3CCE0, LIGHT);
        name.setPadding(dp(14), 0, 0, 0);
        row.addView(name, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        row.setOnClickListener(click);
        return row;
    }

    private void scheduleMinute() {
        handler.removeCallbacks(minute);
        long now = System.currentTimeMillis();
        handler.postDelayed(minute, 60000L - now % 60000L + 120L);
    }

    // -- helpers --------------------------------------------------------------

    private LinearLayout column() {
        LinearLayout view = new LinearLayout(this);
        view.setOrientation(LinearLayout.VERTICAL);
        return view;
    }

    private LinearLayout card() {
        LinearLayout view = column();
        view.setBackground(round(CARD, dp(18)));
        view.setPadding(dp(18), dp(16), dp(18), dp(18));
        return view;
    }

    private LinearLayout.LayoutParams centred(int width, int height) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(width, height);
        params.gravity = Gravity.CENTER_HORIZONTAL;
        return params;
    }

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
