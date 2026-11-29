package hernandez.kiwinative.kiwi.plugin;

import android.app.Activity;
import android.os.Bundle;
import android.os.Process;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.InputDevice;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.SurfaceHolder;
import android.view.SurfaceView;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.Toast;

import java.io.File;

import hernandez.kiwinative.kiwi.ingame.Look;
import hernandez.kiwinative.kiwi.memsearch.MemSearchCard;
import hernandez.kiwinative.kiwi.memsearch.MemSearchTab;

/**
 * A title that runs on the add-on, in a process of its own (android:process=":ext"): a full-screen surface handed to the add-on's library (ExtNative) with the
 * keys, sticks and touches the phone delivers. The library is loaded here only, from files/plugins/. The process ends with the activity, so the next title starts
 * from a clean one. The title's saves go to the folder the launcher passes (the one its Saves page shows).
 */
public final class ExtActivity extends Activity implements SurfaceHolder.Callback {
    static final String TITLE = "title_id", NAME = "name", GAME = "game", SAVE = "save", SETTINGS = "settings", DRIVER = "driver";
    private static final int[] AXES = {MotionEvent.AXIS_X, MotionEvent.AXIS_Y, MotionEvent.AXIS_Z, MotionEvent.AXIS_RZ, MotionEvent.AXIS_HAT_X, MotionEvent.AXIS_HAT_Y,
            MotionEvent.AXIS_LTRIGGER, MotionEvent.AXIS_RTRIGGER, MotionEvent.AXIS_BRAKE, MotionEvent.AXIS_GAS};

    private boolean booted;
    private boolean surfaceUp;
    private int width, height;
    private SurfaceView view;
    private FrameLayout root;   // the surface, and over it Memory search's button and card

    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        view = new SurfaceView(this);
        view.getHolder().addCallback(this);
        root = new FrameLayout(this);
        root.addView(view, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        setContentView(root);
        hideBars();
        startLog(getIntent().getStringExtra(TITLE));
        String error = boot();
        if (error != null) {
            android.util.Log.w("nxnative", "[RED] game components: " + error);
            Toast.makeText(this, error, Toast.LENGTH_LONG).show();
            finish();
        } else {
            addSearchButton(getIntent().getStringExtra(TITLE));
            addStateButtons();
        }
    }

