package brainstorm.prism.android;

import android.content.Context;

/**
 * The one thing the app remembers: which of the five palettes the widgets wear.
 *
 * <p>The palette is a single global choice rather than a per-widget one on purpose — two Prism cards
 * on the same home screen in different skins looks like a bug, and one preference keeps the
 * provider's update path free of per-widget state.</p>
 *
 * <p>What *is* per widget is <em>which card it is</em>: clock, year, the week, or today. It is
 * stored as `id=kind` pairs because a launcher may host several of each, and because the choice has
 * to survive a reboot without the configure screen ever running again.</p>
 */
final class Settings {

    private static final String FILE = "prism";
    private static final String KEY_PRESET = "preset";
    private static final String KEY_KINDS = "kinds";
    private static final String FALLBACK = "midnight";

    /** The four cards a Prism widget can be. */
    static final int CLOCK = 0;
    static final int YEAR = 1;
    static final int WEEK = 2;
    static final int TODAY = 3;

    private Settings() {
    }

    static String preset(Context context) {
        String name = context.getSharedPreferences(FILE, Context.MODE_PRIVATE)
                .getString(KEY_PRESET, FALLBACK);
        return name == null ? FALLBACK : name;
    }

    static void setPreset(Context context, String name) {
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE)
                .edit().putString(KEY_PRESET, name).apply();
    }

    /** The card this widget id was configured as, or {@code fallback} if it never was. */
    static int kind(Context context, int id, int fallback) {
        String stored = kinds(context).get(String.valueOf(id));
        if (stored == null) {
            return fallback;
        }
        try {
            return Integer.parseInt(stored);
        } catch (NumberFormatException broken) {
            return fallback;
        }
    }

    static void setKind(Context context, int id, int kind) {
        java.util.HashMap<String, String> map = kinds(context);
        map.put(String.valueOf(id), String.valueOf(kind));
        writeKinds(context, map);
    }

    /** A widget id is gone: drop its row so the preference cannot grow forever. */
    static void forgetKind(Context context, int id) {
        java.util.HashMap<String, String> map = kinds(context);
        if (map.remove(String.valueOf(id)) != null) {
            writeKinds(context, map);
        }
    }

    private static java.util.HashMap<String, String> kinds(Context context) {
        String raw = context.getSharedPreferences(FILE, Context.MODE_PRIVATE)
                .getString(KEY_KINDS, "");
        java.util.HashMap<String, String> map = new java.util.HashMap<String, String>();
        if (raw == null || raw.isEmpty()) {
            return map;
        }
        for (String pair : raw.split(";")) {
            int equals = pair.indexOf('=');
            if (equals > 0) {
                map.put(pair.substring(0, equals), pair.substring(equals + 1));
            }
        }
        return map;
    }

    private static void writeKinds(Context context, java.util.HashMap<String, String> map) {
        StringBuilder out = new StringBuilder();
        for (String key : map.keySet()) {
            if (out.length() > 0) {
                out.append(';');
            }
            out.append(key).append('=').append(map.get(key));
        }
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE)
                .edit().putString(KEY_KINDS, out.toString()).apply();
    }
}
