package hernandez.kiwinative.kiwi.plugin;

import android.content.Context;
import android.content.SharedPreferences;

/**
 * What the player set in Settings › Kiwi Core, kept apart from every other setting of the app: only the settings that were changed are stored, so one nobody
 * touched stays at the library's own default (which the library knows, not the launcher: the library is never loaded into this process). {@link #lines} is what a
 * start hands the library (ExtLaunch → ExtActivity → ExtNative.applySettings).
 */
public final class CoreSettings {
    private CoreSettings() {}

    private static final String PREFS = "core_settings";

    private static SharedPreferences prefs(Context c) { return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE); }

    /** The value stored for a setting, null when it is at the library's default */
    public static String get(Context c, String key) { return prefs(c).getString(key, null); }

    /** Stores a value, or puts the setting back to the default (null) */
    public static void set(Context c, String key, String value) {
        SharedPreferences.Editor e = prefs(c).edit();
        if (value == null) e.remove(key); else e.putString(key, value);
        e.commit();
    }

    public static void resetAll(Context c) { prefs(c).edit().clear().commit(); }

    /** How many settings of a section (null: all) are changed */
    public static int changed(Context c, String section) {
        int n = 0;
        for (CoreSettingsCatalog.Item i : CoreSettingsCatalog.ITEMS) if ((section == null || i.section.equals(section)) && valid(i, get(c, i.key))) n++;
        return n;
    }

    /** The words for a stored value of an item: its choice's label, On / Off, the number with its units, the text; "Default" for none */
    public static String words(CoreSettingsCatalog.Item i, String value) {
        if (!valid(i, value)) return "Default";
        switch (i.kind) {
            case CoreSettingsCatalog.SWITCH: return value.equals("true") ? "On" : "Off";
            case CoreSettingsCatalog.CHOICE:
                for (int k = 0; k < i.values.length; k++) if (i.values[k].equals(value)) return i.labels[k];
                return value;
            case CoreSettingsCatalog.NUMBER: return value + (i.units.isEmpty() ? "" : " " + i.units);
            default: return value;
        }
    }

    /** Whether a stored value is one this item takes (a value from an older list is ignored, not sent) */
    public static boolean valid(CoreSettingsCatalog.Item i, String value) {
        if (value == null) return false;
        switch (i.kind) {
            case CoreSettingsCatalog.SWITCH: return value.equals("true") || value.equals("false");
            case CoreSettingsCatalog.CHOICE:
                for (String v : i.values) if (v.equals(value)) return true;
                return false;
            case CoreSettingsCatalog.NUMBER:
                try { int n = Integer.parseInt(value); return n >= i.min && n <= i.max; } catch (NumberFormatException e) { return false; }
            default: return !value.isEmpty() && value.indexOf('\n') < 0 && value.indexOf('\r') < 0;
        }
    }

    /** The lines "key=value" of every setting that is changed, for the library; empty when none is */
    public static String lines(Context c) {
        StringBuilder s = new StringBuilder();
        for (CoreSettingsCatalog.Item i : CoreSettingsCatalog.ITEMS) {
            String v = get(c, i.key);
            if (valid(i, v)) s.append(i.key).append('=').append(v).append('\n');
        }
        return s.toString();
    }

    /** The row's line in Settings: how many are changed */
    public static String summary(Context c) {
        int n = changed(c, null);
        return n == 0 ? "Every setting at its default" : n + (n == 1 ? " setting changed" : " settings changed");
    }
}
