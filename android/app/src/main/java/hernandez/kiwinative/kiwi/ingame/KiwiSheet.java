package hernandez.kiwinative.kiwi.ingame;

import android.app.Activity;
import android.content.ContentValues;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.StateListDrawable;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.MediaStore;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.PixelCopy;
import android.view.SurfaceView;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.IntConsumer;
import java.util.function.Supplier;

import hernandez.kiwinative.kiwi.Companion;
import hernandez.kiwinative.kiwi.KiwiPrefs;
import hernandez.kiwinative.kiwi.overlay.SocTemp;

/**
 * The in-game panel's sheet (the design "Kiwi in-game panel"), the same in Kiwi Native and Kiwi Core (kiwi.plugin.CorePanel): one sheet that slides in from the left over the
 * game. Upstream's side panel keeps building its tabs' rows, and this turns its sheet around: a header (cover, name, session time, close), the frame rate and temperature with
 * a graph, six tiles for what is pressed most (Resume, Pause, Screenshot, Back up save, Share log, Stop: Game's rows of the game menu), the tabs as pills, and the tab's rows under
 * them. With a controller, L and R switch the tab, the D-pad moves over the tiles, the pills and the rows, A presses and B goes back.
 */
public final class KiwiSheet {
    /** Reads the host's last frame rate and frame time in ms ({fps, ms}); set by hernandez.kiwinative.InGamePanel (Overlay keeps its last reading) */
    public static Supplier<float[]> source;

    private static final int KEEP = 60;
    private static final String[] TILES = {"Back to the game", "Pause the game", "Screenshot", "Back up the save", "Share log"};
    private static final String[] TILE_WORDS = {"Resume", "Pause", "Screenshot", "Back up save", "Share log"};
    private static final String[] TILE_ICONS = {"play", "pause", "display", "save-up", "log"};

    private final Context c;
    private final LinearLayout sheet, tabsRow;
    private final Runnable back;
    private final GameRows game;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final float[] hist = new float[KEEP];
    private int count;
    private final List<View> pills = new ArrayList<>();
    private final List<View> tiles = new ArrayList<>();
    private LinearLayout tilesBox, ask;
    private TextView fpsText, frameText, lowText, socText, clock, action;
    private Spark spark;
    private ImageView cover;
    private String[] names = new String[0];
    private int selected = -1;
    private IntConsumer show;

    private final Runnable tick = new Runnable() {
        @Override public void run() {
            if (sheet.isAttachedToWindow() && sheet.isShown()) {
                update();
                ui.postDelayed(this, 500);
            } else ui.postDelayed(this, 1000);
        }
    };

    /** Takes the panel's sheet (upstream: the tab bar over the rows) apart and puts it together as peel | (header, stats, tiles, tabs, rows). back: the header's close; game: the game menu's rows for the tiles (null: none) */
    public KiwiSheet(Context c, LinearLayout sheet, LinearLayout tabs, View rows, Runnable back, GameRows game) {
        this.c = c;
        this.sheet = sheet;
        this.back = back;
        this.game = game;
        this.tabsRow = tabs;
        sheet.removeAllViews();
        sheet.setOrientation(LinearLayout.HORIZONTAL);
        Look.sheetShape(sheet, false, true);
        View peel = new View(c);
        peel.setBackgroundColor(Look.PEEL);
        sheet.addView(peel, new LinearLayout.LayoutParams(dp(3), ViewGroup.LayoutParams.MATCH_PARENT));
        LinearLayout col = new LinearLayout(c);
        col.setOrientation(LinearLayout.VERTICAL);
        sheet.addView(col, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));

