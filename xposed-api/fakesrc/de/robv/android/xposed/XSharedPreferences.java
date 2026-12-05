package de.robv.android.xposed; public class XSharedPreferences implements android.content.SharedPreferences {
 public XSharedPreferences(String f) { } public XSharedPreferences(String p, String f) { } public XSharedPreferences(java.io.File f) { } public void reload() { }
 public java.util.Map<String, ?> getAll() { return null; } public String getString(String k, String d) { return d; }
 public java.util.Set<String> getStringSet(String k, java.util.Set<String> d) { return d; }
 public int getInt(String k, int d) { return d; } public long getLong(String k, long d) { return d; }
 public float getFloat(String k, float d) { return d; } public boolean getBoolean(String k, boolean d) { return d; }
 public boolean contains(String k) { return false; } public Editor edit() { return null; }
 public void registerOnSharedPreferenceChangeListener(OnSharedPreferenceChangeListener l) { }
 public void unregisterOnSharedPreferenceChangeListener(OnSharedPreferenceChangeListener l) { }
}