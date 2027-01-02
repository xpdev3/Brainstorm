package android.content;

import java.util.HashMap;
import java.util.Map;

/** Test double: string key/value, same shape the real one has. */
public class SharedPreferences {
    private final Map<String, String> map = new HashMap<String, String>();

    public String getString(String key, String fallback) {
        String value = map.get(key);
        return value == null ? fallback : value;
    }

    public Editor edit() {
        return new Editor(this);
    }

    public static class Editor {
        private final SharedPreferences target;

        Editor(SharedPreferences target) {
            this.target = target;
        }

        public Editor putString(String key, String value) {
            target.map.put(key, value);
            return this;
        }

        public void apply() {
        }
    }
}
