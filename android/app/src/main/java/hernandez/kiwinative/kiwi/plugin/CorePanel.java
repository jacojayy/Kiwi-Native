package hernandez.kiwinative.kiwi.plugin;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.InputDevice;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import hernandez.kiwinative.kiwi.KiwiPrefs;
import hernandez.kiwinative.kiwi.ingame.Look;
import hernandez.kiwinative.kiwi.overlay.SocTemp;

/**
 * Kiwi Core's in-game panel: one sheet that slides in from the left edge over the title (the design of "Kiwi in-game panel"). A header (cover, name, session time), the
 * frame rate and temperature with a graph, six tiles for what is pressed most (Resume, Pause, Screenshot, Quick save, Quick load, Stop) and tabs for the rest
 * (Performance, Display, Search, Controls, General). Back, a swipe in from the left edge and the controller's Home button open it; Back closes it, and Stop (asked once,
 * inline) is the way out. Runs in the add-on's process (ExtActivity); its settings are Settings › Kiwi Core's own (CoreSettings, applied at the title's next start) and the
 * overlay's and the panel's (CorePanelPrefs). Colours and motion are kiwi.ingame.Look's.
 */
public final class CorePanel extends FrameLayout {

    /** What the panel asks of the title's screen (ExtActivity) */
    public interface Host {
        /** Pauses or continues the title; returns whether it is paused now */
        boolean togglePause();
        void screenshot();
        void quickSave();
        void quickLoad();
        void search();
        void shareLog();
        void stop();
        /** The overlay's settings changed */
        void hudChanged();
        /** The on-screen controls' mode or opacity changed */
        void controlsChanged();
    }

    private static final String[] TABS = {"Performance", "Display", "Search", "Controls", "General"};
    private static final String[] TAB_ICONS = {"gauge", "display", "search", "controller", "settings"};
    private static final String[] MODE_WORDS = {"Cooler, longer battery", "Balanced", "Sharper, hotter"};
    /** The Graphics settings the Display tab shows as the picture's choices */
    private static final String[] PICTURE_KEYS = {"resolution_setup", "aspect_ratio", "scaling_filter", "anti_aliasing"};
    private static final int KEEP = 60;

    private final Activity act;
    private final Host host;
    private final String titleId, name;
    private final boolean hasQuick, hasSearch;
    private final float dp;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final long openedAt = System.currentTimeMillis();
    private final float[] hist = new float[KEEP];
    private int count;

    private LinearLayout sheet;
    private View scrim;
    private LinearLayout content, tabsRow, tilesBox;
    private ScrollView scroll;
    private TextView fpsText, frameText, lowText, socText, clock, pauseLabel;
    private ImageView cover, pauseIcon;
    private Spark spark;
    private View edge;
    /** Run when the panel opens (the on-screen controls let go of what they hold) */
    public Runnable onOpen;
    private boolean open, paused, pendingStop;
    private int tab;                  // the tab shown
    private String section;           // a Kiwi Core settings section open in Performance, else null
    private float ts;                 // text scale of the panel's choice
    private int sheetWidth;

    private final Runnable tick = new Runnable() {
        @Override public void run() {
            if (!open) return;
            long s = (System.currentTimeMillis() - openedAt) / 1000;
            clock.setText(String.format(Locale.US, "Session %d:%02d:%02d", s / 3600, s / 60 % 60, s % 60));
            ui.postDelayed(this, 1000);
        }
    };

    public CorePanel(Activity a, String titleId, String name, boolean hasQuick, boolean hasSearch, Host host) {
        super(a);
        this.act = a;
        this.host = host;
        this.titleId = titleId == null ? "" : titleId;
        this.name = name == null || name.isEmpty() ? "Game" : name;
        this.hasQuick = hasQuick;
        this.hasSearch = hasSearch;
        this.dp = a.getResources().getDisplayMetrics().density;
        setVisibility(GONE);
        build();
    }

    // ---- open and close ----

    public boolean isOpen() { return open; }

    public void toggle() { if (open) close(); else open(); }

    public void open() {
        if (open) return;
        open = true;
        if (onOpen != null) onOpen.run();
        setVisibility(VISIBLE);
        bringToFront();
        edge.setVisibility(GONE);
        scrim.setAlpha(0);
        scrim.animate().alpha(1).setDuration(Look.OPEN_MS).setInterpolator(Look.OUT).start();
        sheet.setTranslationX(-sheetWidth);
        sheet.animate().translationX(0).setDuration(Look.OPEN_MS).setInterpolator(Look.OUT).withEndAction(() -> { if (tilesBox.getChildCount() > 0) tilesBox.getChildAt(0).requestFocus(); }).start();
        ui.removeCallbacks(tick);
        ui.post(tick);
    }

    public void close() {
        if (!open) return;
        open = false;
        ui.removeCallbacks(tick);
        scrim.animate().alpha(0).setDuration(Look.CLOSE_MS).setInterpolator(Look.IN).start();
        sheet.animate().translationX(-sheetWidth).setDuration(Look.CLOSE_MS).setInterpolator(Look.IN).withEndAction(() -> {
            if (!open) { setVisibility(GONE); edge.setVisibility(VISIBLE); }
        }).start();
    }

    /** Back: a settings section goes back to the list, an open panel closes, a closed one opens. Always true: Back never leaves the title */
    public boolean back() {
        if (open && section != null) { section = null; showTab(tab); return true; }
        toggle();
        return true;
    }

    /** Opens the panel on its Controls tab (a long press on the controls' show / hide button) */
    public void showControls() {
        section = null;
        tab = 3;
        showTab(3);
        open();
    }