        col.addView(header());
        View readings = stats();
        if (game != null) {
            tilesBox = new LinearLayout(c);
            tilesBox.setOrientation(LinearLayout.VERTICAL);
            tilesBox.setPadding(dp(18), 0, dp(14), dp(2));
            fillTiles();
        }
        HorizontalScrollView h = new HorizontalScrollView(c);
        h.setHorizontalScrollBarEnabled(false);
        tabs.setOrientation(LinearLayout.HORIZONTAL);
        tabs.setBackground(null);
        tabs.setPadding(dp(18), dp(6), dp(14), dp(8));
        tabs.removeAllViews();
        h.addView(tabs, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        col.addView(h, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        action = text("", 12.5f, Look.TEXT, true);   // the shown tab's own action (the Cheats tab's All off)
        action.setGravity(Gravity.CENTER);
        action.setPadding(dp(14), 0, dp(14), 0);
        action.setVisibility(View.GONE);
        LinearLayout.LayoutParams al = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(34));
        al.leftMargin = dp(18);
        al.bottomMargin = dp(4);
        col.addView(action, al);
        // The header and the tabs stay; the readings, the tiles and the tab's rows scroll together (upstream's scroll gets a page around its rows), so a short landscape
        // screen still reaches every row
        if (rows instanceof android.widget.ScrollView && ((android.widget.ScrollView) rows).getChildCount() == 1) {
            android.widget.ScrollView sv = (android.widget.ScrollView) rows;
            View inner = sv.getChildAt(0);
            sv.removeView(inner);
            LinearLayout page = new LinearLayout(c);
            page.setOrientation(LinearLayout.VERTICAL);
            page.addView(readings);
            if (tilesBox != null) page.addView(tilesBox);
            page.addView(inner, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            sv.addView(page, new android.widget.ScrollView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        } else {
            col.addView(readings);
            if (tilesBox != null) col.addView(tilesBox);
        }
        col.addView(rows, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        sheet.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            @Override public void onViewAttachedToWindow(View v) { ui.removeCallbacks(tick); ui.post(tick); }
            @Override public void onViewDetachedFromWindow(View v) { ui.removeCallbacks(tick); }
        });
        Activity a = activity();
        if (a != null) {
            final String id = String.valueOf(a.getIntent().getStringExtra("title_id"));
            new Thread(() -> {
                File f = new File(KiwiPrefs.iconsDir(a), id + ".png");
                final Bitmap b = f.isFile() ? BitmapFactory.decodeFile(f.getPath()) : null;
                if (b != null) ui.post(() -> cover.setImageBitmap(b));
            }, "kiwi-sheet-cover").start();
        }
    }

    // ---- the header, the readings ----

    private View header() {
        LinearLayout h = new LinearLayout(c);
        h.setOrientation(LinearLayout.HORIZONTAL);
        h.setGravity(Gravity.CENTER_VERTICAL);
        h.setPadding(dp(18), dp(14), dp(14), dp(10));
        cover = new ImageView(c);
        cover.setScaleType(ImageView.ScaleType.CENTER_CROP);
        cover.setBackground(Look.round(Look.PEEL, dp(13)));
        cover.setOutlineProvider(new ViewOutlineProvider() {
            @Override public void getOutline(View v, Outline o) { o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), dp(13)); }
        });
        cover.setClipToOutline(true);
        h.addView(cover, new LinearLayout.LayoutParams(dp(52), dp(52)));
        LinearLayout t = new LinearLayout(c);
        t.setOrientation(LinearLayout.VERTICAL);
        t.setPadding(dp(12), 0, dp(8), 0);
        Activity a = activity();
        TextView n = text(a == null || a.getIntent().getStringExtra("name") == null ? "Game" : a.getIntent().getStringExtra("name"), 17, Look.TEXT, true);
        n.setSingleLine();
        n.setEllipsize(TextUtils.TruncateAt.END);
        t.addView(n);
        LinearLayout meta = new LinearLayout(c);
        meta.setOrientation(LinearLayout.HORIZONTAL);
        meta.setGravity(Gravity.CENTER_VERTICAL);
        TextView badge = text("KIWI NATIVE", 10, Look.TEXT, true);
        badge.setLetterSpacing(0.06f);
        badge.setPadding(dp(8), dp(2), dp(8), dp(2));
        badge.setBackground(Look.round(Look.CHIP, 999));
        meta.addView(badge);
        clock = text("", 12, Look.QUIET, false);
        clock.setPadding(dp(8), 0, 0, 0);
        meta.addView(clock);
        LinearLayout.LayoutParams ml = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ml.topMargin = dp(3);
        t.addView(meta, ml);
        h.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView x = text("✕", 16, Look.TEXT, true);
        x.setGravity(Gravity.CENTER);
        press(x, Look.ROW, 20);
        x.setContentDescription("Close the panel, back to the game");
        x.setOnClickListener(v -> back.run());
        h.addView(x, new LinearLayout.LayoutParams(dp(40), dp(40)));
        return h;
    }

    private View stats() {
        LinearLayout card = new LinearLayout(c);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(Look.round(Look.ROW, dp(14)));
        card.setPadding(dp(12), dp(9), dp(12), dp(9));
        LinearLayout top = new LinearLayout(c);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout f = new LinearLayout(c);
        f.setOrientation(LinearLayout.VERTICAL);
        fpsText = text("--", 30, Look.YELLOW, true);
        f.addView(fpsText);
        TextView cap = text("FPS", 10, Look.QUIET, true);
        cap.setLetterSpacing(0.08f);
        f.addView(cap);
        top.addView(f);
        LinearLayout cells = new LinearLayout(c);
        cells.setOrientation(LinearLayout.HORIZONTAL);
        cells.setPadding(dp(12), 0, 0, 0);
        frameText = cell(cells, "Frame");
        lowText = cell(cells, "1% low");
        socText = cell(cells, "SoC");
        top.addView(cells, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        card.addView(top);
        spark = new Spark(c);
        LinearLayout.LayoutParams sl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(28));
        sl.topMargin = dp(6);
        card.addView(spark, sl);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(dp(18), 0, dp(14), dp(10));
        card.setLayoutParams(lp);
        return card;
    }

    private TextView cell(LinearLayout row, String label) {
        LinearLayout cell = new LinearLayout(c);
        cell.setOrientation(LinearLayout.VERTICAL);
        cell.addView(text(label, 11, Look.QUIET, false));
        TextView v = text("--", 13, Look.TEXT, true);
        v.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        cell.addView(v);
        row.addView(cell, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        return v;
    }

    /** Twice a second while the sheet shows: the frame rate (the host's last reading), its graph, the temperature, the session clock */
    private void update() {
        float[] r = source == null ? null : source.get();
        float fps = r != null && r.length >= 2 ? r[0] : 0, ms = r != null && r.length >= 2 ? r[1] : 0;
        if (fps > 0) {
            if (count == KEEP) { System.arraycopy(hist, 1, hist, 0, KEEP - 1); count--; }
            hist[count++] = fps;
        }
        fpsText.setText(fps > 0 ? String.valueOf(Math.round(fps)) : "--");
        frameText.setText(fps > 0 ? String.format(Locale.US, "%.1f ms", ms > 0 ? ms : 1000f / fps) : "--");
        float low = 0;
        if (count > 0) { low = hist[0]; for (int i = 1; i < count; i++) low = Math.min(low, hist[i]); }
        lowText.setText(count > 0 ? String.valueOf(Math.round(low)) : "--");
        int t = SocTemp.celsius();
        socText.setText(t == SocTemp.NONE ? "?" : t + " °C");
        spark.set(hist, count);
        long s = Math.max(0, (SystemClock.elapsedRealtime() - Companion.startedAt()) / 1000);
        clock.setText(String.format(Locale.US, "Session %d:%02d:%02d", s / 3600, s / 60 % 60, s % 60));
    }

    // ---- the tiles ----

    private GameMenu.Item item(String title) {
        if (game == null) return null;
        for (GameMenu.Item it : game.itemList()) if (title.equals(it.title())) return it;
        return null;
    }

    private void fillTiles() {
        tilesBox.removeAllViews();
        tiles.clear();
        ask = null;
        LinearLayout a = tileRow(), b = tileRow();
        a.addView(tile(0, true, false));
        a.addView(tile(1, false, false));
        a.addView(tile(2, false, false));
        b.addView(tile(3, false, false));
        b.addView(tile(4, false, false));
        View stop = tile(-1, false, true);
        b.addView(stop);
        tilesBox.addView(a);
        tilesBox.addView(b);
    }

    private LinearLayout tileRow() {
        LinearLayout r = new LinearLayout(c);
        r.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(8);
        r.setLayoutParams(lp);
        return r;
    }

    /** One tile: k indexes TILES (the game menu's row it runs), Screenshot is made here, -1 is Stop (asked once, inline) */
    private View tile(int k, boolean main, boolean danger) {
        String label = k < 0 ? "Stop" : TILE_WORDS[k], icon = k < 0 ? "stop" : TILE_ICONS[k];
        int ink = main ? Look.ON_YELLOW : danger ? Look.BAD : Look.TEXT;
        LinearLayout t = new LinearLayout(c);
        t.setOrientation(LinearLayout.VERTICAL);
        t.setGravity(Gravity.CENTER);
        t.setPadding(dp(4), dp(9), dp(4), dp(9));
        ImageView i = new ImageView(c);
        Drawable d = icon(icon, ink);
        if (d != null) i.setImageDrawable(d);
        t.addView(i, new LinearLayout.LayoutParams(dp(22), dp(22)));
        TextView l = text(label, 12, ink, true);
        l.setGravity(Gravity.CENTER);
        l.setSingleLine();
        LinearLayout.LayoutParams ll = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ll.topMargin = dp(4);
        t.addView(l, ll);
        press(t, main ? Look.YELLOW : Look.ROW, 14);
        t.setMinimumHeight(dp(56));
        t.setContentDescription(label);
        if (k < 0) t.setOnClickListener(v -> askStop());
        else if (k == 2) t.setOnClickListener(v -> { back.run(); screenshot(); });
        else {
            GameMenu.Item it = item(TILES[k]);
            if (it == null) { t.setAlpha(0.4f); t.setEnabled(false); } else t.setOnClickListener(v -> it.run());
        }
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        lp.setMarginEnd(dp(8));
        t.setLayoutParams(lp);
        tiles.add(t);
        return t;
    }

    private void askStop() {
        if (ask != null || tilesBox == null) return;
        GameMenu.Item stop = game == null ? null : game.stopItem();
        if (stop == null) return;
        ask = new LinearLayout(c);
        ask.setOrientation(LinearLayout.VERTICAL);
        ask.setBackground(Look.round(0xFF2A1A14, dp(14)));
        ask.setPadding(dp(12), dp(12), dp(12), dp(12));
        ask.addView(text("Stop the game?", 14, Look.TEXT, true));
        TextView why = text("The game ends and unsaved progress is lost. The log stays for Share log.", 12.5f, Look.TEXT, false);
        why.setPadding(0, dp(4), 0, dp(8));
        ask.addView(why);
        LinearLayout b = new LinearLayout(c);
        b.setOrientation(LinearLayout.HORIZONTAL);
        TextView keep = text("Keep playing", 13, Look.TEXT, true), now = text("Stop", 13, 0xFF2A0F06, true);
        keep.setGravity(Gravity.CENTER);
        now.setGravity(Gravity.CENTER);
        press(keep, Look.CHIP, 12);
        press(now, Look.BAD, 12);
        keep.setOnClickListener(v -> fillTiles());
        now.setOnClickListener(v -> stop.run());
        LinearLayout.LayoutParams kl = new LinearLayout.LayoutParams(0, dp(42), 1f);
        kl.setMarginEnd(dp(8));
        b.addView(keep, kl);
        b.addView(now, new LinearLayout.LayoutParams(0, dp(42), 1f));
        ask.addView(b);
        tilesBox.removeAllViews();
        tiles.clear();
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(8);
        tilesBox.addView(ask, lp);
        keep.requestFocus();
    }

    /** The game's picture (the surface alone, without the panel) into Pictures/Kiwi, once the sheet has slid out */
    private void screenshot() {
        Activity a = activity();
        if (a == null) return;
        final SurfaceView sv = surface(a.getWindow().getDecorView());
        if (sv == null || sv.getWidth() <= 0 || sv.getHeight() <= 0) { Toast.makeText(a, "Could not take the screenshot", Toast.LENGTH_SHORT).show(); return; }
        final Bitmap bmp = Bitmap.createBitmap(sv.getWidth(), sv.getHeight(), Bitmap.Config.ARGB_8888);
        final String id = String.valueOf(a.getIntent().getStringExtra("title_id"));
        ui.postDelayed(() -> PixelCopy.request(sv, bmp, result -> {
            if (result != PixelCopy.SUCCESS) { Toast.makeText(a, "Could not take the screenshot", Toast.LENGTH_SHORT).show(); return; }
            Thread t = new Thread(() -> {
                boolean ok = false;
                ContentValues v = new ContentValues();
                v.put(MediaStore.Images.Media.DISPLAY_NAME, id + "-" + new java.text.SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(new java.util.Date()) + ".png");
                v.put(MediaStore.Images.Media.MIME_TYPE, "image/png");
                v.put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/Kiwi");
                Uri uri = a.getContentResolver().insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, v);
                if (uri != null) {
                    try (java.io.OutputStream o = a.getContentResolver().openOutputStream(uri)) {
                        ok = o != null && bmp.compress(Bitmap.CompressFormat.PNG, 100, o);
                    } catch (java.io.IOException e) {
                        android.util.Log.w("nxnative", "screenshot: " + e);
                    }
                }
                final boolean saved = ok;
                a.runOnUiThread(() -> Toast.makeText(a, saved ? "Screenshot saved to Pictures/Kiwi" : "Could not save the screenshot", Toast.LENGTH_SHORT).show());
            }, "kiwi-screenshot");
            t.setDaemon(true);
            t.start();
        }, ui), 350);
    }

    private static SurfaceView surface(View v) {
        if (v instanceof SurfaceView) return (SurfaceView) v;
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) { SurfaceView s = surface(g.getChildAt(i)); if (s != null) return s; }
        }
        return null;
    }

    // ---- the tabs ----

    /** The shown tab's own action next to the tabs, as a console's menus show one ("X All off"); a tap does it. Null label: none (each tab's build starts without one) */
    public void action(String key, String label, Runnable run) {
        if (label == null) { action.setVisibility(View.GONE); return; }
        action.setText((key == null || key.isEmpty() ? "" : key + "  ") + label);
        press(action, Look.ROW, 17);
        action.setFocusable(false);   // the controller's button is its way
        action.setOnClickListener(v -> run.run());
        action.setContentDescription(label);
        action.setVisibility(View.VISIBLE);
    }

    /** Whether the controller's focus is on a tab (a tab switched from there keeps it there) */
    public boolean focused() {
        for (View v : pills) if (v.isFocused()) return true;
        return false;
    }

    /** The sheet has no separate Game page: its tiles are Game. Kept for the opening on Game: the controller's focus goes to the first tile */
    public void game() { View f = firstGameRow(); if (f != null) f.requestFocus(); }

    public boolean onGame() { return false; }

    /** The first tile (a controller's first focus), null without tiles */
    public View firstGameRow() { return tiles.isEmpty() ? null : tiles.get(0); }

    /** The tab after (+1) or before (-1): for L and R */
    public void step(int dir) {
        int n = names.length;
        if (n == 0 || show == null) return;
        show.accept(Math.floorMod(selected + dir, n));
    }

    /** The pills for these tabs (upstream's names; icons and titles by name), tab selected; show switches the panel to a tab. Built once for a set of tabs, then only the selection moves */
    public void tabs(String[] tabNames, int tab, IntConsumer show) {
        this.show = show;
        if (!java.util.Arrays.equals(tabNames, names)) {
            names = tabNames.clone();
            pills.clear();
            tabsRow.removeAllViews();
            selected = -1;
            for (int i = 0; i < names.length; i++) {
                final int k = i;
                LinearLayout p = new LinearLayout(c);
                p.setOrientation(LinearLayout.HORIZONTAL);
                p.setGravity(Gravity.CENTER_VERTICAL);
                p.setPadding(dp(13), 0, dp(13), 0);
                p.setMinimumHeight(dp(38));
                p.addView(new ImageView(c), new LinearLayout.LayoutParams(dp(17), dp(17)));
                TextView l = text(titleOf(names[i]).replace("Menu settings", "General"), 12.5f, Look.QUIET, true);
                l.setPadding(dp(6), 0, 0, 0);
                p.addView(l);
                p.setContentDescription(titleOf(names[i]) + " tab, " + (i + 1) + " of " + names.length);
                p.setOnClickListener(v -> { if (this.show != null && k != selected) this.show.accept(k); });
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                lp.setMarginEnd(dp(6));
                tabsRow.addView(p, lp);
                pills.add(p);
            }
        }
        select(tab);
    }

    private void select(int tab) {
        selected = tab;
        for (int i = 0; i < pills.size(); i++) {
            LinearLayout p = (LinearLayout) pills.get(i);
            boolean on = i == tab;
            press(p, on ? Look.FLESH : Look.ROW, 19);
            ((TextView) p.getChildAt(1)).setTextColor(on ? 0xFFFFFFFF : Look.QUIET);
            Drawable d = Look.icon(c, iconOf(names[i]), on ? Look.Ink.SELECTED : Look.Ink.REST);
            if (d != null) ((ImageView) p.getChildAt(0)).setImageDrawable(d);
            p.setSelected(on);
        }
        if (tab >= 0 && tab < pills.size()) {
            final View sel = pills.get(tab);
            sel.post(() -> { if (sel.getParent() instanceof View && ((View) sel.getParent()).getParent() instanceof HorizontalScrollView) ((HorizontalScrollView) ((View) sel.getParent()).getParent()).smoothScrollTo(Math.max(0, sel.getLeft() - dp(40)), 0); });
        }
    }

    /** The solid icon of a tab, by upstream's name (hernandez.kiwinative.ModsPanel's names) */
    public static String iconOf(String tab) {
        switch (tab) {
            case "Performance": return "bolt";
            case "Display": return "display";
            case "Cheats": return "cheats";
            case "Mods": return "mods";
            case "Search": return "search";   // Memory search (kiwi.memsearch.MemSearchTab)
            case "Controls": return "controller";
            default: return "settings";
        }
    }

    /** A tab's title ("General", the menu's own settings, reads Menu settings) */
    public static String titleOf(String tab) { return "General".equals(tab) ? "Menu settings" : tab; }

    // ---- small helpers ----

    private Activity activity() { return c instanceof Activity ? (Activity) c : null; }

    private int dp(float v) { return Look.dp(c, v); }

    private TextView text(String s, float sp, int color, boolean bold) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }

    /** A button's ground: the fill, and the controller's yellow ring while it has the focus; radius in dp */
    private void press(View v, int fill, float radiusDp) {
        StateListDrawable s = new StateListDrawable();
        s.addState(new int[] {android.R.attr.state_focused}, Look.focus(c, radiusDp));
        s.addState(new int[] {}, Look.round(fill, dp(radiusDp)));
        v.setBackground(s);
        v.setClickable(true);
        v.setFocusable(true);
        v.setDefaultFocusHighlightEnabled(false);
    }

    private Drawable icon(String name, int ink) {
        Drawable d = Look.icon(c, name, Look.Ink.MENU);
        if (d == null) return null;
        d.setTint(ink);
        return d;
    }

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
}