    /**
     * Memory search (kiwi.memsearch): a small button at the top left that opens its card over the title, when the library has it and the player has not hidden the in-game
     * tabs. The launcher's in-game panel is not in this process; this is the way to the same tool. Touches the button does not take go on to the title
     */
    private void addSearchButton(String title) {
        if (title == null || !MemSearchTab.allowed(this, title) || !CoreMemSearch.here()) return;
        float dp = getResources().getDisplayMetrics().density;
        Button b = new Button(this);
        b.setText("Search");
        b.setAllCaps(false);
        b.setTextSize(12);
        b.setTextColor(Look.TEXT);
        b.setMinHeight(0);
        b.setMinimumHeight(0);
        b.setMinWidth(0);
        b.setMinimumWidth(0);
        b.setPadding(Math.round(12 * dp), 0, Math.round(12 * dp), 0);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Look.SHEET);
        bg.setCornerRadius(999);
        bg.setStroke(Math.max(1, Math.round(dp)), 0x33FFFFFF);
        b.setBackground(bg);
        b.setAlpha(0.55f);   // over the picture, quiet
        b.setContentDescription("Memory search");
        b.setOnClickListener(v -> MemSearchCard.toggle(this, root, new CoreMemSearch()));
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, Math.round(32 * dp), Gravity.TOP | Gravity.START);
        lp.setMargins(Math.round(8 * dp), Math.round(8 * dp), 0, 0);
        root.addView(b, lp);
    }

    /** A small quiet pill over the picture, as Memory search's button */
    private Button pill(String text, String description) {
        float dp = getResources().getDisplayMetrics().density;
        Button b = new Button(this);
        b.setText(text);
        b.setAllCaps(false);
        b.setTextSize(12);
        b.setTextColor(Look.TEXT);
        b.setMinHeight(0);
        b.setMinimumHeight(0);
        b.setMinWidth(0);
        b.setMinimumWidth(0);
        b.setPadding(Math.round(12 * dp), 0, Math.round(12 * dp), 0);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Look.SHEET);
        bg.setCornerRadius(999);
        bg.setStroke(Math.max(1, Math.round(dp)), 0x33FFFFFF);
        b.setBackground(bg);
        b.setAlpha(0.55f);
        b.setContentDescription(description);
        return b;
    }

    private boolean stateBusy;   // a save or a load is running: another tap waits for it

    /**
     * Quick save and load: two small buttons at the top right, when the library has them. A save keeps the game as it is now (as many as Settings › Kiwi Core › System › Quick
     * saves to keep says, the oldest dropped) and a load puts the game back to the last one. Both wait for a moment the game can be loaded back from, so they run off the main thread
     */
    private void addStateButtons() {
        try { ExtNative.quickSlots(); } catch (UnsatisfiedLinkError e) { return; }   // a library from before them
        float dp = getResources().getDisplayMetrics().density;
        Button save = pill("Save", "Quick save"), load = pill("Load", "Quick load");
        save.setOnClickListener(v -> runState(true));
        load.setOnClickListener(v -> runState(false));
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, Math.round(32 * dp), Gravity.TOP | Gravity.END);
        lp.setMargins(0, Math.round(8 * dp), Math.round(8 * dp), 0);
        FrameLayout.LayoutParams lp2 = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, Math.round(32 * dp), Gravity.TOP | Gravity.END);
        lp2.setMargins(0, Math.round(8 * dp), Math.round(64 * dp), 0);
        root.addView(save, lp);
        root.addView(load, lp2);
    }

    private void runState(boolean saving) {
        if (stateBusy) return;
        stateBusy = true;
        Toast.makeText(this, saving ? "Saving\u2026" : "Loading\u2026", Toast.LENGTH_SHORT).show();
        Thread t = new Thread(() -> {
            int r = -1;
            try { r = saving ? ExtNative.quickSave() : ExtNative.quickLoad(); }
            catch (UnsatisfiedLinkError e) { android.util.Log.w("nxnative", "game components: no quick state call: " + e); }
            final String say = stateWords(saving, r);
            runOnUiThread(() -> { stateBusy = false; Toast.makeText(this, say, Toast.LENGTH_SHORT).show(); });
        }, "ext-quick-state");
        t.setDaemon(true);
        t.start();
    }

    /** What a save or a load answered, in words (the codes are ExtNative's) */
    static String stateWords(boolean saving, int r) {
        if (saving) {
            switch (r) {
                case 1: return "Saved";
                case 2: return "Not a safe moment to save: try again";
                case 3: return "Not enough storage to save";
                default: return "Could not save";
            }
        }
        switch (r) {
            case 1: return "Loaded";
            case 2: return "Cannot load: something changed since the save";
            case 3: return "Not a safe moment to load: try again";
            case 4: return "The game is still loading: try again";
            case 5: return "Nothing saved yet in this run";
            case 6: return "The game has moved past the save";
            default: return "Nothing to load";
        }
    }

    /**
     * This process' log lines go to <external files>/logs/<title ID>-<time>.log, where the app's Share log finds the newest log of a game: a crash of the library
     * leaves everything it printed up to then (logcat of the app's own process, read here; nothing else can read it on the phone)
     */
    private void startLog(String title) {
        if (title == null || !title.matches("[0-9A-Fa-f]{16}")) return;
        File dir = new File(getExternalFilesDir(null), "logs");
        if (!dir.isDirectory() && !dir.mkdirs()) return;
        File out = new File(dir, title + "-" + new java.text.SimpleDateFormat("yyyyMMdd-HHmmss", java.util.Locale.US).format(new java.util.Date()) + ".log");
        int pid = Process.myPid();
        Thread t = new Thread(() -> {
            java.lang.Process p = null;
            try (java.io.PrintWriter w = new java.io.PrintWriter(new java.io.OutputStreamWriter(new java.io.FileOutputStream(out), java.nio.charset.StandardCharsets.UTF_8), true)) {
                w.println("[ext] game components, process " + pid + ", title " + title);
                p = new ProcessBuilder("logcat", "--pid=" + pid, "-v", "threadtime").redirectErrorStream(true).start();
                try (java.io.BufferedReader r = new java.io.BufferedReader(new java.io.InputStreamReader(p.getInputStream(), java.nio.charset.StandardCharsets.UTF_8))) {
                    for (String line; (line = r.readLine()) != null; ) w.println(line);
                }
            } catch (java.io.IOException e) {
                android.util.Log.w("nxnative", "game components: no log file: " + e);
            } finally {
                if (p != null) p.destroy();
            }
        }, "ext-log");
        t.setDaemon(true);
        t.start();
    }

    /** null when the title started, else a sentence for the player */
    private String boot() {
        PluginStore.Installed i = PluginStore.current(ExtInstaller.root(this));
        if (i == null) return "The game components are not installed yet.";
        String game = getIntent().getStringExtra(GAME), title = getIntent().getStringExtra(TITLE);
        if (game == null || title == null) return "No game was given.";
        if (!PluginStore.verify(i)) {   // the library is not the one that was installed: it is removed, and the next start of the app gets it again
            try { PluginStore.remove(ExtInstaller.root(this)); } catch (java.io.IOException e) { android.util.Log.w("nxnative", "game components: " + e); }
            return "The game components were damaged and will be downloaded again. Open the app on Wi-Fi.";
        }
        try {
            ExtNative.load(i.binary.getPath());
            if (ExtNative.abiVersion() != ExtNative.ABI) return "The game components need an update. Open the app on Wi-Fi to get it.";
            String save = getIntent().getStringExtra(SAVE);
            File saveDir = save == null || save.isEmpty() ? new File(getFilesDir(), "ext-saves/" + title) : new File(save);
            File data = new File(getFilesDir(), "ext-data");
            if (!saveDir.isDirectory() && !saveDir.mkdirs()) return "The save folder cannot be made: " + saveDir;
            if (!data.isDirectory() && !data.mkdirs()) return "The working folder cannot be made.";
            String keyError = shareKeys(data);
            if (keyError != null) return keyError;
            String[] driver = getIntent().getStringArrayExtra(DRIVER);   // the GPU driver of Settings (a custom one such as Turnip); none: the phone's own
            if (driver != null && driver.length == 3) {
                try { ExtNative.setGpuDriver(driver[0], driver[1], driver[2]); }
                catch (UnsatisfiedLinkError e) { android.util.Log.w("nxnative", "game components: no driver call in this library: " + e); }   // a library from before it: the phone's own driver
            }
            String lines = getIntent().getStringExtra(SETTINGS);
            if (lines != null && !lines.isEmpty()) {
                try { ExtNative.applySettings(lines); }
                catch (UnsatisfiedLinkError e) { android.util.Log.w("nxnative", "game components: no settings call in this library: " + e); }   // a library from before it: its own defaults
            }
            booted = ExtNative.boot(game, saveDir.getPath(), data.getPath());
            if (booted && surfaceUp) ExtNative.setSurface(view.getHolder().getSurface(), width, height);
            return booted ? null : "The game could not be started.";
        } catch (UnsatisfiedLinkError e) {
            android.util.Log.w("nxnative", "[RED] game components: " + e);
            return "The game components could not be loaded. Open the app on Wi-Fi to get an update.";
        }
    }

    /** The keys the launcher already holds (files/keys) go into the library's own folder (data/keys), where it reads them; null when they are there */
    private String shareKeys(File data) {
        File[] have = new File(getFilesDir(), "keys").listFiles();
        if (have == null) return null;
        File to = new File(data, "keys");
        if (!to.isDirectory() && !to.mkdirs()) return "The working folder cannot be made.";
        for (File k : have) {
            if (!k.isFile()) continue;
            File dest = new File(to, k.getName());
            if (dest.isFile() && dest.length() == k.length()) continue;
            try {
                java.nio.file.Files.copy(k.toPath(), dest.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            } catch (java.io.IOException e) {
                return "The keys could not be shared with the game components: " + e.getMessage();
            }
        }
        return null;
    }

    private void hideBars() {
        WindowInsetsController c = getWindow().getInsetsController();
        if (c == null) return;
        c.hide(WindowInsets.Type.systemBars());
        c.setSystemBarsBehavior(WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
    }

    @Override public void surfaceCreated(SurfaceHolder h) { /* the size comes with surfaceChanged */ }

    @Override public void surfaceChanged(SurfaceHolder h, int format, int w, int hgt) {
        surfaceUp = true;
        width = w;
        height = hgt;
        if (booted) ExtNative.setSurface(h.getSurface(), w, hgt);
    }

    @Override public void surfaceDestroyed(SurfaceHolder h) {
        surfaceUp = false;
        if (booted) ExtNative.setSurface(null, 0, 0);
    }

    @Override protected void onPause() { super.onPause(); if (booted) ExtNative.pause(); }

    @Override protected void onResume() { super.onResume(); hideBars(); if (booted) ExtNative.resume(); }

    @Override protected void onDestroy() {
        super.onDestroy();
        if (booted) { booted = false; ExtNative.shutdown(); }
        Process.killProcess(Process.myPid());   // this process holds only this title: the next one starts from a clean one
    }

    @Override public boolean dispatchKeyEvent(KeyEvent e) {
        int action = e.getAction();
        if (e.getKeyCode() == KeyEvent.KEYCODE_BACK) {
            if (action == KeyEvent.ACTION_UP) finish();
            return true;
        }
        if (getCurrentFocus() instanceof EditText) return super.dispatchKeyEvent(e);   // typing in Memory search's card: its keys (Delete, Enter) are the field's, not the title's
        if (!booted || (action != KeyEvent.ACTION_DOWN && action != KeyEvent.ACTION_UP)) return super.dispatchKeyEvent(e);
        if (action == KeyEvent.ACTION_DOWN && e.getRepeatCount() > 0) return true;
        ExtNative.input(ExtNative.KEY, e.getDeviceId(), e.getKeyCode(), action == KeyEvent.ACTION_DOWN ? 1 : 0, 0f, 0f);
        return true;
    }

    @Override public boolean dispatchGenericMotionEvent(MotionEvent e) {
        if (booted && e.getAction() == MotionEvent.ACTION_MOVE && (e.getSource() & InputDevice.SOURCE_JOYSTICK) == InputDevice.SOURCE_JOYSTICK) {
            for (int axis : AXES) ExtNative.input(ExtNative.AXIS, e.getDeviceId(), axis, 0, e.getAxisValue(axis), 0f);
            return true;
        }
        return super.dispatchGenericMotionEvent(e);
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        if (!booted) return super.onTouchEvent(e);
        int masked = e.getActionMasked(), idx = e.getActionIndex();
        switch (masked) {
            case MotionEvent.ACTION_DOWN:
            case MotionEvent.ACTION_POINTER_DOWN:
                ExtNative.input(ExtNative.TOUCH, 0, e.getPointerId(idx), 0, e.getX(idx), e.getY(idx));
                return true;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_POINTER_UP:
                ExtNative.input(ExtNative.TOUCH, 0, e.getPointerId(idx), 1, e.getX(idx), e.getY(idx));
                return true;
            case MotionEvent.ACTION_MOVE:
                for (int i = 0; i < e.getPointerCount(); i++) ExtNative.input(ExtNative.TOUCH, 0, e.getPointerId(i), 2, e.getX(i), e.getY(i));
                return true;
            case MotionEvent.ACTION_CANCEL:
                for (int i = 0; i < e.getPointerCount(); i++) ExtNative.input(ExtNative.TOUCH, 0, e.getPointerId(i), 1, e.getX(i), e.getY(i));
                return true;
            default:
                return super.onTouchEvent(e);
        }
    }
}
