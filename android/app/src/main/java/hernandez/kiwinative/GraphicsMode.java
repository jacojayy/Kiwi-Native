package hernandez.kiwinative;

import android.content.Context;

/**
 * Settings › Mode: Speed, Normal or Quality, the picture settings every game starts with, set in one tap: the resolution scale, the upscaler and dynamic resolution. Normal puts all
 * three back to their defaults. Each can still be changed on its own (a game's own settings come first), and the row says which mode the three match now, or Custom.
 */
final class GraphicsMode {
    private GraphicsMode() {}

    static final String[] NAMES = {"Speed", "Normal", "Quality"};
    static final String[] WORDS = {"Lighter: a smaller picture, the fastest upscaler, dynamic resolution on", "The app's own settings",
            "Sharper: a larger picture, dynamic resolution off"};
    static final int SPEED = 0, NORMAL = 1, QUALITY = 2;
    private static final int[] RES = {3, ResScale.ONE, 6};   // in quarters: 0.75x, 1x, 1.5x
    private static final int[] UPSCALER = {1, GameUpscaler.MODE_DEFAULT, GameUpscaler.MODE_DEFAULT};   // bilinear, then the default (SGSR 1)
    private static final int[] DRS = {3, Prefs.DRS_DEFAULT, 0};   // 60-100 %, the default, off

    static void apply(Context c, int mode) {
        ResScale.global(c, RES[mode]);   // 1x removes the key
        if (mode == NORMAL) Prefs.of(c).edit().remove("ndsr_choice2").remove("drs2").commit();
        else {
            GameUpscaler.modeDefault(c, UPSCALER[mode]);
            Prefs.drsDefault(c, DRS[mode]);
        }
    }

    /** The mode the three settings match now, -1 for something set by hand */
    static int current(Context c) {
        for (int m = SPEED; m <= QUALITY; m++)
            if (ResScale.global(c) == RES[m] && GameUpscaler.mode(c) == UPSCALER[m] && Prefs.drs(c) == DRS[m]) return m;
        return -1;
    }

    static String label(Context c) { int m = current(c); return m < 0 ? "Custom" : NAMES[m]; }

    static void choose(MainActivity a, Runnable done) {
        String[] labels = new String[3];
        for (int k = 0; k < 3; k++) labels[k] = NAMES[k] + ": " + WORDS[k];
        new PadFocus.Builder(a).setTitle("Mode")
                .setSingleChoiceItems(labels, current(a), (d, w) -> { apply(a, w); d.dismiss(); done.run(); })
                .setNegativeButton("Cancel", null).show();
    }
}
