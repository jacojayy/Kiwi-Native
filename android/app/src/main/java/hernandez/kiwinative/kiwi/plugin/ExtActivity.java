package hernandez.kiwinative.kiwi.plugin;

import android.app.Activity;
import android.os.Bundle;
import android.os.Process;
import android.content.ClipData;
import android.content.ContentValues;
import android.content.Intent;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;
import android.view.PixelCopy;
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
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.Toast;

import java.io.File;

import hernandez.kiwinative.kiwi.memsearch.MemSearchCard;
import hernandez.kiwinative.kiwi.memsearch.MemSearchTab;

/**
 * A title that runs on the add-on, in a process of its own (android:process=":ext"): a full-screen surface handed to the add-on's library (ExtNative) with the
 * keys, sticks and touches the phone delivers. The library is loaded here only, from files/plugins/. The process ends with the activity, so the next title starts
 * from a clean one. The title's saves go to the folder the launcher passes (the one its Saves page shows). Over the title: the in-game panel (CorePanel: Back, a swipe in from
 * the left edge or the controller's Home button opens it) and the fps counter (CoreHud).
 */
public final class ExtActivity extends Activity implements SurfaceHolder.Callback {
    static final String TITLE = "title_id", NAME = "name", GAME = "game", SAVE = "save", SETTINGS = "settings", DRIVER = "driver";
    private static final int[] AXES = {MotionEvent.AXIS_X, MotionEvent.AXIS_Y, MotionEvent.AXIS_Z, MotionEvent.AXIS_RZ, MotionEvent.AXIS_HAT_X, MotionEvent.AXIS_HAT_Y,
            MotionEvent.AXIS_LTRIGGER, MotionEvent.AXIS_RTRIGGER, MotionEvent.AXIS_BRAKE, MotionEvent.AXIS_GAS};

