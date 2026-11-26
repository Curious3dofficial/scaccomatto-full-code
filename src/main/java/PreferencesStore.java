import com.scaccomatto.core.SettingsStore;

import java.util.prefs.Preferences;

/** The desktop's settings store: Java's Preferences (on Linux, files under ~/.java). */
final class PreferencesStore implements SettingsStore {
    private final Preferences prefs;

    private PreferencesStore(Preferences prefs) {
        this.prefs = prefs;
    }

    static PreferencesStore of(Preferences prefs) {
        return new PreferencesStore(prefs);
    }

    /** The Preferences underneath (for the code that still works with them directly). */
    Preferences prefs() {
        return prefs;
    }

    @Override public String get(String key, String def) { return prefs.get(key, def); }
    @Override public void put(String key, String value) { prefs.put(key, value); }
    @Override public boolean getBoolean(String key, boolean def) { return prefs.getBoolean(key, def); }
    @Override public void putBoolean(String key, boolean value) { prefs.putBoolean(key, value); }
    @Override public int getInt(String key, int def) { return prefs.getInt(key, def); }
    @Override public void putInt(String key, int value) { prefs.putInt(key, value); }
    @Override public void remove(String key) { prefs.remove(key); }
    @Override public void clear() throws Exception { prefs.clear(); }
    @Override public void flush() throws Exception { prefs.flush(); }
    @Override public SettingsStore node(String name) { return new PreferencesStore(prefs.node(name)); }
    @Override public boolean nodeExists(String name) throws Exception { return prefs.nodeExists(name); }
}