    /** A 20 dp strip at the left edge that opens the panel by a swipe in or a tap; add it to the same layout as the panel */
    public View edge() { return edge; }

    // ---- the readings the screen hands over once a second ----

    public void stats(double fps) {
        if (fps > 0) {
            if (count == KEEP) { System.arraycopy(hist, 1, hist, 0, KEEP - 1); count--; }
            hist[count++] = (float) fps;
        }
        if (!open) return;
        fpsText.setText(fps > 0 ? String.valueOf(Math.round(fps)) : "--");
        frameText.setText(fps > 0 ? String.format(Locale.US, "%.1f ms", 1000.0 / fps) : "--");
        float low = 0;
        if (count > 0) { low = hist[0]; for (int i = 1; i < count; i++) low = Math.min(low, hist[i]); }
        lowText.setText(count > 0 ? String.valueOf(Math.round(low)) : "--");
        int t = SocTemp.celsius();
        socText.setText(t == SocTemp.NONE ? "?" : t + " °C");
        spark.set(hist, count);
    }

    // ---- building ----

    private int px(float v) { return Math.round(v * dp); }

    private void build() {
        ts = CorePanelPrefs.textScale(CorePanelPrefs.panelText(act));
        int screen = act.getResources().getDisplayMetrics().widthPixels;
        sheetWidth = Math.round(Math.min(px(CorePanelPrefs.widthDp(CorePanelPrefs.panelSize(act))), screen * 0.52f));
        removeAllViews();

        scrim = new View(act);
        scrim.setBackgroundColor(0x6B000000);
        scrim.setOnClickListener(v -> close());
        addView(scrim, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        LinearLayout shell = new LinearLayout(act);   // [peel | the sheet's column]
        shell.setOrientation(LinearLayout.HORIZONTAL);
        shell.setClickable(true);   // a touch on the sheet is the sheet's, never the scrim's or the title's
        Look.sheetShape(shell, false);
        View peel = new View(act);
        peel.setBackgroundColor(Look.PEEL);
        shell.addView(peel, new LinearLayout.LayoutParams(px(3), ViewGroup.LayoutParams.MATCH_PARENT));
        LinearLayout col = new LinearLayout(act);
        col.setOrientation(LinearLayout.VERTICAL);
        shell.addView(col, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));
        sheet = shell;
        addView(shell, new LayoutParams(sheetWidth, ViewGroup.LayoutParams.MATCH_PARENT, Gravity.START));

        // The header and the tabs stay; the readings, the tiles and the tab's rows scroll together, so a short landscape screen still reaches every row
        col.addView(header());
        col.addView(tabs());
        scroll = new ScrollView(act);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setFillViewport(false);
        LinearLayout page = new LinearLayout(act);
        page.setOrientation(LinearLayout.VERTICAL);
        page.addView(statsCard());
        tilesBox = new LinearLayout(act);
        tilesBox.setOrientation(LinearLayout.VERTICAL);
        tilesBox.setPadding(px(18), 0, px(14), px(8));
        page.addView(tilesBox);
        fillTiles();
        content = new LinearLayout(act);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(px(18), px(2), px(14), px(18));
        page.addView(content, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        scroll.addView(page, new ScrollView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        col.addView(scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        showTab(tab);

        edge = new View(act);
        edge.setContentDescription("Open the panel");
        edge.setFocusable(false);
        float[] downX = {-1};
        edge.setOnTouchListener((v, e) -> {
            int act2 = e.getActionMasked();
            if (act2 == MotionEvent.ACTION_DOWN) downX[0] = e.getRawX();
            else if (act2 == MotionEvent.ACTION_MOVE && downX[0] >= 0 && e.getRawX() - downX[0] > 24 * dp) { downX[0] = -1; open(); }
            else if (act2 == MotionEvent.ACTION_UP) { if (downX[0] >= 0) open(); downX[0] = -1; }
            else if (act2 == MotionEvent.ACTION_CANCEL) downX[0] = -1;
            return true;
        });
        edge.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> v.setSystemGestureExclusionRects(java.util.Collections.singletonList(new android.graphics.Rect(0, 0, r - l, b - t))));
    }

    /** The panel again (its size or its text changed) */
    private void rebuild() {
        boolean was = open;
        ui.removeCallbacks(tick);
        open = false;
        setVisibility(GONE);
        View oldEdge = edge;
        build();
        if (oldEdge != null && oldEdge.getParent() instanceof ViewGroup) {   // the new strip takes the old one's place
            ViewGroup p = (ViewGroup) oldEdge.getParent();
            ViewGroup.LayoutParams lp = oldEdge.getLayoutParams();
            p.removeView(oldEdge);
            p.addView(edge, lp);
        }
        if (was) { setVisibility(VISIBLE); open = true; sheet.setTranslationX(0); scrim.setAlpha(1); edge.setVisibility(GONE); ui.post(tick); }
    }

    private View header() {
        LinearLayout h = new LinearLayout(act);
        h.setOrientation(LinearLayout.HORIZONTAL);
        h.setGravity(Gravity.CENTER_VERTICAL);
        h.setPadding(px(18), px(14), px(14), px(10));
        cover = new ImageView(act);
        cover.setScaleType(ImageView.ScaleType.CENTER_CROP);
        cover.setBackground(round(Look.PEEL, px(13)));
        cover.setOutlineProvider(new ViewOutlineProvider() {
            @Override public void getOutline(View v, Outline o) { o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), px(13)); }
        });
        cover.setClipToOutline(true);
        h.addView(cover, new LinearLayout.LayoutParams(px(52), px(52)));
        final ImageView c = cover;
        final String id = titleId;
        new Thread(() -> {
            File f = new File(KiwiPrefs.iconsDir(act), id + ".png");
            final Bitmap b = f.isFile() ? BitmapFactory.decodeFile(f.getPath()) : null;
            if (b != null) ui.post(() -> c.setImageBitmap(b));
        }, "core-panel-cover").start();

        LinearLayout t = new LinearLayout(act);
        t.setOrientation(LinearLayout.VERTICAL);
        t.setPadding(px(12), 0, px(8), 0);
        TextView n = text(name, 17, Look.TEXT, true);
        n.setSingleLine();
        n.setEllipsize(TextUtils.TruncateAt.END);
        t.addView(n);
        LinearLayout meta = new LinearLayout(act);
        meta.setOrientation(LinearLayout.HORIZONTAL);
        meta.setGravity(Gravity.CENTER_VERTICAL);
        TextView badge = text("KIWI CORE", 10, 0xFF3B3315, true);
        badge.setLetterSpacing(0.06f);
        badge.setPadding(px(8), px(2), px(8), px(2));
        badge.setBackground(round(Look.CORE, 999));
        meta.addView(badge);
        clock = text("Session 0:00:00", 12, Look.QUIET, false);
        clock.setPadding(px(8), 0, 0, 0);
        meta.addView(clock);
        LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        mlp.topMargin = px(3);
        t.addView(meta, mlp);
        h.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView x = text("✕", 16, Look.TEXT, true);
        x.setGravity(Gravity.CENTER);
        press(x, Look.ROW, 20);
        x.setContentDescription("Back to the game");
        x.setOnClickListener(v -> close());
        h.addView(x, new LinearLayout.LayoutParams(px(40), px(40)));
        return h;
    }

