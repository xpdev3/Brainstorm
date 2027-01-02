package brainstorm.prism.android;

import java.util.Calendar;
import java.util.Locale;

/**
 * A text card's contents, computed once and applied twice.
 *
 * <p>The clock and year cards are pictures — the renderer hands back an {@code int[]} and that is
 * the whole card. The week and today cards are not: they are a heading, a title, up to four tick
 * lines and a footer, and those have to be real widgets on the home screen because each line has to
 * be tappable. That makes the same card exist twice, once as {@code RemoteViews} in the provider and
 * once as inflated views in the app's preview — so the <em>contents</em> live here, in one place, and
 * both sides only differ in how they paint it.</p>
 *
 * <p>Everything a line needs to be toggled is in {@link #bits}: the provider turns that into a
 * broadcast, the preview into a click listener, and both end up in the same {@link Store}.</p>
 */
final class TextCard {

    /** How many tick lines a card can carry; the layout has exactly this many rows. */
    static final int ROWS = 4;

    final boolean week;
    final String header;
    final String title;
    final String footer;
    final String[] labels = new String[ROWS];
    final boolean[] done = new boolean[ROWS];
    final int[] bits = new int[ROWS];
    /** How many of {@link #labels} are in use: 3 for a week, 4 for today. */
    int used;

    private TextCard(boolean week, String header, String title, String footer) {
        this.week = week;
        this.header = header;
        this.title = title;
        this.footer = footer;
    }

    /** Today's four tasks, the DSA count and the streak. */
    static TextCard today(Store store, Calendar now) {
        String day = Plan.key(now);
        int mask = store.todayMask(day);
        int done = 0;
        for (int bit = 0; bit < ROWS; bit++) {
            if ((mask & (1 << bit)) != 0) {
                done++;
            }
        }
        TextCard card = new TextCard(false,
                "TODAY · " + done + " OF 4",
                Plan.label(now),
                store.total() + " / " + Store.DSA_GOAL + " DSA · " + store.streak(now)
                        + (store.streak(now) == 1 ? " day streak" : " days streak"));
        card.line(0, "DSA · " + Store.DSA_MISSION + " problems", Store.DSA_TICK, (mask & 1) != 0);
        card.line(1, "Learn", Store.LEARN, (mask & 2) != 0);
        card.line(2, "Revise", Store.REVISE, (mask & 4) != 0);
        card.line(3, "GitHub commit", Store.GITHUB, (mask & 8) != 0);
        card.used = ROWS;
        return card;
    }

    /** This week's plan: its three deliverables, ticked in the plan's own store. */
    static TextCard week(Store store, Calendar now) {
        int number = Plan.weekOf(now);
        String[] row = Roadmap.week(number);
        TextCard card = new TextCard(true,
                "WEEK " + number + " OF " + Roadmap.weeks() + " · "
                        + row[0].toUpperCase(Locale.US),
                row[1],
                store.weekCount(number) + " OF 3 TICKED · TAP A LINE");
        card.line(0, row[2], Store.LEARN, store.weekDone(number, Store.LEARN));
        card.line(1, row[3], Store.REVISE, store.weekDone(number, Store.REVISE));
        card.line(2, row[4], Store.GITHUB, store.weekDone(number, Store.GITHUB));
        card.used = 3;
        return card;
    }

    private void line(int index, String label, int bit, boolean done) {
        labels[index] = label;
        bits[index] = bit;
        this.done[index] = done;
    }

    /**
     * How many lines fit in a widget box: the launcher decides the box, not us.
     *
     * A 2x2 card has room for one or two lines; 4x2 — which is what these are drawn for — takes all
     * four. Hiding a line beats clipping it, and the lines that are shown are the first ones, which
     * are the ones that matter.
     */
    int rowsFor(int heightDp) {
        int fit = Math.max(1, (heightDp - 62) / 22);
        return Math.min(used, fit);
    }

    /** "✓" or "○" — text, not a drawable, so no asset and no density problem. */
    static String glyph(boolean done) {
        return done ? "✓" : "○";
    }
}
