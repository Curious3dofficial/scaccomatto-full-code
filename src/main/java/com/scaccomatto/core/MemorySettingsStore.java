package com.scaccomatto.core;

import java.util.HashMap;
import java.util.Map;

/** Settings kept in memory only (for tests, or a first run before anything is saved). */
public final class MemorySettingsStore implements SettingsStore {
    private final Map<String, String> values = new HashMap<>();
    private final Map<String, MemorySettingsStore> nodes = new HashMap<>();

    @Override public synchronized String get(String key, String def) { return values.getOrDefault(key, def); }
    @Override public synchronized void put(String key, String value) { values.put(key, value); }

    @Override
    public synchronized boolean getBoolean(String key, boolean def) {
        String v = values.get(key);
        if ("true".equalsIgnoreCase(v)) return true;
        if ("false".equalsIgnoreCase(v)) return false;
        return def;
    }

    @Override public synchronized void putBoolean(String key, boolean value) { values.put(key, String.valueOf(value)); }

    @Override
    public synchronized int getInt(String key, int def) {
        try {
            String v = values.get(key);
            return v == null ? def : Integer.parseInt(v);
        } catch (NumberFormatException e) {
            return def;
        }
    }

    @Override public synchronized void putInt(String key, int value) { values.put(key, String.valueOf(value)); }
    @Override public synchronized void remove(String key) { values.remove(key); }
    @Override public synchronized void clear() { values.clear(); }
    @Override public void flush() { }
    @Override public synchronized SettingsStore node(String name) { return nodes.computeIfAbsent(name, n -> new MemorySettingsStore()); }
    @Override public synchronized boolean nodeExists(String name) { return nodes.containsKey(name); }
}
