package hernandez.kiwinative.kiwi.plugin;

/** What a Kiwi Core setting is when nobody changed it, in words ("On", "Cubeb", "100 %"): from the catalog's table of the library's own defaults; null when not known */
public final class CoreDefaults {
    private CoreDefaults() {}

    public static String words(CoreSettingsCatalog.Item i) {
        String v = CoreSettingsCatalog.defaultOf(i.key);
        return v == null || !CoreSettings.valid(i, v) ? null : CoreSettings.words(i, v);
    }
}
