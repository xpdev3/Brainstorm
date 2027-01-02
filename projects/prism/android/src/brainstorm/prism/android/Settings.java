package brainstorm.prism.android;

import android.content.Context;

/**
 * The one thing the app remembers: which of the five palettes the widgets wear.
 *
 * <p>It is a single global choice rather than a per-widget one on purpose — two Prism cards on the
 * same home screen in different skins looks like a bug, and one preference keeps the provider's
 * update path free of per-widget state.</p>
 */
final class Settings {

    private static final String FILE = "prism";
    private static final String KEY_PRESET = "preset";
    private static final String FALLBACK = "midnight";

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
}
