package hernandez.kiwinative.kiwi.plugin;

import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.BatteryManager;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.text.style.RelativeSizeSpan;
import android.text.style.StyleSpan;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.TextView;

import hernandez.kiwinative.kiwi.overlay.SocTemp;

/**
 * Kiwi Core's fps counter over the title: the table, the pill or the classic block of CorePanelPrefs, with the frame rate the library reports (ExtNative.perfStats), the
 * frame time, a graph of the last minute, and the temperatures. One TextView, fed once a second by {@link #update}; nothing is read while it is off.
 */
public final class CoreHud extends TextView {
    private static final int GRAPH = 24, KEEP = 60;
    private static final String BARS = "▁▂▃▄▅▆▇█";
    private static final int GREEN = 0xFF4CAF50, YELLOW = 0xFFFFC107, RED = 0xFFF44336, LABEL = 0xFFC9E0A8;

    private final float[] hist = new float[KEEP];
    private int count;
    private String driver = "System";
    private double fps;

    public CoreHud(Context c) {
        super(c);
        setTypeface(Typeface.MONOSPACE);
        setTextColor(Color.WHITE);
        setShadowLayer(3, 0, 1, 0xB0000000);
        setIncludeFontPadding(false);
        setClickable(false);
        setFocusable(false);
        setVisibility(GONE);
    }

    /** The GPU driver's short name for the Driver line */
    public void driver(String name) { driver = name == null || name.isEmpty() ? "System" : name; }

    /** A new reading (the game's frame rate; 0 while the title has none yet) and the overlay drawn again from the player's choices */
    public void update(double gameFps) {
        fps = gameFps;
        if (gameFps > 0) {
            if (count == KEEP) { System.arraycopy(hist, 1, hist, 0, KEEP - 1); count--; }
            hist[count++] = (float) gameFps;
        }
        redraw();
    }

