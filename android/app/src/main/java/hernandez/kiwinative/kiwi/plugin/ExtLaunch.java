package hernandez.kiwinative.kiwi.plugin;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.view.Gravity;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import java.io.File;
import java.lang.ref.WeakReference;

/**
 * The launcher's side of the add-on: the first start sets the components up (a dialog with the progress, only while there is something to download), and a
 * title the primary path has no profile for starts in ExtActivity. When the components are not there yet at Play, they are set up first (on any network: the player
 * asked for the game) and the title starts when they are.
 */
public final class ExtLaunch {
    private ExtLaunch() {}

    /** Whether this build has the add-on at all; false: a title without a profile is refused as before */
    public static boolean enabled() { return ExtInstaller.configured(); }

    /** The card's name for a title the primary path has no name for: the game's file or folder name without its extension, else the title ID */
    public static String nameFor(File game, String titleId) {
        String n = game.getName();
        int dot = n.lastIndexOf('.');
        if (dot > 0) n = n.substring(0, dot);
        return n.isEmpty() ? titleId : n;
    }

    /** Called when the launcher opens: sets the components up on the first start and checks for a newer bundle on the later ones */
    public static void onStart(Activity a) {
        if (!enabled()) return;
        ExtInstaller.ensure(a, false, ExtInstaller.installed(a) ? null : new Setup(a, null));
    }

    /** Starts a title that runs on the add-on (driver: GpuDriver.forCore, the GPU driver of Settings; null for the phone's own), setting the components up first when they are not installed */
    public static void start(Activity a, String titleId, String name, String gameDir, String saveDir, String[] driver) {
        Runnable go = () -> a.startActivity(new Intent(a, ExtActivity.class).putExtra(ExtActivity.TITLE, titleId).putExtra(ExtActivity.NAME, name)
                .putExtra(ExtActivity.GAME, gameDir).putExtra(ExtActivity.SAVE, saveDir)
                .putExtra(ExtActivity.SETTINGS, CoreSettings.lines(a)).putExtra(ExtActivity.DRIVER, driver));   // Settings › Kiwi Core, as the player set it now
        // The player asked for this game, so the components are as current as the release index says, on mobile data too (the index is asked at most every 3 hours and a
        // run with nothing newer downloads nothing): a phone with no Wi-Fi would otherwise keep the first version it got, whatever was fixed since
        ExtInstaller.ensure(a, true, new Setup(a, go));
    }

    /** The progress dialog of a set-up, made when the first number arrives so a run with nothing to download shows nothing */
    private static final class Setup implements ExtInstaller.Listener {
        private final WeakReference<Activity> ref;
        private final Runnable after;
        private AlertDialog dialog;
        private TextView text;
        private ProgressBar bar;
        private boolean retried;

        Setup(Activity a, Runnable after) { ref = new WeakReference<>(a); this.after = after; }

        private Activity live() {
            Activity a = ref.get();
            return a == null || a.isFinishing() || a.isDestroyed() ? null : a;
        }

        @Override public void progress(String t, int percent) {
            Activity a = live();
            if (a == null) return;
            if (dialog == null) {
                LinearLayout box = new LinearLayout(a);
                box.setOrientation(LinearLayout.VERTICAL);
                int pad = (int) (20 * a.getResources().getDisplayMetrics().density);
                box.setPadding(pad, pad, pad, 0);
                text = new TextView(a);
                text.setGravity(Gravity.START);
                bar = new ProgressBar(a, null, android.R.attr.progressBarStyleHorizontal);
                bar.setMax(100);
                box.addView(text, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
                box.addView(bar, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
                dialog = new AlertDialog.Builder(a).setTitle("Getting ready").setView(box).setCancelable(false)
                        .setNegativeButton(after == null ? "Hide" : "Cancel", null).create();
                dialog.show();
            }
            text.setText(percent >= 0 ? t + " (" + percent + "%)" : t);
            bar.setIndeterminate(percent < 0);
            if (percent >= 0) bar.setProgress(percent);
        }

        @Override public void done(String error) {
            Activity a = live();
            if (dialog != null) { try { dialog.dismiss(); } catch (RuntimeException ignored) { /* its window is gone with the activity */ } dialog = null; }
            if (a == null) return;
            if (error == null && after != null && !ExtInstaller.installed(a) && !retried) {   // the first-start run left a metered network alone; the player asked for the game, so it runs again
                retried = true;
                ExtInstaller.ensure(a, true, this);
                return;
            }
            if (error != null && after != null && ExtInstaller.installed(a)) { after.run(); return; }   // no newer components just now (offline, the index down): the ones installed run the game
            if (error != null) {   // the first-start run with nothing shown yet stays quiet: it tries again at the next start
                if (after != null || text != null) new AlertDialog.Builder(a).setTitle("Getting ready").setMessage(error).setPositiveButton("OK", null).show();
                return;
            }
            if (after != null && ExtInstaller.installed(a)) after.run();
        }
    }
}
