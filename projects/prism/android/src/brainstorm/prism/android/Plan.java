package brainstorm.prism.android;

import java.util.Calendar;

/**
 * Where we are in the year, in the units the plan is written in.
 *
 * <p>The tracker is deliberately calendar-based rather than "days since you installed it": the plan
 * is a year of placement prep, week 1 is the first week of January, and the countdown the user
 * actually cares about is how much of the year is gone. `weekOf()` therefore returns the plan's
 * week number — 1 to 52 — not the ISO week, which would put 30 December in week 1 of the next year
 * and make the roadmap disagree with the calendar on the wall.</p>
 */
final class Plan {

    private static final String[] WEEKDAY =
            {"SUN", "MON", "TUE", "WED", "THU", "FRI", "SAT"};
    private static final String[] MONTH =
            {"JAN", "FEB", "MAR", "APR", "MAY", "JUN", "JUL", "AUG", "SEP", "OCT", "NOV", "DEC"};

    private Plan() {
    }

    /** "SAT 2 JAN" — the date label the cards were drawn with. Pure, so the tests can reach it. */
    static String label(Calendar now) {
        return WEEKDAY[now.get(Calendar.DAY_OF_WEEK) - Calendar.SUNDAY]
                + " " + now.get(Calendar.DAY_OF_MONTH)
                + " " + MONTH[now.get(Calendar.MONTH)];
    }

    static int year(Calendar now) {
        return now.get(Calendar.YEAR);
    }

    /** First of January for a year, at midnight. */
    static Calendar startOf(int year) {
        Calendar start = Calendar.getInstance();
        start.set(year, Calendar.JANUARY, 1, 0, 0, 0);
        start.set(Calendar.MILLISECOND, 0);
        return start;
    }

    /** 1-based day of the year: 1 January is 1. */
    static int dayOfYear(Calendar now) {
        return now.get(Calendar.DAY_OF_YEAR);
    }

    static int daysInYear(int year) {
        Calendar start = startOf(year);
        Calendar next = startOf(year + 1);
        return (int) ((next.getTimeInMillis() - start.getTimeInMillis()) / 86400000L);
    }

    /** 0..100, the share of the year that has gone. */
    static int yearPercent(Calendar now) {
        int days = daysInYear(year(now));
        return Math.round((dayOfYear(now) - 1) * 100f / days);
    }

    /**
     * 1..100, the share of the plan's 52 weeks that has gone.
     *
     * The year card's ring used to show the share of the *calendar* year, which is honest and reads
     * as a bug on 2 January: a zero in a ring looks like a broken card. The plan is 52 weeks, so this
     * is the number the card is actually about, and it is never 0 once week 1 has begun.
     */
    static int planPercent(Calendar now) {
        return Math.max(1, Math.round(weekOf(now) * 100f / Roadmap.weeks()));
    }

    /** 1..52 — the plan's week, clamped so a 53rd week still reads the last row. */
    static int weekOf(Calendar now) {
        int week = (dayOfYear(now) - 1) / 7 + 1;
        return Math.max(1, Math.min(Roadmap.weeks(), week));
    }

    /** "2027-01-02" — the key a day's record is stored under. */
    static String key(Calendar day) {
        return String.format("%04d-%02d-%02d", day.get(Calendar.YEAR),
                day.get(Calendar.MONTH) + 1, day.get(Calendar.DAY_OF_MONTH));
    }

    /** The key of the day before {@code key}, or null if it cannot be parsed. */
    static String previous(String key) {
        Calendar day = parse(key);
        if (day == null) {
            return null;
        }
        day.add(Calendar.DAY_OF_MONTH, -1);
        return key(day);
    }

    static Calendar parse(String key) {
        try {
            String[] parts = key.split("-");
            Calendar day = Calendar.getInstance();
            day.clear();
            day.set(Integer.parseInt(parts[0]), Integer.parseInt(parts[1]) - 1,
                    Integer.parseInt(parts[2]));
            return day;
        } catch (RuntimeException broken) {
            return null;
        }
    }
}