    private View statsCard() {
        LinearLayout card = new LinearLayout(act);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(round(Look.ROW, px(14)));
        card.setPadding(px(12), px(9), px(12), px(9));
        LinearLayout top = new LinearLayout(act);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout f = new LinearLayout(act);
        f.setOrientation(LinearLayout.VERTICAL);
        fpsText = text("--", 30, Look.YELLOW, true);
        f.addView(fpsText);
        TextView cap = text("FPS", 10, Look.QUIET, true);
        cap.setLetterSpacing(0.08f);
        f.addView(cap);
        top.addView(f, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        LinearLayout cells = new LinearLayout(act);
        cells.setOrientation(LinearLayout.HORIZONTAL);
        cells.setPadding(px(12), 0, 0, 0);
        frameText = cell(cells, "Frame");
        lowText = cell(cells, "1% low");
        socText = cell(cells, "SoC");
        top.addView(cells, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        card.addView(top);
        spark = new Spark(act);
        LinearLayout.LayoutParams sl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, px(28));
        sl.topMargin = px(6);
        card.addView(spark, sl);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(px(18), 0, px(14), px(10));
        card.setLayoutParams(lp);
        return card;
    }

    private TextView cell(LinearLayout row, String label) {
        LinearLayout c = new LinearLayout(act);
        c.setOrientation(LinearLayout.VERTICAL);
        c.addView(text(label, 11, Look.QUIET, false));
        TextView v = text("--", 13, Look.TEXT, true);
        v.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        c.addView(v);
        row.addView(c, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        return v;
    }

    // ---- the tiles ----

    private void fillTiles() {
        tilesBox.removeAllViews();
        LinearLayout a = tileRow(), b = tileRow();
        a.addView(tile("play", "Resume", true, false, v -> close()));
        View p = tile(paused ? "play" : "pause", paused ? "Continue" : "Pause", false, false, v -> {
            paused = host.togglePause();
            fillTiles();
        });
        a.addView(p);
        a.addView(tile("display", "Screenshot", false, false, v -> { close(); host.screenshot(); }));
        if (hasQuick) {
            b.addView(tile("save_up", "Quick save", false, false, v -> host.quickSave()));
            View load = tile("save_up", "Quick load", false, false, v -> host.quickLoad());
            ((ViewGroup) load).getChildAt(0).setRotation(180);   // the save icon turned: down into the game
            b.addView(load);
        } else {
            b.addView(tile("log", "Share log", false, false, v -> host.shareLog()));
            b.addView(tile("search", "Search", false, false, v -> { if (hasSearch) { close(); host.search(); } else showTab(2); }));
        }
        b.addView(tile("stop", "Stop", false, true, v -> { pendingStop = true; showTab(4); }));
        tilesBox.addView(a);
        tilesBox.addView(b);
    }

    private LinearLayout tileRow() {
        LinearLayout r = new LinearLayout(act);
        r.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = px(8);
        r.setLayoutParams(lp);
        return r;
    }

    private View tile(String icon, String label, boolean main, boolean danger, OnClick click) {
        LinearLayout t = new LinearLayout(act);
        t.setOrientation(LinearLayout.VERTICAL);
        t.setGravity(Gravity.CENTER);
        t.setPadding(px(4), px(9), px(4), px(9));
        int ink = main ? Look.ON_YELLOW : danger ? Look.BAD : Look.TEXT;
        ImageView i = new ImageView(act);
        Drawable d = icon(icon, ink);
        if (d != null) i.setImageDrawable(d);
        t.addView(i, new LinearLayout.LayoutParams(px(22), px(22)));
        TextView l = text(label, 12, ink, true);
        l.setGravity(Gravity.CENTER);
        l.setSingleLine();
        LinearLayout.LayoutParams ll = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ll.topMargin = px(4);
        t.addView(l, ll);
        press(t, main ? Look.YELLOW : Look.ROW, 14);
        t.setMinimumHeight(px(56));
        t.setContentDescription(label);
        t.setOnClickListener(v -> click.run(v));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        lp.setMarginEnd(px(8));
        t.setLayoutParams(lp);
        return t;
    }

    private interface OnClick { void run(View v); }

    // ---- the tabs ----

    private View tabs() {
        HorizontalScrollView h = new HorizontalScrollView(act);
        h.setHorizontalScrollBarEnabled(false);
        tabsRow = new LinearLayout(act);
        tabsRow.setOrientation(LinearLayout.HORIZONTAL);
        tabsRow.setPadding(px(18), px(2), px(14), px(8));
        for (int i = 0; i < TABS.length; i++) {
            final int k = i;
            LinearLayout t = new LinearLayout(act);
            t.setOrientation(LinearLayout.HORIZONTAL);
            t.setGravity(Gravity.CENTER_VERTICAL);
            t.setPadding(px(13), 0, px(13), 0);
            t.setMinimumHeight(px(38));
            ImageView ic = new ImageView(act);
            t.addView(ic, new LinearLayout.LayoutParams(px(17), px(17)));
            TextView l = text(TABS[i], 12.5f, Look.QUIET, true);
            l.setPadding(px(6), 0, 0, 0);
            t.addView(l);
            t.setOnClickListener(v -> { section = null; showTab(k); });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.setMarginEnd(px(6));
            tabsRow.addView(t, lp);
        }
        h.addView(tabsRow);
        return h;
    }

    private void markTabs() {
        for (int i = 0; i < tabsRow.getChildCount(); i++) {
            LinearLayout t = (LinearLayout) tabsRow.getChildAt(i);
            boolean on = i == tab;
            int ink = on ? Color.WHITE : Look.QUIET;
            press(t, on ? Look.FLESH : Look.ROW, 19);
            ((TextView) t.getChildAt(1)).setTextColor(ink);
            Drawable d = icon(TAB_ICONS[i], ink);
            if (d != null) ((ImageView) t.getChildAt(0)).setImageDrawable(d);
            t.setSelected(on);
        }
    }

    private void showTab(int k) {
        tab = k;
        markTabs();
        content.removeAllViews();
        switch (k) {
            case 0: if (section == null) performance(); else sectionPage(section); break;
            case 1: display(); break;
            case 2: search(); break;
            case 3: controls(); break;
            default: general(); break;
        }
        scroll.scrollTo(0, 0);
    }

    // ---- Performance ----

    private void performance() {
        head("Mode");
        int mode = CoreSettings.mode(act);
        LinearLayout row = new LinearLayout(act);
        row.setOrientation(LinearLayout.HORIZONTAL);
        for (int i = 0; i < 3; i++) {
            final int k = i;
            boolean on = mode == i;
            LinearLayout m = new LinearLayout(act);
            m.setOrientation(LinearLayout.VERTICAL);
            m.setGravity(Gravity.CENTER);
            m.setPadding(px(4), px(6), px(4), px(6));
            m.addView(centered(text(CoreSettings.MODE_NAMES[i], 13, on ? Look.ON_YELLOW : Look.TEXT, true)));
            m.addView(centered(text(MODE_WORDS[i], 10.5f, on ? Look.ON_YELLOW : Look.QUIET, false)));
            press(m, on ? Look.YELLOW : Look.CHIP, 12);
            m.setMinimumHeight(px(58));
            m.setOnClickListener(v -> {
                CoreSettings.applyMode(act, k);
                toast(CoreSettings.MODE_NAMES[k] + " applies at the next start");
                showTab(0);
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            if (i < 2) lp.setMarginEnd(px(6));
            row.addView(m, lp);
        }
        content.addView(row, wrap());
        if (mode < 0) note("Custom: some of the five settings a mode sets were changed by hand.");
        note("A mode sets resolution, filter, anti-aliasing, GPU mode and shader build in one tap. It applies at the next start of the game.");

        head("Kiwi Core settings");
        LinearLayout card = card();
        for (String s : CoreSettingsCatalog.SECTIONS) {
            final String sec = s;
            int n = CoreSettings.changed(act, s);
            navRow(card, s, n == 0 ? "Default" : n + " changed", true, v -> { section = sec; showTab(0); });
        }
        note("The same sections as Settings › Kiwi Core. A change here is kept for every Kiwi Core game and applies at the next start.");
    }

    private void sectionPage(String sec) {
        LinearLayout bar = new LinearLayout(act);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        TextView back = text("‹", 24, Look.TEXT, true);
        back.setGravity(Gravity.CENTER);
        press(back, Look.ROW, 19);
        back.setContentDescription("Back");
        back.setOnClickListener(v -> { section = null; showTab(0); });
        bar.addView(back, new LinearLayout.LayoutParams(px(38), px(38)));
        TextView t = text(sec, 16, Look.TEXT, true);
        t.setPadding(px(10), 0, 0, 0);
        bar.addView(t);
        content.addView(bar, wrap());
        String group = null;
        LinearLayout card = null;
        for (CoreSettingsCatalog.Item i : CoreSettingsCatalog.ITEMS) {
            if (!i.section.equals(sec) || i.kind == CoreSettingsCatalog.TEXT) continue;
            if (group == null || !group.equals(i.group)) { group = i.group; head(group); card = card(); }
            settingRow(card, i);
        }
        note("These apply at the next start of the game.");
    }

    private CoreSettingsCatalog.Item find(String key) {
        for (CoreSettingsCatalog.Item i : CoreSettingsCatalog.ITEMS) if (i.key.equals(key)) return i;
        return null;
    }

    /** One Kiwi Core setting as a row: a switch, a choice (its dialog) or a number (a slider); stored as Settings stores it, so a value equal to the default is not kept */
    private void settingRow(LinearLayout card, CoreSettingsCatalog.Item i) {
        String stored = CoreSettings.get(act, i.key), def = CoreSettingsCatalog.defaultOf(i.key);
        String now = CoreSettings.valid(i, stored) ? stored : def;
        switch (i.kind) {
            case CoreSettingsCatalog.SWITCH:
                switchRow(card, i.title, null, "true".equals(now), true, on -> store(i, Boolean.toString(on), def));
                break;
            case CoreSettingsCatalog.CHOICE: {
                String words = now == null ? "Default" : CoreSettings.words(i, now);
                navRow(card, i.title, words, true, v -> {
                    int at = 0;
                    for (int k = 0; k < i.values.length; k++) if (i.values[k].equals(now)) at = k;
                    new AlertDialog.Builder(act).setTitle(i.title).setSingleChoiceItems(i.labels, at, (d, which) -> {
                        store(i, i.values[which], def);
                        d.dismiss();
                        showTab(tab);
                    }).setNegativeButton("Cancel", null).show();
                });
                break;
            }
            case CoreSettingsCatalog.NUMBER: {
                int cur = parse(now, i.min);
                LinearLayout box = stackRow(card);
                TextView label = text(i.title + "  " + cur + (i.units.isEmpty() ? "" : " " + i.units), 13, Look.TEXT, true);
                box.addView(label);
                SeekBar s = seek(i.max - i.min, cur - i.min);
                s.setOnSeekBarChangeListener(new Changed() {
                    @Override public void onProgressChanged(SeekBar b, int p, boolean user) { label.setText(i.title + "  " + (p + i.min) + (i.units.isEmpty() ? "" : " " + i.units)); }
                    @Override public void onStopTrackingTouch(SeekBar b) { store(i, String.valueOf(b.getProgress() + i.min), def); }
                });
                box.addView(s);
                break;
            }
            default: break;
        }
    }

    private void store(CoreSettingsCatalog.Item i, String value, String def) {
        CoreSettings.set(act, i.key, value.equals(def) ? null : value);
        toast("Applies at the next start");
    }

    private static int parse(String s, int fallback) {
        try { return s == null ? fallback : Integer.parseInt(s); } catch (NumberFormatException e) { return fallback; }
    }

    // ---- Display ----

    private void display() {
        head("Picture");
        LinearLayout card = card();
        boolean any = false;
        for (String k : PICTURE_KEYS) {
            CoreSettingsCatalog.Item i = find(k);
            if (i != null) { settingRow(card, i); any = true; }
        }
        if (!any) note("No picture settings in this build.");
        note("The picture's settings apply at the next start of the game.");

        head("Overlay (fps counter)");
        LinearLayout o = card();
        switchRow(o, "Show over the game", null, CorePanelPrefs.overlayOn(act), false, on -> { CorePanelPrefs.overlayOn(act, on); host.hudChanged(); });
        LinearLayout style = stackRow(o);
        style.addView(small("Style"));
        style.addView(chips(CorePanelPrefs.STYLES, CorePanelPrefs.style(act), k -> { CorePanelPrefs.style(act, k); CorePanelPrefs.place(act, k == 1 ? 1 : 2); host.hudChanged(); showTab(1); }));
        LinearLayout place = stackRow(o);
        place.addView(small("Position"));
        place.addView(chips(CorePanelPrefs.PLACES, CorePanelPrefs.place(act), k -> { CorePanelPrefs.place(act, k); host.hudChanged(); showTab(1); }));
        LinearLayout preset = stackRow(o);
        preset.addView(small("Preset"));
        preset.addView(chips(CorePanelPrefs.PRESETS, CorePanelPrefs.preset(act), k -> { CorePanelPrefs.preset(act, k); host.hudChanged(); showTab(1); }));
        LinearLayout items = stackRow(o);
        items.addView(small("Items"));
        Flow flow = new Flow(act, px(6));
        for (String[] it : CorePanelPrefs.ITEMS) {
            final String key = it[0];
            boolean on = CorePanelPrefs.item(act, key);
            TextView c = chip(it[1], on);
            c.setOnClickListener(v -> { CorePanelPrefs.item(act, key, !CorePanelPrefs.item(act, key)); host.hudChanged(); showTab(1); });
            flow.addView(c);
        }
        items.addView(flow);
        LinearLayout size = stackRow(o);
        TextView sl = text("Size  " + CorePanelPrefs.scale(act) + " %", 13, Look.TEXT, true);
        size.addView(sl);
        SeekBar s = seek(9, (CorePanelPrefs.scale(act) - 70) / 10);
        s.setOnSeekBarChangeListener(new Changed() {
            @Override public void onProgressChanged(SeekBar b, int p, boolean user) { sl.setText("Size  " + (70 + p * 10) + " %"); if (user) { CorePanelPrefs.scale(act, 70 + p * 10); host.hudChanged(); } }
        });
        size.addView(s);
        note("GPU and CPU lines are in Kiwi Native's overlay only: the game components do not report them.");
    }

    // ---- Search ----

    private void search() {
        head("Memory search");
        LinearLayout card = card();
        LinearLayout box = stackRow(card);
        box.addView(small("Find a number the game keeps in memory, such as health or coins: type it, change it in the game, and narrow the list by what it did until a few places are left. "
                + "Then set a new value or freeze it so the game cannot change it."));
        TextView openBtn = text(hasSearch ? "Open Memory search" : "Needs an update of the game components", 14, hasSearch ? Look.ON_YELLOW : Look.QUIET, true);
        openBtn.setGravity(Gravity.CENTER);
        press(openBtn, hasSearch ? Look.YELLOW : Look.CHIP, 14);
        if (hasSearch) openBtn.setOnClickListener(v -> { close(); host.search(); });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, px(48));
        lp.topMargin = px(6);
        box.addView(openBtn, lp);
        note("A value changed here is stored when the game saves. Make a quick save first.");
    }

    // ---- Controls ----

    private void controls() {
        head("On-screen controls");
        LinearLayout oc = card();
        LinearLayout mode = stackRow(oc);
        mode.addView(small("Show"));
        mode.addView(chips(CoreControls.modes(), CorePanelPrefs.controlsMode(act), k -> { CorePanelPrefs.controlsMode(act, k); host.controlsChanged(); showTab(3); }));
        LinearLayout op = stackRow(oc);
        TextView ol = text("Opacity  " + CorePanelPrefs.controlsOpacity(act) + " %", 13, Look.TEXT, true);
        op.addView(ol);
        SeekBar os = seek(18, (CorePanelPrefs.controlsOpacity(act) - 10) / 5);
        os.setOnSeekBarChangeListener(new Changed() {
            @Override public void onProgressChanged(SeekBar b, int p, boolean user) { ol.setText("Opacity  " + (10 + p * 5) + " %"); if (user) { CorePanelPrefs.controlsOpacity(act, 10 + p * 5); host.controlsChanged(); } }
        });
        op.addView(os);
        LinearLayout sz = stackRow(oc);
        TextView sl = text("Size  " + CorePanelPrefs.controlsScale(act) + " %", 13, Look.TEXT, true);
        sz.addView(sl);
        SeekBar ss = seek(18, (CorePanelPrefs.controlsScale(act) - 60) / 5);
        ss.setOnSeekBarChangeListener(new Changed() {
            @Override public void onProgressChanged(SeekBar b, int p, boolean user) { sl.setText("Size  " + (60 + p * 5) + " %"); if (user) { CorePanelPrefs.controlsScale(act, 60 + p * 5); host.controlsChanged(); } }
        });
        sz.addView(ss);
        switchRow(oc, "Vibrate on press", null, CorePanelPrefs.controlsHaptics(act), false, on -> CorePanelPrefs.controlsHaptics(act, on));
        switchRow(oc, "Show / hide button (top centre)", null, CorePanelPrefs.controlsButton(act), false, on -> { CorePanelPrefs.controlsButton(act, on); host.controlsChanged(); });
        note("Auto shows them while no controller is connected. A touch outside the buttons goes to the game as its touchscreen.");
        head("Controllers");
        LinearLayout card = card();
        List<String> pads = new ArrayList<>();
        for (int id : InputDevice.getDeviceIds()) {
            InputDevice d = InputDevice.getDevice(id);
            if (d == null || d.isVirtual()) continue;
            int src = d.getSources();
            if ((src & InputDevice.SOURCE_GAMEPAD) == InputDevice.SOURCE_GAMEPAD || (src & InputDevice.SOURCE_JOYSTICK) == InputDevice.SOURCE_JOYSTICK) pads.add(d.getName());
        }
        if (pads.isEmpty()) {
            LinearLayout box = stackRow(card);
            box.addView(small("No controller connected. Connect one by Bluetooth or USB: its buttons and sticks go to the game."));
        } else {
            for (int k = 0; k < pads.size(); k++) navRow(card, "Player " + (k + 1), pads.get(k), false, null);
        }
        head("Panel buttons");
        LinearLayout keys = card();
        navRow(keys, "Open or close the panel", "Home", false, null);
        navRow(keys, "Move and press", "D-pad, A", false, null);
        navRow(keys, "Back to the game", "B", false, null);
        note("With the panel open, the controller moves the panel and the game gets no buttons.");
    }

    // ---- General ----

    private void general() {
        head("Panel");
        LinearLayout card = card();
        LinearLayout size = stackRow(card);
        size.addView(small("Size"));
        size.addView(chips(CorePanelPrefs.SIZES, CorePanelPrefs.panelSize(act), k -> { CorePanelPrefs.panelSize(act, k); rebuild(); }));
        LinearLayout words = stackRow(card);
        words.addView(small("Text"));
        words.addView(chips(CorePanelPrefs.SIZES, CorePanelPrefs.panelText(act), k -> { CorePanelPrefs.panelText(act, k); rebuild(); }));
        head("Game");
        LinearLayout g = card();
        navRow(g, "Share log", "", true, v -> host.shareLog());

        final LinearLayout ask = new LinearLayout(act);
        ask.setOrientation(LinearLayout.VERTICAL);
        ask.setBackground(round(0xFF2A1A14, px(14)));
        ask.setPadding(px(12), px(12), px(12), px(12));
        TextView q = text("Stop the game?", 14, Look.TEXT, true);
        ask.addView(q);
        TextView why = text("The game ends and unsaved progress is lost. The log stays for Share log.", 12.5f, Look.TEXT, false);
        why.setPadding(0, px(4), 0, px(8));
        ask.addView(why);
        LinearLayout btns = new LinearLayout(act);
        btns.setOrientation(LinearLayout.HORIZONTAL);
        final TextView stopRow = text("Stop the game", 14, Look.BAD, true);
        TextView keep = text("Keep playing", 13, Look.TEXT, true), now = text("Stop", 13, 0xFF2A0F06, true);
        for (TextView b : new TextView[] {keep, now}) b.setGravity(Gravity.CENTER);
        press(keep, Look.CHIP, 12);
        press(now, Look.BAD, 12);
        keep.setOnClickListener(v -> { ask.setVisibility(GONE); stopRow.setVisibility(VISIBLE); });
        now.setOnClickListener(v -> host.stop());
        LinearLayout.LayoutParams kb = new LinearLayout.LayoutParams(0, px(42), 1f);
        kb.setMarginEnd(px(8));
        btns.addView(keep, kb);
        btns.addView(now, new LinearLayout.LayoutParams(0, px(42), 1f));
        ask.addView(btns);
        ask.setVisibility(GONE);
        LinearLayout.LayoutParams alp = wrap();
        alp.topMargin = px(14);
        content.addView(ask, alp);

        stopRow.setGravity(Gravity.CENTER);
        press(stopRow, Look.ROW, 14);
        stopRow.setMinimumHeight(px(48));
        stopRow.setOnClickListener(v -> { ask.setVisibility(VISIBLE); stopRow.setVisibility(GONE); scroll.post(() -> scroll.fullScroll(View.FOCUS_DOWN)); });
        LinearLayout.LayoutParams slp = wrap();
        slp.topMargin = px(14);
        content.addView(stopRow, slp);
        if (pendingStop) { pendingStop = false; ask.setVisibility(VISIBLE); stopRow.setVisibility(GONE); scroll.post(() -> scroll.fullScroll(View.FOCUS_DOWN)); }
    }

    // ---- row builders ----

    private LinearLayout.LayoutParams wrap() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = px(8);
        return lp;
    }

    private void head(String s) {
        TextView t = text(s.toUpperCase(Locale.ROOT), 11, Look.TAN, true);
        t.setLetterSpacing(0.09f);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = px(14);
        lp.leftMargin = px(2);
        content.addView(t, lp);
    }

    private void note(String s) {
        TextView t = text(s, 11.5f, Look.QUIET, false);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = px(6);
        lp.leftMargin = px(4);
        content.addView(t, lp);
    }

    private TextView small(String s) { return text(s, 12, Look.QUIET, false); }

    private LinearLayout card() {
        LinearLayout c = new LinearLayout(act);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setBackground(round(Look.ROW, px(14)));
        c.setClipToOutline(true);
        c.setOutlineProvider(new ViewOutlineProvider() {
            @Override public void getOutline(View v, Outline o) { o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), px(14)); }
        });
        LinearLayout.LayoutParams lp = wrap();
        content.addView(c, lp);
        return c;
    }

