package com.scaccomatto.core;

/**
 * Where settings are kept, as key/value pairs in named groups. The desktop keeps them in
 * Java's Preferences (PreferencesStore); Android or a test can use its own store
 * ({@link MemorySettingsStore}, SharedPreferences...). The methods are named like
 * java.util.prefs.Preferences, so code written against Preferences reads the same.
 */
public interface SettingsStore {
    String get(String key, String def);
    void put(String key, String value);
    boolean getBoolean(String key, boolean def);
    void putBoolean(String key, boolean value);
    int getInt(String key, int def);
    void putInt(String key, int value);
    void remove(String key);
    /** Removes every key in this group (not the groups inside it). */
    void clear() throws Exception;
    /** Makes sure everything is written down. */
    void flush() throws Exception;
    /** A group inside this one, made if it isn't there yet. */
    SettingsStore node(String name);
    boolean nodeExists(String name) throws Exception;
}
