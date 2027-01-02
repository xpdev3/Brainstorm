package android.content;

import java.util.HashMap;
import java.util.Map;

/** Test double: just enough Context to hold a SharedPreferences file in memory. */
public class Context {
    public static final int MODE_PRIVATE = 0;
    private static final Map<String, SharedPreferences> FILES = new HashMap<String, SharedPreferences>();

    public SharedPreferences getSharedPreferences(String name, int mode) {
        SharedPreferences file = FILES.get(name);
        if (file == null) {
            file = new SharedPreferences();
            FILES.put(name, file);
        }
        return file;
    }
}