    /** The overlay again from the settings (a choice just changed) */
    public void redraw() {
        Context c = getContext();
        if (!CorePanelPrefs.overlayOn(c)) { setVisibility(GONE); return; }
        int style = CorePanelPrefs.style(c);
        float dp = c.getResources().getDisplayMetrics().density;
        setTextSize(11 * CorePanelPrefs.scale(c) / 100f);
        SpannableStringBuilder s = style == 1 ? pill(c) : style == 2 ? classic(c) : table(c);
        setText(s);
        if (style == 2) {
            setBackground(null);
            setPadding(0, 0, 0, 0);
        } else {
            GradientDrawable d = new GradientDrawable();
            d.setColor(style == 1 ? 0x80000000 : 0x73000000);
            d.setCornerRadius(style == 1 ? 999 : 8 * dp);
            setBackground(d);
            int h = Math.round((style == 1 ? 12 : 9) * dp), v = Math.round((style == 1 ? 5 : 6) * dp);
            setPadding(h, v, h, v);
        }
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, gravity(CorePanelPrefs.place(c)));
        int m = Math.round(12 * dp);
        lp.setMargins(m, Math.round(10 * dp), m, Math.round(10 * dp));
        setLayoutParams(lp);
        setVisibility(VISIBLE);
    }

    private static int gravity(int place) {
        switch (place) {
            case 0: return Gravity.TOP | Gravity.START;
            case 1: return Gravity.TOP | Gravity.CENTER_HORIZONTAL;
            case 3: return Gravity.BOTTOM | Gravity.START;
            case 4: return Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
            case 5: return Gravity.BOTTOM | Gravity.END;
            default: return Gravity.TOP | Gravity.END;
        }
    }

    private boolean on(Context c, String key) { return CorePanelPrefs.item(c, key); }

    private SpannableStringBuilder table(Context c) {
        SpannableStringBuilder s = new SpannableStringBuilder();
        if (on(c, "fps")) {
            int a = s.length();
            s.append(fps > 0 ? String.valueOf(Math.round(fps)) : "--").append(" fps");
            s.setSpan(new RelativeSizeSpan(1.5f), a, s.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            s.setSpan(new StyleSpan(Typeface.BOLD), a, s.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            if (fps > 0) s.append(String.format(java.util.Locale.US, "  %.1f ms", 1000.0 / fps));
        }
        if (on(c, "graph")) line(s).append(bars(GRAPH)).append("  1%L ").append(low());
        if (on(c, "throttle")) { line(s); label(s, "THR "); dot(s, level()); }
        if (on(c, "battery")) { line(s); label(s, "BAT "); s.append(battery(c)); }
        if (on(c, "soc")) { line(s); label(s, "SOC "); s.append(soc()); }
        if (on(c, "driver")) { line(s); label(s, "DRV "); s.append(driver); }
        if (on(c, "memory")) { line(s); label(s, "MEM "); s.append(memory()); }
        return s;
    }

    private SpannableStringBuilder pill(Context c) {
        SpannableStringBuilder s = new SpannableStringBuilder();
        dot(s, level());
        s.append(' ');
        int a = s.length();
        s.append(fps > 0 ? String.valueOf(Math.round(fps)) : "--");
        s.setSpan(new StyleSpan(Typeface.BOLD), a, s.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        if (on(c, "graph")) s.append("  ").append(bars(10));
        if (on(c, "fps")) s.append("  1%L ").append(low());
        if (on(c, "soc")) { int t = SocTemp.celsius(); if (t != SocTemp.NONE) s.append("  ").append(String.valueOf(t)).append("°"); }
        return s;
    }

    private SpannableStringBuilder classic(Context c) {
        SpannableStringBuilder s = new SpannableStringBuilder();
        if (on(c, "fps")) s.append(fps > 0 ? Math.round(fps) + " fps  " + String.format(java.util.Locale.US, "%.1f", 1000.0 / fps) + " ms" : "-- fps");
        if (on(c, "soc")) line(s).append("SoC ").append(soc());
        if (on(c, "battery")) line(s).append("BAT ").append(battery(c));
        if (on(c, "driver")) line(s).append("DRV ").append(driver);
        if (on(c, "memory")) line(s).append("MEM ").append(memory());
        return s;
    }

    private static SpannableStringBuilder line(SpannableStringBuilder s) { if (s.length() > 0) s.append('\n'); return s; }

    private static void label(SpannableStringBuilder s, String t) {
        int a = s.length();
        s.append(t);
        s.setSpan(new ForegroundColorSpan(LABEL), a, s.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
    }

    private static void dot(SpannableStringBuilder s, int level) {
        int a = s.length();
        s.append('●');
        s.setSpan(new ForegroundColorSpan(level == 2 ? RED : level == 1 ? YELLOW : GREEN), a, s.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
    }

    /** 0 fine, 1 warm, 2 hot: the hottest zone's reading (SocTemp) */
    private static int level() {
        int t = SocTemp.celsius();
        return t == SocTemp.NONE ? 0 : t >= 55 ? 2 : t >= 45 ? 1 : 0;
    }

    private String bars(int n) {
        float top = 30;
        for (int i = 0; i < count; i++) top = Math.max(top, hist[i]);
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < n; i++) {
            int at = count - n + i;
            if (at < 0) { b.append(BARS.charAt(0)); continue; }
            b.append(BARS.charAt(Math.max(0, Math.min(7, Math.round(hist[at] / top * 7)))));
        }
        return b.toString();
    }

    /** The lowest rate of the last minute (the readings are once a second, so this is a floor, not a 1 % figure of single frames) */
    private String low() {
        if (count == 0) return "--";
        float m = hist[0];
        for (int i = 1; i < count; i++) m = Math.min(m, hist[i]);
        return String.valueOf(Math.round(m));
    }

    private static String soc() {
        int t = SocTemp.celsius();
        return t == SocTemp.NONE ? "?" : t + " °C";
    }

    private static String battery(Context c) {
        Intent i = c.registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
        if (i == null) return "?";
        int level = i.getIntExtra(BatteryManager.EXTRA_LEVEL, -1), scale = i.getIntExtra(BatteryManager.EXTRA_SCALE, 100), temp = i.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Integer.MIN_VALUE);
        String t = temp == Integer.MIN_VALUE ? "" : Math.round(temp / 10f) + " °C · ";
        return t + (level < 0 ? "?" : Math.round(level * 100f / Math.max(1, scale)) + " %");
    }

    /** This process' memory (the title and its library run in it) */
    private static String memory() {
        return String.format(java.util.Locale.US, "%.1f GB", android.os.Debug.getPss() / 1024f / 1024f);
    }
}