    private boolean booted;
    private boolean surfaceUp;
    private int width, height;
    private SurfaceView view;
    private FrameLayout root;   // the surface, and over it the fps counter, the panel and Memory search's card
    private CorePanel panel;
    private CoreHud hud;
    private CoreControls controls;
    private boolean userPaused;   // the panel's Pause: the title stays paused through a return from the background
    private boolean perfOk = true;
    private final Handler ui = new Handler(Looper.getMainLooper());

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
            addPanel(getIntent().getStringExtra(TITLE));
        }
    }

    /**
     * The panel over the title (CorePanel) with the fps counter under it. The panel has Memory search when the library has it and the player has not hidden the in-game tabs
     * (the launcher's own panel is not in this process), and Quick save and Quick load when the library has them. The frame rate is read once a second (ExtNative.perfStats)
     */
    private void addPanel(String title) {
        boolean quick;
        try { quick = ExtNative.quickSlots() >= 0; } catch (UnsatisfiedLinkError e) { quick = false; }   // a library from before them
        boolean search = !(title == null || !MemSearchTab.allowed(this, title) || !CoreMemSearch.here());
        float dp = getResources().getDisplayMetrics().density;
        hud = new CoreHud(this);
        String[] driver = getIntent().getStringArrayExtra(DRIVER);
        if (driver != null && driver.length == 3 && driver[2] != null) hud.driver(driver[2].replaceAll("(?i)\\.so$", "").replaceAll("^lib", ""));
        root.addView(hud, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        hud.redraw();
        controls = new CoreControls(this);   // under the panel and its edge strip, over the picture
        root.addView(controls, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        controls.refresh();
        panel = new CorePanel(this, title, getIntent().getStringExtra(NAME), quick, search, new CorePanel.Host() {
            @Override public boolean togglePause() {
                userPaused = !userPaused;
                if (booted) { if (userPaused) ExtNative.pause(); else ExtNative.resume(); }
                return userPaused;
            }
            @Override public void screenshot() { takeScreenshot(); }
            @Override public void quickSave() { runState(true); }
            @Override public void quickLoad() { runState(false); }
            @Override public void search() { toggleSearch(); }
            @Override public void shareLog() { shareNewestLog(); }
            @Override public void stop() { finish(); }
            @Override public void hudChanged() { hud.redraw(); }
            @Override public void controlsChanged() { controls.refresh(); }
        });
        panel.onOpen = () -> controls.releaseAll();
        controls.openSettings = () -> panel.showControls();
        root.addView(panel, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        root.addView(panel.edge(), new FrameLayout.LayoutParams(Math.round(20 * dp), Math.round(140 * dp), Gravity.START | Gravity.CENTER_VERTICAL));
        ui.postDelayed(perf, 1000);
    }

    private void toggleSearch() { MemSearchCard.toggle(this, root, new CoreMemSearch()); }

    /** Once a second: the game's frame rate to the counter and the panel (nothing is read while the counter is off and the panel is closed) */
    private final Runnable perf = new Runnable() {
        @Override public void run() {
            if (controls != null) controls.refresh();   // a controller connected or taken away
            if (booted && perfOk) {
                try {
                    double[] r = ExtNative.perfStats();
                    double fps = r != null && r.length >= 2 ? r[1] : 0;
                    hud.update(fps);
                    panel.stats(fps);
                } catch (UnsatisfiedLinkError e) {
                    perfOk = false;   // a library from before it: no frame rate, the rest of the panel works
                    android.util.Log.w("nxnative", "game components: no performance call in this library: " + e);
                    hud.update(0);
                }
            }
            ui.postDelayed(this, 1000);
        }
    };

    /** The title's picture (the surface alone, without the panel) into Pictures/Kiwi */
    private void takeScreenshot() {
        if (!booted || view.getWidth() <= 0 || view.getHeight() <= 0) return;
        final Bitmap bmp = Bitmap.createBitmap(view.getWidth(), view.getHeight(), Bitmap.Config.ARGB_8888);
        final String title = String.valueOf(getIntent().getStringExtra(TITLE));
        ui.postDelayed(() -> PixelCopy.request(view, bmp, result -> {   // after the panel's slide out
            if (result != PixelCopy.SUCCESS) { Toast.makeText(this, "Could not take the screenshot", Toast.LENGTH_SHORT).show(); return; }
            Thread t = new Thread(() -> {
                boolean ok = false;
                ContentValues v = new ContentValues();
                v.put(MediaStore.Images.Media.DISPLAY_NAME, title + "-" + new java.text.SimpleDateFormat("yyyyMMdd-HHmmss", java.util.Locale.US).format(new java.util.Date()) + ".png");
                v.put(MediaStore.Images.Media.MIME_TYPE, "image/png");
                v.put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/Kiwi");
                Uri uri = getContentResolver().insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, v);
                if (uri != null) {
                    try (java.io.OutputStream o = getContentResolver().openOutputStream(uri)) {
                        ok = o != null && bmp.compress(Bitmap.CompressFormat.PNG, 100, o);
                    } catch (java.io.IOException e) {
                        android.util.Log.w("nxnative", "game components: screenshot: " + e);
                    }
                }
                final boolean saved = ok;
                runOnUiThread(() -> Toast.makeText(this, saved ? "Screenshot saved to Pictures/Kiwi" : "Could not save the screenshot", Toast.LENGTH_SHORT).show());
            }, "ext-screenshot");
            t.setDaemon(true);
            t.start();
        }, ui), 300);
    }

    /** The newest log of this title through the app's log provider (the one Share log of the launcher's menus uses) */
    private void shareNewestLog() {
        String id = String.valueOf(getIntent().getStringExtra(TITLE)).toUpperCase(java.util.Locale.ROOT) + "-";
        File ext = getExternalFilesDir(null);
        File[] l = ext == null ? null : new File(ext, "logs").listFiles((d, n) -> n.endsWith(".log") && n.toUpperCase(java.util.Locale.ROOT).startsWith(id));
        if (l == null || l.length == 0) { Toast.makeText(this, "No log of this game yet.", Toast.LENGTH_LONG).show(); return; }
        File best = l[0];
        for (File f : l) if (f.lastModified() > best.lastModified()) best = f;
        Uri uri = Uri.parse("content://" + getPackageName() + ".logs/" + Uri.encode(best.getName()));
        Intent send = new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_STREAM, uri).putExtra(Intent.EXTRA_SUBJECT, "nxnative log " + best.getName());
        send.setClipData(ClipData.newRawUri(best.getName(), uri));
        send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        startActivity(Intent.createChooser(send, "Share " + best.getName()));
    }

    private boolean stateBusy;   // a save or a load is running: another tap waits for it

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

    @Override protected void onResume() { super.onResume(); hideBars(); if (booted && !userPaused) ExtNative.resume(); }

    @Override protected void onDestroy() {
        super.onDestroy();
        ui.removeCallbacks(perf);
        if (booted) { booted = false; ExtNative.shutdown(); }
        Process.killProcess(Process.myPid());   // this process holds only this title: the next one starts from a clean one
    }

    @Override public boolean dispatchKeyEvent(KeyEvent e) {
        int action = e.getAction();
        if (e.getKeyCode() == KeyEvent.KEYCODE_BACK) {   // Back never leaves the title: it closes the panel, or opens it (Stop in the panel is the way out)
            if (action == KeyEvent.ACTION_UP && panel != null && !MemSearchCard.shown(root)) panel.back();
            else if (action == KeyEvent.ACTION_UP && MemSearchCard.shown(root)) MemSearchCard.hide(root);
            return true;
        }
        if (panel != null && e.getKeyCode() == KeyEvent.KEYCODE_BUTTON_MODE) {   // the controller's Home button
            if (action == KeyEvent.ACTION_DOWN && e.getRepeatCount() == 0) panel.toggle();
            return true;
        }
        if (panel != null && panel.isOpen()) {   // the panel has the controller: D-pad moves, A presses, B goes back; the title gets nothing
            int k = e.getKeyCode();
            if (k == KeyEvent.KEYCODE_BUTTON_B) { if (action == KeyEvent.ACTION_UP) panel.back(); return true; }
            if (k == KeyEvent.KEYCODE_BUTTON_A) return super.dispatchKeyEvent(new KeyEvent(e.getDownTime(), e.getEventTime(), action, KeyEvent.KEYCODE_DPAD_CENTER, e.getRepeatCount()));
            return super.dispatchKeyEvent(e);
        }
        if (getCurrentFocus() instanceof EditText) return super.dispatchKeyEvent(e);   // typing in Memory search's card: its keys (Delete, Enter) are the field's, not the title's
        if (!booted || (action != KeyEvent.ACTION_DOWN && action != KeyEvent.ACTION_UP)) return super.dispatchKeyEvent(e);
        if (action == KeyEvent.ACTION_DOWN && e.getRepeatCount() > 0) return true;
        ExtNative.input(ExtNative.KEY, e.getDeviceId(), e.getKeyCode(), action == KeyEvent.ACTION_DOWN ? 1 : 0, 0f, 0f);
        return true;
    }

    @Override public boolean dispatchGenericMotionEvent(MotionEvent e) {
        if (panel != null && panel.isOpen()) return super.dispatchGenericMotionEvent(e);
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
