package hernandez.kiwinative.kiwi.plugin;

/**
 * Which path starts a title: decided once per title, before it starts, never during a session (the two paths draw differently). There is no choice to make: a
 * title the primary path has a profile for runs there, any other runs on the add-on, and when the add-on is not there yet it is set up first.
 */
public final class PluginRoute {
    private PluginRoute() {}

    public enum Outcome { RUN_PRIMARY, RUN_EXTENDED, INSTALL_FIRST }

    public static Outcome decide(boolean primarySupportsTitle, boolean addonInstalled) {
        if (primarySupportsTitle) return Outcome.RUN_PRIMARY;
        return addonInstalled ? Outcome.RUN_EXTENDED : Outcome.INSTALL_FIRST;
    }
}
