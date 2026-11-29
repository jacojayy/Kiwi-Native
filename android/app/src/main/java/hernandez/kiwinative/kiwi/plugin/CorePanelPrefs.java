package hernandez.kiwinative.kiwi.plugin;

import android.content.Context;
import android.content.SharedPreferences;

/**
 * What the player set in Kiwi Core's in-game panel (CorePanel): the overlay (fps counter) and the panel's size. Kept in a file of its own in the add-on's process; every
 * value has a default, so nothing is written until it is changed.
 */
public final class CorePanelPrefs {
    private CorePanelPrefs() {}

    static final String FILE = "core_panel";
    /** The overlay's styles, places and presets, in the order the panel shows them */
    public static final String[] STYLES = {"Table", "Pill", "Classic"};
    public static final String[] PLACES = {"Top left", "Top centre", "Top right", "Bottom left", "Bottom centre", "Bottom right"};
    public static final String[] PRESETS = {"Minimal", "Normal", "Full", "Custom"};
    public static final String[] SIZES = {"Small", "Medium", "Large"};
    /** The overlay's items (key, words). The GPU and CPU lines of Kiwi Native's overlay have no reading in the add-on's library, so they are not here */
    public static final String[][] ITEMS = {
            {"fps", "Frame rate"}, {"graph", "Graph"}, {"throttle", "Throttle"}, {"battery", "Battery"}, {"soc", "SoC temp"}, {"driver", "Driver"}, {"memory", "Memory"}};
    static final String[][] PRESET_ITEMS = {
            {"fps", "graph"},
            {"fps", "graph", "throttle", "soc", "battery", "driver"},
            {"fps", "graph", "throttle", "battery", "soc", "driver", "memory"}};

    private static SharedPreferences p(Context c) { return c.getSharedPreferences(FILE, Context.MODE_PRIVATE); }

    public static boolean overlayOn(Context c) { return p(c).getBoolean("overlay", true); }
    public static void overlayOn(Context c, boolean on) { p(c).edit().putBoolean("overlay", on).apply(); }

    public static int style(Context c) { return clamp(p(c).getInt("style", 0), STYLES.length); }
    public static void style(Context c, int v) { p(c).edit().putInt("style", clamp(v, STYLES.length)).apply(); }

    /** The place: the player's, else the top right for the table and classic blocks and the top centre for the pill */
    public static int place(Context c) { return clamp(p(c).getInt("place", style(c) == 1 ? 1 : 2), PLACES.length); }
    public static void place(Context c, int v) { p(c).edit().putInt("place", clamp(v, PLACES.length)).apply(); }

    /** The preset: Full until the player picked one (every item is on) */
    public static int preset(Context c) { return clamp(p(c).getInt("preset", 2), PRESETS.length); }

    public static boolean item(Context c, String key) { return p(c).getBoolean("item_" + key, true); }

    /** Picks a preset: Minimal, Normal and Full set the items; Custom leaves them as they are */
    public static void preset(Context c, int v) {
        v = clamp(v, PRESETS.length);
        SharedPreferences.Editor e = p(c).edit().putInt("preset", v);
        if (v < PRESET_ITEMS.length) {
            for (String[] i : ITEMS) {
                boolean on = false;
                for (String k : PRESET_ITEMS[v]) on |= k.equals(i[0]);
                e.putBoolean("item_" + i[0], on);
            }
        }
        e.apply();
    }

    /** One item switched by hand: the preset becomes Custom */
    public static void item(Context c, String key, boolean on) { p(c).edit().putBoolean("item_" + key, on).putInt("preset", 3).apply(); }

    /** The overlay's size in percent, 70 to 160 */
    public static int scale(Context c) { return Math.max(70, Math.min(160, p(c).getInt("scale", 100))); }
    public static void scale(Context c, int v) { p(c).edit().putInt("scale", Math.max(70, Math.min(160, v))).apply(); }

    /** The on-screen controls (CoreControls): Auto (shown while no controller is connected), On, Off; and how opaque they are in percent, 10 to 100 */
    public static int controlsMode(Context c) { return clamp(p(c).getInt("controls", CoreControls.AUTO), 3); }
    public static void controlsMode(Context c, int v) { p(c).edit().putInt("controls", clamp(v, 3)).apply(); }
    public static int controlsOpacity(Context c) { return Math.max(10, Math.min(100, p(c).getInt("controls_opacity", 60))); }
    public static void controlsOpacity(Context c, int v) { p(c).edit().putInt("controls_opacity", Math.max(10, Math.min(100, v))).apply(); }
    /** Their size in percent, 60 to 150; vibrate on a press; the show / hide button at the top centre; whether the controls are shown now (that button's choice, kept) */
    public static int controlsScale(Context c) { return Math.max(60, Math.min(150, p(c).getInt("controls_scale", 100))); }
    public static void controlsScale(Context c, int v) { p(c).edit().putInt("controls_scale", Math.max(60, Math.min(150, v))).apply(); }
    public static boolean controlsHaptics(Context c) { return p(c).getBoolean("controls_haptics", true); }
    public static void controlsHaptics(Context c, boolean on) { p(c).edit().putBoolean("controls_haptics", on).apply(); }
    public static boolean controlsButton(Context c) { return p(c).getBoolean("controls_button", true); }
    public static void controlsButton(Context c, boolean on) { p(c).edit().putBoolean("controls_button", on).apply(); }
    public static boolean controlsShown(Context c) { return p(c).getBoolean("controls_shown", true); }
    public static void controlsShown(Context c, boolean on) { p(c).edit().putBoolean("controls_shown", on).apply(); }

    /** The panel's width and text: 0 small, 1 medium, 2 large */
    public static int panelSize(Context c) { return clamp(p(c).getInt("panel_size", 1), SIZES.length); }
    public static void panelSize(Context c, int v) { p(c).edit().putInt("panel_size", clamp(v, SIZES.length)).apply(); }
    public static int panelText(Context c) { return clamp(p(c).getInt("panel_text", 1), SIZES.length); }
    public static void panelText(Context c, int v) { p(c).edit().putInt("panel_text", clamp(v, SIZES.length)).apply(); }

    /** The text scale of a size choice */
    public static float textScale(int size) { return size == 0 ? 0.9f : size == 2 ? 1.15f : 1f; }
    /** The sheet's width in dp of a size choice */
    public static int widthDp(int size) { return size == 0 ? 360 : size == 2 ? 450 : 408; }

    static int clamp(int v, int n) { return Math.max(0, Math.min(n - 1, v)); }
}
