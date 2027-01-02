package brainstorm.prism.android;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.Calendar;
import java.util.TreeMap;

/**
 * The tracker's memory: one small record per day.
 *
 * <p>Each day is `date,problems,tasks` — for example `2027-01-02,2,15` — and the whole year is one
 * string. That is on purpose: `SharedPreferences` is the only storage a widget can read without a
 * service or a database, the record is small enough that a year of it is a few kilobytes, and a
 * format this plain cannot corrupt itself the way JSON written by hand does.</p>
 *
 * <p>The four task bits mirror the 365 web app's daily mission (`dsa`, `learn`, `revise`, `github`)
 * so the same year can be tracked in either one. {@link #complete(String)} is the same rule the web
 * app uses: the DSA mission counts when two problems are logged, and the other three have to be
 * ticked.</p>
 */
final class Store {

    static final int LEARN = 1;
    static final int REVISE = 2;
    static final int GITHUB = 4;
    static final int DSA_TICK = 8;
    static final int ALL = LEARN | REVISE | GITHUB | DSA_TICK;

    /** Two problems a day, the same target the web app runs on. */
    static final int DSA_MISSION = 2;
    /** The year's goal. */
    static final int DSA_GOAL = 500;

    private static final String FILE = "prism.tracker";
    private static final String KEY_LOG = "log";
    private static final int KEEP_DAYS = 420;

    private final TreeMap<String, int[]> log;

    private Store(TreeMap<String, int[]> log) {
        this.log = log;
    }

    static Store load(Context context) {
        SharedPreferences prefs = context.getSharedPreferences(FILE, Context.MODE_PRIVATE);
        String raw = prefs.getString(KEY_LOG, "");
        return new Store(parse(raw));
    }

    private static TreeMap<String, int[]> parse(String raw) {
        TreeMap<String, int[]> log = new TreeMap<String, int[]>();
        if (raw == null || raw.isEmpty()) {
            return log;
        }
        for (String record : raw.split(";")) {
            String[] parts = record.split(",");
            if (parts.length != 3) {
                continue;
            }
            try {
                log.put(parts[0], new int[]{Integer.parseInt(parts[1]), Integer.parseInt(parts[2])});
            } catch (NumberFormatException ignored) {
                // a record we cannot read is a record we drop; the rest of the year still loads
            }
        }
        return log;
    }

    void save(Context context) {
        while (log.size() > KEEP_DAYS) {
            log.remove(log.firstKey());
        }
        StringBuilder out = new StringBuilder();
        for (String day : log.keySet()) {
            int[] record = log.get(day);
            if (out.length() > 0) {
                out.append(';');
            }
            out.append(day).append(',').append(record[0]).append(',').append(record[1]);
        }
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE)
                .edit().putString(KEY_LOG, out.toString()).apply();
    }

    // -- one day ---------------------------------------------------------------

    private int[] record(String day) {
        int[] found = log.get(day);
        return found == null ? new int[]{0, 0} : found;
    }

    private int[] write(String day) {
        int[] record = log.get(day);
        if (record == null) {
            record = new int[]{0, 0};
            log.put(day, record);
        }
        return record;
    }

    int problems(String day) {
        return record(day)[0];
    }

    int tasks(String day) {
        return record(day)[1];
    }

    boolean ticked(String day, int bit) {
        return (tasks(day) & bit) != 0;
    }

    void toggle(String day, int bit) {
        write(day)[1] ^= bit;
    }

    /** Adds to today's problems, never below zero. */
    void addProblems(String day, int delta) {
        int[] record = write(day);
        record[0] = Math.max(0, Math.min(40, record[0] + delta));
    }

    /** The web app's rule: two problems (or the tick) plus the other three. */
    boolean complete(String day) {
        int[] record = record(day);
        boolean dsa = record[0] >= DSA_MISSION || (record[1] & DSA_TICK) != 0;
        return dsa && (record[1] & LEARN) != 0 && (record[1] & REVISE) != 0
                && (record[1] & GITHUB) != 0;
    }

    /** Problems logged across the whole year on record. */
    int total() {
        int total = 0;
        for (int[] record : log.values()) {
            total += record[0];
        }
        return total;
    }

    /** Days this year that are complete. */
    int completeDays(int year) {
        int count = 0;
        for (String day : log.keySet()) {
            if (day.startsWith(year + "-") && complete(day)) {
                count++;
            }
        }
        return count;
    }

    /**
     * Consecutive complete days ending today, or ending yesterday when today is not done yet — a
     * streak that breaks at breakfast is not a streak.
     */
    int streak(Calendar now) {
        String day = Plan.key(now);
        if (!complete(day)) {
            day = Plan.previous(day);
        }
        int count = 0;
        while (day != null && complete(day)) {
            count++;
            day = Plan.previous(day);
        }
        return count;
    }

    /** How many of today's four tasks are done, for the widget's ring. */
    int todayMask(String day) {
        int mask = tasks(day);
        int done = 0;
        if (problems(day) >= DSA_MISSION || (mask & DSA_TICK) != 0) {
            done |= 0x1;
        }
        if ((mask & LEARN) != 0) {
            done |= 0x2;
        }
        if ((mask & REVISE) != 0) {
            done |= 0x4;
        }
        if ((mask & GITHUB) != 0) {
            done |= 0x8;
        }
        return done;
    }

    /** 0..100, how much of today's mission is done. */
    int todayPercent(String day) {
        int mask = todayMask(day);
        int done = 0;
        for (int bit = 0; bit < 4; bit++) {
            if ((mask & (1 << bit)) != 0) {
                done++;
            }
        }
        return done * 25;
    }
}