    private void divide(LinearLayout card) {
        if (card.getChildCount() == 0) return;
        View d = new View(act);
        d.setBackgroundColor(Look.HAIRLINE);
        card.addView(d, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, px(1))));
    }

    private LinearLayout stackRow(LinearLayout card) {
        divide(card);
        LinearLayout r = new LinearLayout(act);
        r.setOrientation(LinearLayout.VERTICAL);
        r.setPadding(px(12), px(10), px(12), px(10));
        card.addView(r, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return r;
    }

    private void navRow(LinearLayout card, String title, String value, boolean chevron, OnClick click) {
        divide(card);
        LinearLayout r = new LinearLayout(act);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding(px(12), 0, px(12), 0);
        r.setMinimumHeight(px(46));
        TextView t = text(title, 13.5f, Look.TEXT, true);
        r.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        if (value != null && !value.isEmpty()) {
            TextView v = text(value, 12.5f, Look.QUIET, true);
            v.setSingleLine();
            v.setEllipsize(TextUtils.TruncateAt.END);
            v.setMaxWidth(px(170));
            r.addView(v);
        }
        if (chevron) { TextView c = text("›", 20, Look.QUIET, true); c.setPadding(px(8), 0, 0, 0); r.addView(c); }
        if (click != null) { press(r, Look.ROW, 0); r.setOnClickListener(v -> click.run(v)); }
        card.addView(r, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    }

    private interface Toggled { void on(boolean checked); }

    private void switchRow(LinearLayout card, String title, String sub, boolean checked, boolean next, Toggled l) {
        divide(card);
        LinearLayout r = new LinearLayout(act);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding(px(12), px(4), px(12), px(4));
        r.setMinimumHeight(px(46));
        LinearLayout t = new LinearLayout(act);
        t.setOrientation(LinearLayout.VERTICAL);
        t.addView(text(title, 13.5f, Look.TEXT, true));
        if (sub != null) t.addView(small(sub));
        r.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        if (next) {
            TextView n = text("NEXT START", 9.5f, 0xFFFFC107, true);
            n.setLetterSpacing(0.06f);
            n.setPadding(px(7), px(1), px(7), px(1));
            GradientDrawable d = round(0, 999);
            d.setStroke(Math.max(1, px(1)), 0x66FFC107);
            n.setBackground(d);
            LinearLayout.LayoutParams nl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            nl.setMarginEnd(px(8));
            r.addView(n, nl);
        }
        Switch s = new Switch(act);
        s.setChecked(checked);
        s.setTrackTintList(new ColorStateList(new int[][] {{android.R.attr.state_checked}, {}}, new int[] {Look.FLESH, Look.CHIP}));
        s.setThumbTintList(new ColorStateList(new int[][] {{android.R.attr.state_checked}, {}}, new int[] {Look.CORE, Look.QUIET}));
        s.setContentDescription(title);
        s.setOnCheckedChangeListener((b, on) -> l.on(on));
        r.addView(s);
        r.setOnClickListener(v -> s.toggle());
        press(r, Look.ROW, 0);
        card.addView(r, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    }

    private interface Picked { void pick(int k); }

    private Flow chips(String[] names, int selected, Picked p) {
        Flow f = new Flow(act, px(6));
        for (int i = 0; i < names.length; i++) {
            final int k = i;
            TextView c = chip(names[i], i == selected);
            c.setOnClickListener(v -> p.pick(k));
            f.addView(c);
        }
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = px(6);
        f.setLayoutParams(lp);
        return f;
    }

    private TextView chip(String s, boolean on) {
        TextView c = text(s, 12, on ? Look.ON_YELLOW : Look.TEXT, true);
        c.setGravity(Gravity.CENTER);
        c.setPadding(px(12), 0, px(12), 0);
        c.setMinimumHeight(px(34));
        press(c, on ? Look.YELLOW : Look.CHIP, 17);
        return c;
    }

    private SeekBar seek(int max, int progress) {
        SeekBar s = new SeekBar(act);
        s.setMax(max);
        s.setProgress(Math.max(0, Math.min(max, progress)));
        s.setProgressTintList(ColorStateList.valueOf(Look.YELLOW));
        s.setThumbTintList(ColorStateList.valueOf(Look.YELLOW));
        s.setProgressBackgroundTintList(ColorStateList.valueOf(Look.CHIP));
        return s;
    }

    private abstract static class Changed implements SeekBar.OnSeekBarChangeListener {
        @Override public void onProgressChanged(SeekBar b, int p, boolean user) {}
        @Override public void onStartTrackingTouch(SeekBar b) {}
        @Override public void onStopTrackingTouch(SeekBar b) {}
    }

    private TextView centered(TextView t) { t.setGravity(Gravity.CENTER); return t; }

    private TextView text(String s, float sp, int color, boolean bold) {
        TextView t = new TextView(act);
        t.setText(s);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp * ts);
        t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }

    private GradientDrawable round(int fill, float radiusPx) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(fill);
        d.setCornerRadius(radiusPx);
        return d;
    }

    /** A button's ground: the fill, and the controller's yellow ring while it has the focus; radius in dp (0: square) */
    private void press(View v, int fill, float radiusDp) {
        StateListDrawable s = new StateListDrawable();
        s.addState(new int[] {android.R.attr.state_focused}, Look.focus(act, radiusDp));
        s.addState(new int[] {}, round(fill, px(radiusDp)));
        v.setBackground(s);
        v.setClickable(true);
        v.setFocusable(true);
    }

    private Drawable icon(String name, int ink) {
        Drawable d = Look.icon(act, name, Look.Ink.MENU);
        if (d == null) return null;
        d.setTint(ink);
        return d;
    }

    private void toast(String s) { android.widget.Toast.makeText(act, s, android.widget.Toast.LENGTH_SHORT).show(); }

    // ---- the graph and the wrapping row ----

    /** The frame rate of the last minute as a line over a faint middle line */
    private static final class Spark extends View {
        private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG), grid = new Paint();
        private final Path path = new Path();
        private float[] v = new float[0];
        private int n;

        Spark(Context c) {
            super(c);
            float dp = c.getResources().getDisplayMetrics().density;
            line.setStyle(Paint.Style.STROKE);
            line.setStrokeWidth(2 * dp);
            line.setStrokeJoin(Paint.Join.ROUND);
            line.setColor(Look.YELLOW);
            grid.setColor(Look.HAIRLINE);
            grid.setStrokeWidth(Math.max(1, dp));
        }

        void set(float[] data, int count) { v = data; n = count; invalidate(); }

        @Override protected void onDraw(Canvas c) {
            int w = getWidth(), h = getHeight();
            c.drawLine(0, h * 0.5f, w, h * 0.5f, grid);
            if (n < 2) return;
            float top = 30;
            for (int i = 0; i < n; i++) top = Math.max(top, v[i]);
            path.reset();
            for (int i = 0; i < n; i++) {
                float x = i / (float) (KEEP - 1) * w, y = h - Math.min(1f, v[i] / top) * h * 0.86f - h * 0.07f;
                if (i == 0) path.moveTo(x, y); else path.lineTo(x, y);
            }
            c.drawPath(path, line);
        }
    }

    /** Children left to right, on to the next line when one does not fit */
    private static final class Flow extends ViewGroup {
        private final int gap;

        Flow(Context c, int gap) { super(c); this.gap = gap; }

        @Override protected void onMeasure(int wSpec, int hSpec) {
            int w = MeasureSpec.getSize(wSpec), x = 0, y = 0, rowH = 0;
            for (int i = 0; i < getChildCount(); i++) {
                View v = getChildAt(i);
                if (v.getVisibility() == GONE) continue;
                v.measure(MeasureSpec.makeMeasureSpec(w, MeasureSpec.AT_MOST), MeasureSpec.UNSPECIFIED);
                int cw = v.getMeasuredWidth(), ch = v.getMeasuredHeight();
                if (x > 0 && x + cw > w) { x = 0; y += rowH + gap; rowH = 0; }
                x += cw + gap;
                rowH = Math.max(rowH, ch);
            }
            setMeasuredDimension(w, y + rowH);
        }

        @Override protected void onLayout(boolean changed, int l, int t, int r, int b) {
            int w = r - l, x = 0, y = 0, rowH = 0;
            for (int i = 0; i < getChildCount(); i++) {
                View v = getChildAt(i);
                if (v.getVisibility() == GONE) continue;
                int cw = v.getMeasuredWidth(), ch = v.getMeasuredHeight();
                if (x > 0 && x + cw > w) { x = 0; y += rowH + gap; rowH = 0; }
                v.layout(x, y, x + cw, y + ch);
                x += cw + gap;
                rowH = Math.max(rowH, ch);
            }
        }
    }
}
