package hernandez.kiwinative.kiwi.memsearch;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import hernandez.kiwinative.kiwi.ingame.Look;

/**
 * Memory search's card: a small panel that floats over the game and is dragged by its title. Touches outside it go to whatever is under it (it is the only view
 * added, not a layer over the screen). Find a number the game holds (type it, or take a blind snapshot when it is not known), change it in the game, narrow the
 * list by what it did, then tap a row to set the value or its lock to hold it. Closing only hides the card, so opening it again picks up where it was; the steps
 * run on a thread of their own (a first scan reads the whole heap) and the card is disabled while one runs. The steps and what they mean are MemSearchModel's.
 * The same card serves the launcher's host (hernandez.kiwinative.MemSearchBridge) and Kiwi Core's library (CoreMemSearch).
 */
public final class MemSearchCard extends LinearLayout {
    private static final String TAG = "kiwi-memsearch-card";
    private static final String FINDING = "Working…";

    private final MemSearchModel model;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final ExecutorService worker = Executors.newSingleThreadExecutor(r -> { Thread t = new Thread(r, "memsearch"); t.setDaemon(true); return t; });
    private final float dp;

    private final Button intType, floatType, search, refine, blind, up, down, same, resultsTab, frozenTab;
    private final EditText value;
    private final TextView status;
    private final LinearLayout rows;
    private boolean busy, viewingFrozen;

    /** Opens the card over the game (making it the first time), or hides it when it shows */
    public static void toggle(Activity a, FrameLayout root, MemSearchBackend be) {
        MemSearchCard c = find(root);
        if (c != null && c.getVisibility() == VISIBLE) c.setVisibility(GONE); else show(a, root, be);
    }

    public static void show(Activity a, FrameLayout root, MemSearchBackend be) {
        MemSearchCard c = find(root);
        if (c == null) {
            c = new MemSearchCard(a, be);
            c.setTag(TAG);
            FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(Math.round(Math.min(340 * c.dp, root.getWidth() > 0 ? root.getWidth() - 24 * c.dp : 340 * c.dp)),
                    ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP | Gravity.CENTER_HORIZONTAL);
            lp.topMargin = Math.round(8 * c.dp);   // at the top: the keyboard, when the value is typed, comes up from the bottom
            root.addView(c, lp);
        }
        c.setVisibility(VISIBLE);
        c.bringToFront();
    }

    public static boolean shown(FrameLayout root) { MemSearchCard c = find(root); return c != null && c.getVisibility() == VISIBLE; }

    public static void hide(FrameLayout root) { MemSearchCard c = find(root); if (c != null) c.setVisibility(GONE); }

    private static MemSearchCard find(FrameLayout root) { View v = root.findViewWithTag(TAG); return v instanceof MemSearchCard ? (MemSearchCard) v : null; }

    private MemSearchCard(Context c, MemSearchBackend be) {
        super(c);
        model = new MemSearchModel(be);
        dp = c.getResources().getDisplayMetrics().density;
        setOrientation(VERTICAL);
        int pad = px(12);
        setPadding(pad, 0, pad, pad);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Look.SHEET);
        bg.setCornerRadius(px(16));
        bg.setStroke(Math.max(1, px(1)), 0x33FFFFFF);
        setBackground(bg);
        setClickable(true);   // a tap on the card's own gaps is the card's, not the game's

