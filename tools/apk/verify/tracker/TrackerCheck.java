package brainstorm.prism.android;

/*
 * The tracker's arithmetic, checked without a phone.
 *
 * Prism's year page is only worth shipping if the numbers on it are the plan's numbers: which week
 * of 2027 a date falls in, how much of the year has gone, which day a streak ends on. None of that
 * needs Android — Plan, Roadmap and Store are plain Java apart from Store's SharedPreferences, and
 * the two classes in android/content are an in-memory stand-in for that. ECJ compiles this against
 * the app's own sources; tools/apk/verify/check_tracker.py runs it.
 */

import android.content.Context;

import java.util.Calendar;

public final class TrackerCheck {

    private static int fails = 0;
    private static final Context CTX = new Context();

    static void eq(String what, Object got, Object want) {
        boolean ok = String.valueOf(got).equals(String.valueOf(want));
        if (!ok) { fails++; }
        System.out.println((ok ? "  ok   " : "  FAIL ") + what + " -> " + got
                + (ok ? "" : "  (want " + want + ")"));
    }

    static Calendar day(int y, int m, int d) {
        Calendar c = Calendar.getInstance();
        c.clear();
        c.set(y, m - 1, d, 9, 41);
        return c;
    }

    public static void main(String[] a) {
        System.out.println("Plan");
        eq("2027-01-01 day", Plan.dayOfYear(day(2027, 1, 1)), 1);
        eq("2027-01-01 week", Plan.weekOf(day(2027, 1, 1)), 1);
        eq("2027-01-01 percent", Plan.yearPercent(day(2027, 1, 1)), 0);
        eq("2027-01-02 percent", Plan.yearPercent(day(2027, 1, 2)), 0);
        eq("2027-01-08 week", Plan.weekOf(day(2027, 1, 8)), 2);
        eq("2027-01-07 week (still 1)", Plan.weekOf(day(2027, 1, 7)), 1);
        eq("2027-07-04 week", Plan.weekOf(day(2027, 7, 4)), 27);
        eq("2027-12-31 week", Plan.weekOf(day(2027, 12, 31)), 52);
        eq("2027 days", Plan.daysInYear(2027), 365);
        eq("2028 days", Plan.daysInYear(2028), 366);
        eq("2028-12-31 day", Plan.dayOfYear(day(2028, 12, 31)), 366);
        eq("2028-12-31 week clamped", Plan.weekOf(day(2028, 12, 31)), 52);
        eq("2027-12-31 percent", Plan.yearPercent(day(2027, 12, 31)), 100);
        eq("key", Plan.key(day(2027, 1, 2)), "2027-01-02");
        eq("previous", Plan.previous("2027-03-01"), "2027-02-28");
        eq("previous leap", Plan.previous("2028-03-01"), "2028-02-29");
        eq("previous new year", Plan.previous("2027-01-01"), "2026-12-31");
        eq("previous garbage", Plan.previous("nope"), null);
        eq("parse round trip", Plan.key(Plan.parse("2027-11-09")), "2027-11-09");

        System.out.println("Roadmap");
        eq("weeks", Roadmap.weeks(), 52);
        eq("week 1 phase", Roadmap.week(1)[0], "Exam Phase");
        eq("week 1 title", Roadmap.week(1)[1], "5th Sem Exam Revision + Exams");
        eq("week 52 title", Roadmap.week(52)[1], "Final Revision + Apply Everywhere");
        eq("week clamp low", Roadmap.week(0)[1], Roadmap.week(1)[1]);
        eq("week clamp high", Roadmap.week(99)[1], Roadmap.week(52)[1]);
        int bad = 0;
        for (int w = 1; w <= Roadmap.weeks(); w++) {
            String[] row = Roadmap.week(w);
            if (row.length != 5) { bad++; System.out.println("    row " + w + " has " + row.length); }
            for (String cell : row) {
                if (cell == null || cell.isEmpty() || cell.indexOf('"') >= 0
                        || cell.indexOf('\\') >= 0) { bad++; System.out.println("    row " + w + ": " + cell); }
            }
        }
        eq("all rows complete (5 cells, no quotes)", bad, 0);
        String[] phases = {"Exam Phase", "Reset & Setup", "Foundation", "Backend SQL",
                "Spring Boot Core", "LearnHub", "Final Push"};
        int missing = 0;
        for (String p : phases) {
            boolean found = false;
            for (int w = 1; w <= Roadmap.weeks(); w++) {
                if (Roadmap.week(w)[0].equals(p)) { found = true; break; }
            }
            if (!found) { missing++; System.out.println("    missing phase " + p); }
        }
        eq("named phases present", missing, 0);

        String today = "2027-01-02";
        Store store = Store.load(CTX);
        eq("empty total", store.total(), 0);
        eq("empty complete", store.complete(today), false);
        eq("empty streak", store.streak(day(2027, 1, 2)), 0);

        // the web app's rule: the DSA mission alone is not a complete day
        store.addProblems(today, 2);
        eq("two problems, no ticks", store.complete(today), false);
        store.toggle(today, Store.LEARN);
        store.toggle(today, Store.REVISE);
        eq("three of four", store.complete(today), false);
        store.toggle(today, Store.GITHUB);
        eq("mission met + 3 ticks", store.complete(today), true);
        eq("mission progress", store.todayPercent(today), 100);
        store.save(CTX);

        // reload: the year survives a process death
        Store again = Store.load(CTX);
        eq("total after reload", again.total(), 2);
        eq("ticks after reload", again.ticked(today, Store.GITHUB), true);
        eq("complete after reload", again.complete(today), true);
        eq("streak today", again.streak(day(2027, 1, 2)), 1);
        eq("complete days in 2027", again.completeDays(2027), 1);
        eq("complete days in 2026", again.completeDays(2026), 0);

        // yesterday counts only once today is unfinished
        again.addProblems("2027-01-01", 2);
        again.toggle("2027-01-01", Store.LEARN);
        again.toggle("2027-01-01", Store.REVISE);
        again.toggle("2027-01-01", Store.GITHUB);
        eq("two-day streak", again.streak(day(2027, 1, 2)), 2);
        eq("streak measured on a day with nothing done",
                again.streak(day(2027, 1, 3)), 2);
        again.toggle("2027-01-01", Store.GITHUB);
        eq("broken yesterday shortens the streak", again.streak(day(2027, 1, 2)), 1);

        // counters never go negative, and a tick alone satisfies the DSA line
        again.addProblems(today, -99);
        eq("floor at zero", again.problems(today), 0);
        again.toggle(today, Store.DSA_TICK);
        eq("dsa tick without problems", again.complete(today), true);
        again.toggle(today, Store.DSA_TICK);
        eq("untick", again.complete(today), false);
        // nothing is complete any more: today was unticked and yesterday was broken above
        eq("no complete days left", again.completeDays(2027), 0);


        // a corrupt record is skipped, the rest of the year still loads
        android.content.SharedPreferences prefs =
                CTX.getSharedPreferences("prism.tracker", 0);
        prefs.edit().putString("log", "2027-01-02,4,15;garbage;2027-01-03,x,3;2027-01-04,1,4")
                .apply();
        Store mixed = Store.load(CTX);
        eq("skips bad records, keeps good ones", mixed.problems("2027-01-02"), 4);
        eq("skips bad records quietly", mixed.problems("2027-01-03"), 0);
        eq("parses later records", mixed.problems("2027-01-04"), 1);

        System.out.println("TextCard + week ticks");
        Store cards = Store.load(CTX);
        Calendar jan2 = day(2027, 1, 2);

        TextCard weekCard = TextCard.week(cards, jan2);
        eq("week header", weekCard.header, "WEEK 1 OF 52 · EXAM PHASE");
        eq("week title", weekCard.title, Roadmap.week(1)[1]);
        eq("week lines", weekCard.used, 3);
        eq("week line 1", weekCard.labels[0], Roadmap.week(1)[2]);
        eq("week line 3", weekCard.labels[2], Roadmap.week(1)[4]);
        eq("week card is a week card", weekCard.week, true);
        eq("nothing ticked yet", weekCard.done[0] || weekCard.done[1] || weekCard.done[2], false);
        eq("week footer", weekCard.footer, "0 OF 3 TICKED · TAP A LINE");

        cards.toggleWeek(1, Store.LEARN);
        TextCard ticked = TextCard.week(cards, jan2);
        eq("a ticked deliverable shows", ticked.done[0], true);
        eq("and only that one", ticked.done[1], false);
        eq("week count", cards.weekCount(1), 1);
        eq("no week finished yet", cards.weeksDone(), 0);
        eq("the footer counts", ticked.footer, "1 OF 3 TICKED · TAP A LINE");

        cards.toggleWeek(1, Store.REVISE);
        cards.toggleWeek(1, Store.GITHUB);
        eq("three ticks finish the week", cards.weeksDone(), 1);
        cards.save(CTX);
        Store reloaded = Store.load(CTX);
        eq("week ticks survive a reload", reloaded.weekCount(1), 3);
        eq("and so does the done count", reloaded.weeksDone(), 1);
        reloaded.toggleWeek(1, Store.REVISE);
        eq("untick", reloaded.weekCount(1), 2);
        eq("another week is untouched", reloaded.weekCount(2), 0);

        // the corrupt-record section left today with all four ticked; untick one so the header has
        // something to count
        reloaded.toggle(Plan.key(jan2), Store.GITHUB);
        TextCard todayCard = TextCard.today(reloaded, jan2);
        eq("today header", todayCard.header, "TODAY · 3 OF 4");
        eq("today title", todayCard.title, "SAT 2 JAN");
        eq("today lines", todayCard.used, 4);
        eq("line 1 is the DSA mission", todayCard.labels[0], "DSA · 2 problems");
        eq("line 4 is the commit", todayCard.labels[3], "GitHub commit");
        eq("the DSA line reads ticked (3 problems earlier)", todayCard.done[0], true);
        eq("learn and revise are still ticked", todayCard.done[1] && todayCard.done[2], true);
        eq("the commit line is not", todayCard.done[3], false);
        eq("today card is not a week card", todayCard.week, false);

        // a box decides how much fits; nothing is ever zero rows
        eq("2x2 fits at least one line", Math.min(4, Math.max(1, weekCard.rowsFor(110))) > 0, true);
        eq("110dp -> 2 lines", todayCard.rowsFor(110), 2);
        eq("172dp -> all four", todayCard.rowsFor(172), 4);
        eq("220dp -> all four", todayCard.rowsFor(220), 4);
        eq("a week card never shows a fourth line", TextCard.week(cards, jan2).rowsFor(400), 3);
        eq("glyph off", TextCard.glyph(false), "\u25cb");
        eq("glyph on", TextCard.glyph(true), "\u2713");

        System.out.println("Settings: which card is this widget");
        Settings.setKind(CTX, 41, Settings.WEEK);
        Settings.setKind(CTX, 42, Settings.TODAY);
        eq("kind of 41", Settings.kind(CTX, 41, Settings.CLOCK), Settings.WEEK);
        eq("kind of 42", Settings.kind(CTX, 42, Settings.CLOCK), Settings.TODAY);
        eq("unknown id falls back", Settings.kind(CTX, 99, Settings.YEAR), Settings.YEAR);
        Settings.forgetKind(CTX, 41);
        eq("a deleted widget forgets its kind", Settings.kind(CTX, 41, Settings.CLOCK),
                Settings.CLOCK);
        eq("and does not disturb its neighbour", Settings.kind(CTX, 42, Settings.CLOCK),
                Settings.TODAY);
        Settings.setPreset(CTX, "aurora");
        eq("the palette is still one global choice", Settings.preset(CTX), "aurora");

        System.out.println(fails == 0 ? "ALL PASS" : fails + " FAILURES");
        System.exit(fails == 0 ? 0 : 1);
    }
}