        // Title bar: the drag handle, and the way to hide the card
        LinearLayout bar = new LinearLayout(c);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = text(c, "Memory search", 15, Look.TEXT, true);
        bar.addView(title, new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        Button close = button(c, "✕", false);
        close.setOnClickListener(v -> setVisibility(GONE));
        close.setContentDescription("Close");
        bar.addView(close, new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, px(34)));
        bar.setPadding(0, px(6), 0, px(4));
        float[] from = new float[4];
        bar.setOnTouchListener((v, e) -> {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN: from[0] = e.getRawX(); from[1] = e.getRawY(); from[2] = getTranslationX(); from[3] = getTranslationY(); return true;
                case MotionEvent.ACTION_MOVE: setTranslationX(from[2] + e.getRawX() - from[0]); setTranslationY(from[3] + e.getRawY() - from[1]); return true;
                default: return false;
            }
        });
        addView(bar);

        // What the value is: a whole number or a float
        LinearLayout types = new LinearLayout(c);
        intType = button(c, "Integer", true);
        floatType = button(c, "Float", false);
        types.addView(intType, weight());
        types.addView(floatType, weight());
        addView(types, gap(4));
        intType.setOnClickListener(v -> typeChosen(MemSearchBackend.INT));
        floatType.setOnClickListener(v -> typeChosen(MemSearchBackend.FLOAT));

        value = new EditText(c);
        value.setHint("Value");
        value.setSingleLine(true);
        value.setTextSize(15);
        value.setTextColor(Look.TEXT);
        value.setHintTextColor(Look.QUIET);
        value.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_SIGNED);
        value.setImeOptions(android.view.inputmethod.EditorInfo.IME_FLAG_NO_EXTRACT_UI | android.view.inputmethod.EditorInfo.IME_ACTION_DONE);   // landscape: the keyboard beside the card, not over it
        value.setOnFocusChangeListener((v, has) -> value.setError(null));
        value.addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int d) { }
            @Override public void onTextChanged(CharSequence s, int a, int b, int d) { value.setError(null); }
            @Override public void afterTextChanged(android.text.Editable s) { }
        });
        addView(value, gap(6));

        LinearLayout first = new LinearLayout(c);
        search = button(c, "New search", true);
        refine = button(c, "Refine", false);
        first.addView(search, weight());
        first.addView(refine, weight());
        addView(first, gap(6));
        blind = button(c, "Blind search", false);
        addView(blind, gap(6));
        LinearLayout cmp = new LinearLayout(c);
        up = button(c, "Increased", false);
        down = button(c, "Decreased", false);
        same = button(c, "Unchanged", false);
        cmp.addView(up, weight());
        cmp.addView(down, weight());
        cmp.addView(same, weight());
        addView(cmp, gap(6));
        search.setOnClickListener(v -> startSearch());
        refine.setOnClickListener(v -> startRefine());
        blind.setOnClickListener(v -> startBlind());
        up.setOnClickListener(v -> startCompare(MemSearchBackend.INCREASED));
        down.setOnClickListener(v -> startCompare(MemSearchBackend.DECREASED));
        same.setOnClickListener(v -> startCompare(MemSearchBackend.UNCHANGED));

        status = text(c, "", 12, Look.QUIET, false);
        status.setPadding(0, px(8), 0, px(4));
        addView(status);

        LinearLayout views = new LinearLayout(c);
        resultsTab = button(c, "Results", true);
        frozenTab = button(c, "Frozen (0)", false);
        views.addView(resultsTab, weight());
        views.addView(frozenTab, weight());
        addView(views);
        resultsTab.setOnClickListener(v -> { viewingFrozen = false; redraw(); });
        frozenTab.setOnClickListener(v -> { viewingFrozen = true; reloadFrozen(); });

        rows = new LinearLayout(c);
        rows.setOrientation(VERTICAL);
        ScrollView scroll = new ScrollView(c);
        scroll.addView(rows);
        addView(scroll, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, px(170)));

        buttons();
        reloadFrozen();   // a game that already holds values (the card was made again): their locks show at once
    }

    @Override protected void onDetachedFromWindow() { super.onDetachedFromWindow(); worker.shutdownNow(); }

    // ---- Steps ----

    private void typeChosen(int t) {
        boolean dropped = model.setType(t);
        value.setInputType(t == MemSearchBackend.FLOAT ? InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_SIGNED | InputType.TYPE_NUMBER_FLAG_DECIMAL
                : InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_SIGNED);
        value.setError(null);
        redraw();
        if (dropped) status.setText("Value type changed - start a new search");
    }

    private MemSearchModel.Needle needle() {
        MemSearchModel.Needle n = model.parse(value.getText().toString());
        if (n == null) value.setError(model.floatType() ? "Enter a number, e.g. 87.5" : "Enter a whole number");
        return n;
    }

    private void startSearch() { MemSearchModel.Needle n = needle(); if (n != null) run(() -> model.search(n)); }

    private void startRefine() { MemSearchModel.Needle n = needle(); if (n != null) run(() -> model.refine(n)); }

    private void startBlind() { run(() -> model.blind(), "Snapshot taken - change the value in-game, then tap Increased/Decreased"); }

    private void startCompare(int cmp) { run(() -> model.compare(cmp)); }

    private void run(java.util.function.Supplier<MemSearchModel.Outcome> step) { run(step, null); }

    /** One step off the UI thread; afterwards the list shows again (the Results view) with what the step says, or its own sentence when it went well */
    private void run(java.util.function.Supplier<MemSearchModel.Outcome> step, String done) {
        if (busy) return;
        busy = true;
        status.setText(FINDING);
        buttons();
        worker.execute(() -> {
            MemSearchModel.Outcome o;
            try { o = step.get(); } catch (RuntimeException e) { android.util.Log.w("kiwi", "memory search: " + e); o = MemSearchModel.Outcome.FAILED; }
            MemSearchModel.Outcome r = o;
            ui.post(() -> {
                busy = false;
                if (r == MemSearchModel.Outcome.OK) viewingFrozen = false;
                redraw();
                if (r != MemSearchModel.Outcome.OK) status.setText(problem(r));
                else if (done != null) status.setText(done);
            });
        });
    }

    private static String problem(MemSearchModel.Outcome o) {
        switch (o) {
            case NO_HEAP: return "The game has not set up its memory yet - try again in a moment";
            case NO_MEMORY: return "Not enough free memory for a snapshot - use New search with a value instead";
            case NOT_HERE: return "Memory search is not available in this build";
            default: return "The step failed";
        }
    }

    private void reloadFrozen() {
        if (busy) return;
        busy = true;
        buttons();
        worker.execute(() -> {
            try { model.reloadFrozen(); } catch (RuntimeException e) { android.util.Log.w("kiwi", "memory search: " + e); }
            ui.post(() -> { busy = false; redraw(); });
        });
    }

    private void toggleFreeze(long address, int bits) {
        if (busy) return;
        busy = true;
        buttons();
        worker.execute(() -> {
            try { model.toggleFreeze(address, bits); } catch (RuntimeException e) { android.util.Log.w("kiwi", "memory search: " + e); }
            ui.post(() -> { busy = false; redraw(); });
        });
    }

    private void writeDialog(long address, int bits) {
        boolean asFloat = model.asFloat(address, viewingFrozen);
        EditText input = new EditText(getContext());
        input.setSingleLine(true);
        input.setText(asFloat ? MemSearchModel.formatFloat(bits) : Integer.toString(bits));
        input.setInputType(asFloat ? InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_SIGNED | InputType.TYPE_NUMBER_FLAG_DECIMAL
                : InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_SIGNED);
        new AlertDialog.Builder(getContext()).setTitle(MemSearchModel.formatAddress(address)).setView(input)
                .setPositiveButton("Write", (d, w) -> {
                    String typed = input.getText().toString();
                    if (busy) return;
                    busy = true;
                    status.setText(FINDING);
                    buttons();
                    worker.execute(() -> {
                        MemSearchModel.Outcome o;
                        try { o = model.write(address, typed, asFloat); } catch (RuntimeException e) { o = MemSearchModel.Outcome.FAILED; }
                        MemSearchModel.Outcome r = o;
                        ui.post(() -> {
                            busy = false;
                            redraw();
                            if (r == MemSearchModel.Outcome.FAILED) Toast.makeText(getContext(), "Failed to write value", Toast.LENGTH_SHORT).show();
                        });
                    });
                })
                .setNegativeButton("Cancel", null).show();
    }

    // ---- What shows ----

    private void buttons() {
        boolean idle = !busy;
        search.setEnabled(idle);
        blind.setEnabled(idle);
        refine.setEnabled(idle && model.hasMatches());
        boolean can = idle && (model.awaitingBlind() || model.hasMatches());
        up.setEnabled(can);
        down.setEnabled(can);
        same.setEnabled(can);
        mark(intType, !model.floatType());
        mark(floatType, model.floatType());
        mark(resultsTab, !viewingFrozen);
        mark(frozenTab, viewingFrozen);
        for (Button b : new Button[] {search, blind, refine, up, down, same}) b.setAlpha(b.isEnabled() ? 1f : 0.4f);
    }

    private void redraw() {
        buttons();
        frozenTab.setText("Frozen (" + model.frozenCount() + ")");
        rows.removeAllViews();
        List<MemSearchModel.Match> list = viewingFrozen ? model.frozenRows() : model.shown();
        Set<Long> held = model.frozenAddresses();
        for (MemSearchModel.Match m : list) rows.addView(row(m, held.contains(m.address)));
        int total = model.total();
        if (viewingFrozen) status.setText(list.isEmpty() ? "No frozen values" : list.size() + " result(s)");
        else if (total == 0) { if (!model.awaitingBlind()) status.setText("No results"); }
        else status.setText(total > MemSearchModel.DISPLAY_LIMIT ? "Showing " + list.size() + " of " + total + " - keep refining" : total + " result(s)");
    }

    private View row(MemSearchModel.Match m, boolean held) {
        Context c = getContext();
        LinearLayout r = new LinearLayout(c);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding(px(8), px(2), px(4), px(2));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Look.ROW);
        bg.setCornerRadius(px(8));
        r.setBackground(bg);
        LinearLayout col = new LinearLayout(c);
        col.setOrientation(VERTICAL);
        TextView a = text(c, MemSearchModel.formatAddress(m.address), 11, Look.QUIET, false);
        a.setTypeface(Typeface.MONOSPACE);
        col.addView(a);
        col.addView(text(c, model.format(m.address, m.value, viewingFrozen), 15, Look.TEXT, true));
        r.addView(col, new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        Button lock = button(c, held ? "Frozen" : "Freeze", held);
        lock.setContentDescription(held ? "Unfreeze this value" : "Freeze this value");
        lock.setOnClickListener(v -> toggleFreeze(m.address, m.value));
        r.addView(lock, new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, px(34)));
        r.setOnClickListener(v -> writeDialog(m.address, m.value));
        LayoutParams lp = new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = px(4);
        r.setLayoutParams(lp);
        return r;
    }

    // ---- Small views ----

    private int px(float v) { return Math.round(v * dp); }

    private LayoutParams weight() { LayoutParams lp = new LayoutParams(0, px(38), 1); lp.rightMargin = px(3); lp.leftMargin = px(3); return lp; }

    private LayoutParams gap(int top) { LayoutParams lp = new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT); lp.topMargin = px(top); return lp; }

    private static TextView text(Context c, String s, int sp, int color, boolean bold) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        if (bold) t.setTypeface(hernandez.kiwinative.Fonts.face(700));
        return t;
    }

    private Button button(Context c, String s, boolean on) {
        Button b = new Button(c);
        b.setText(s);
        b.setAllCaps(false);
        b.setTextSize(12);
        b.setMinHeight(0);
        b.setMinimumHeight(0);
        b.setMinWidth(0);
        b.setMinimumWidth(0);
        b.setPadding(px(6), 0, px(6), 0);
        b.setSingleLine(true);
        mark(b, on);
        return b;
    }

    /** A button in the panel's look: lit (the kiwi's yellow) when it is the chosen one, quiet when not */
    private void mark(Button b, boolean on) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(on ? Look.YELLOW : Look.CHIP);
        d.setCornerRadius(999);
        b.setBackground(d);
        b.setTextColor(on ? Look.ON_YELLOW : Look.TEXT);
    }
}
