package hernandez.kiwinative.kiwi.plugin;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.util.SparseIntArray;
import android.view.HapticFeedbackConstants;
import android.view.InputDevice;
import android.view.MotionEvent;
import android.view.View;

import hernandez.kiwinative.Fonts;

/**
 * Kiwi Core's on-screen controls over the title, the same as Kiwi Native's (hernandez.kiwinative.TouchControls): the same layout in units of 1/135 inch anchored to the
 * screen's sides and bottom (so they sit in the letterbox bars as far as they fit), the same glass circles with a lime rim, cream labels, shoulders as pills, a stick with a cream
 * thumb, a D-pad of four triangles, and the small kiwi slice at the top centre that shows or hides them (a long press opens the panel). They send the key and axis values a real
 * controller sends (ExtNative.input), where Native's host does the hit tests. A touch that lands on no control goes to the title as its touchscreen. Each finger holds the control it
 * landed on until it lifts, so several controls work at once. The mode, opacity, size and the rest are CorePanelPrefs'.
 */
public final class CoreControls extends View {
    /** Auto shows them while no controller is connected */
    public static final int AUTO = 0, ON = 1, OFF = 2;
    private static final String[] MODES = {"Auto", "On", "Off"};
    public static String[] modes() { return MODES.clone(); }

    // Android's key codes of the buttons (the library maps them, ext_entry.cpp MapKey: A and B are the console's B and A, X and Y its Y and X)
    private static final int KEY_B = 96, KEY_A = 97, KEY_Y = 99, KEY_X = 100, KEY_L = 102, KEY_R = 103, KEY_ZL = 104, KEY_ZR = 105, KEY_L3 = 106, KEY_R3 = 107,
            KEY_PLUS = 108, KEY_MINUS = 109, KEY_UP = 19, KEY_DOWN = 20, KEY_LEFT = 21, KEY_RIGHT = 22;
    private static final int AXIS_X = 0, AXIS_Y = 1, AXIS_Z = 11, AXIS_RZ = 14;

    private static final int BUTTON = 0, STICK = 1, DPAD = 2, MAX = 24;
    private static final int SHAPE_ROUND = 0, SHAPE_SHOULDER = 1;
    private static final int NONE = -1, TOUCH = -2, TOGGLE = -3;   // a finger that holds no control, forwards its touch to the title, or holds the show / hide button

    // The layout in pixels (TouchControls.layout)
    private int n;
    private final int[] kind = new int[MAX], stick = new int[MAX], shape = new int[MAX], key = new int[MAX];
    private final float[] cx = new float[MAX], cy = new float[MAX], r = new float[MAX];
    private final String[] label = new String[MAX];
    private final boolean[] down = new boolean[MAX];
    private final boolean[] pad = new boolean[4];   // the D-pad's up, right, down, left
    private final float[] sticks = new float[4];    // the sticks' x and y, -1 to 1, y down
    private float tx, ty, tr;                       // the show / hide button
    private final SparseIntArray held = new SparseIntArray();   // pointer id -> control index, or TOUCH / TOGGLE
    private boolean shown = true, gamepad;
    private int toggleId = -1;
    private boolean toggleLong;
    /** What a long press on the show / hide button does (CorePanel opens on its Controls tab) */
    public Runnable openSettings;
    private final Runnable longPress = () -> { toggleLong = true; performHapticFeedback(HapticFeedbackConstants.LONG_PRESS); if (openSettings != null) openSettings.run(); };

    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG), line = new Paint(Paint.ANTI_ALIAS_FLAG), text = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final RectF rect = new RectF();

    public CoreControls(Context c) {
        super(c);
        line.setStyle(Paint.Style.STROKE);
        text.setTextAlign(Paint.Align.CENTER);
        text.setTypeface(Fonts.face(800));
        setHapticFeedbackEnabled(true);
        setVisibility(GONE);
        setContentDescription("On-screen controls");
        shown = CorePanelPrefs.controlsShown(c);
    }

    /** Whether a gamepad (a real device that is a gamepad or has sticks) is connected */
    public static boolean padConnected() {
        for (int id : InputDevice.getDeviceIds()) {
            InputDevice d = InputDevice.getDevice(id);
            if (d == null || d.isVirtual()) continue;
            int s = d.getSources();
            if ((s & InputDevice.SOURCE_GAMEPAD) == InputDevice.SOURCE_GAMEPAD || (s & InputDevice.SOURCE_JOYSTICK) == InputDevice.SOURCE_JOYSTICK) return true;
        }
        return false;
    }

    private int mode() { return CorePanelPrefs.controlsMode(getContext()); }

    private boolean button() { return CorePanelPrefs.controlsButton(getContext()); }

    private float opacity() { return CorePanelPrefs.controlsOpacity(getContext()) / 100f; }

    /** Whether the controls are drawn and take touches: not Off, not hidden by the button, and (Auto) no controller connected */
    private boolean active() { return mode() != OFF && (shown || !button()) && (mode() == ON || !gamepad); }

    /** Read the player's choices again and whether a controller is connected (the panel changed one, or the second's timer): the layout again when the size changed */
    public void refresh() {
        boolean was = active();
        gamepad = padConnected();
        shown = CorePanelPrefs.controlsShown(getContext());
        int vis = mode() == OFF || (!active() && !button()) ? GONE : VISIBLE;   // the button is there while the controls are hidden, so every touch of the title passes through this view
        if (was != active()) releaseAll();
        if (getVisibility() != vis) setVisibility(vis);
        layout(getWidth(), getHeight());
        invalidate();
    }

    // ---- Layout: in units of 1/135 inch, scaled by the player's size, anchored to the screen's sides and its bottom ----
    private int add(int k, int code, int s, int sh, float x, float y, float rad, String lb) {
        if (n >= MAX) return -1;
        kind[n] = k; key[n] = code; stick[n] = s; shape[n] = sh; cx[n] = x; cy[n] = y; r[n] = rad; label[n] = lb;
        return n++;
    }

    /** Pixels per layout unit: 1/135 inch from the screen's physical dpi, which is a dp on the phone the layout was tuned on; the dp when the screen reports a dpi far from its density */
    private float unit() {
        android.util.DisplayMetrics dm = getResources().getDisplayMetrics();
        float ppi = (dm.xdpi + dm.ydpi) / 2, u = ppi / 135f;
        return u > dm.density * 0.6f && u < dm.density * 1.6f ? u : dm.density;
    }

    @Override protected void onSizeChanged(int w, int h, int ow, int oh) { layout(w, h); }

    private void layout(int w, int h) {
        if (w <= 0 || h <= 0) return;
        float u = unit(), scale = CorePanelPrefs.controlsScale(getContext()) / 100f;
        float fit = Math.min(1f, h / u / 340f), d = u * scale * fit, m = 14 * u;   // on a short screen (under 340 units high) everything shrinks with it
        float y0 = Math.max(0, h - 380 * d), bh = h - y0;
        float bar = Math.max(0, (w - Math.min(w, h * 16f / 9f)) / 2f);   // the width of each letterbox bar, for a 16:9 picture
        float rStick = 60 * d, rRight = 54 * d, rPad = 50 * d, rFace = 25 * d, rSh = 25 * d, rSmall = 17 * d, rClick = 17 * d, off = 1.65f * rFace;
        n = 0;
        // Shoulders in the band's top corners, ZL / ZR outside, L / R inside, minus / plus next to them
        float shY = y0 + m + 0.7f * rSh;
        add(BUTTON, KEY_ZL, 0, SHAPE_SHOULDER, m + rSh, shY, rSh, "ZL");
        add(BUTTON, KEY_L, 0, SHAPE_SHOULDER, m + 3 * rSh + 10 * d, shY, rSh, "L");
        add(BUTTON, KEY_ZR, 0, SHAPE_SHOULDER, w - m - rSh, shY, rSh, "ZR");
        add(BUTTON, KEY_R, 0, SHAPE_SHOULDER, w - m - 3 * rSh - 10 * d, shY, rSh, "R");
        add(BUTTON, KEY_MINUS, 0, SHAPE_ROUND, m + 4 * rSh + 22 * d + rSmall, shY, rSmall, "−");
        add(BUTTON, KEY_PLUS, 0, SHAPE_ROUND, w - m - 4 * rSh - 22 * d - rSmall, shY, rSmall, "+");
        // Left: the stick high, the D-pad low, centred in the bar when it is wide enough
        float top = shY + rSh + 10 * d;
        float lx = Math.max(m + rStick, bar / 2), ly = Math.max(y0 + bh * 0.45f, top + rStick);
        add(STICK, 0, 0, SHAPE_ROUND, lx, ly, rStick, "");
        add(DPAD, 0, 0, SHAPE_ROUND, Math.max(m + rPad, bar / 2), h - m - rPad, rPad, "");
        float diag = (rStick + rClick + 6 * d) * 0.7071f;
        add(BUTTON, KEY_L3, 0, SHAPE_ROUND, lx + diag, ly + diag, rClick, "L3");
        // Right: the face buttons high (A right, B bottom, X top, Y left, as on a Switch), the right stick low
        float fx = Math.min(w - m - rFace - off, w - bar / 2), fy = ly;
        add(BUTTON, KEY_A, 0, SHAPE_ROUND, fx + off, fy, rFace, "A");
        add(BUTTON, KEY_B, 0, SHAPE_ROUND, fx, fy + off, rFace, "B");
        add(BUTTON, KEY_X, 0, SHAPE_ROUND, fx, fy - off, rFace, "X");
        add(BUTTON, KEY_Y, 0, SHAPE_ROUND, fx - off, fy, rFace, "Y");
        float rx = Math.min(w - m - rRight, w - bar / 2), ry = h - m - rRight;
        add(STICK, 0, 1, SHAPE_ROUND, rx, ry, rRight, "");
        float diagR = (rRight + rClick + 6 * d) * 0.7071f;
        add(BUTTON, KEY_R3, 0, SHAPE_ROUND, rx - diagR, ry - diagR, rClick, "R3");
        // Push apart what still overlaps (a large size on a small screen): the later control moves towards the middle
        for (int pass = 0; pass < 4; pass++)
            for (int j = 0; j < n; j++)
                for (int i = 0; i < j; i++) {
                    float dx = cx[j] - cx[i], dy = cy[j] - cy[i], need = r[i] + r[j] + 2 * d;
                    if (dx * dx + dy * dy >= need * need) continue;
                    float move = (float) Math.sqrt(Math.max(0, need * need - dy * dy)) - Math.abs(dx);
                    cx[j] += cx[j] < w / 2f ? move : -move;
                }
        tr = 10 * u; tx = w / 2f; ty = m + tr;   // small and faint (onDraw); its touch area is larger (onToggle)
    }

    // ---- Drawing (TouchControls.onDraw): glass in the leaf's dark green with a lime-cream rim; a held one fills with the kiwi's flesh green; a stick's thumb is the cream core ----
    private static final int GLASS = 0xFF0E160F, RIM = 0xFFD4F06A, FLESH = 0xFF6DB02A, CORE = 0xFFF4EDCB, INK = 0xFF0F2008, PEEL = 0xFF8A5A2E;
    private static int argb(int rgb, int a) { return (a << 24) | (rgb & 0xFFFFFF); }
    private int alpha(float a) { return Math.max(0, Math.min(255, Math.round(255 * a * opacity()))); }

    @Override protected void onDraw(Canvas c) {
        float dp = getResources().getDisplayMetrics().density;
        line.setStrokeWidth(Math.max(1.5f, 1.6f * dp));
        boolean on = active();
        if (button()) {   // the show / hide button: a kiwi slice, mostly transparent over the game, fainter still while the controls are hidden
            float ta = on ? 1f : 0.6f;
            int a = Math.round(255 * 0.55f * ta);
            fill.setColor(argb(PEEL, a)); c.drawCircle(tx, ty, tr * 0.82f, fill);
            fill.setColor(argb(FLESH, a)); c.drawCircle(tx, ty, tr * 0.7f, fill);
            fill.setColor(argb(CORE, a)); c.drawCircle(tx, ty, tr * 0.28f, fill);
            line.setColor(argb(0xFF000000 | GLASS, a));
            if (!on) c.drawLine(tx - tr * 0.8f, ty + tr * 0.8f, tx + tr * 0.8f, ty - tr * 0.8f, line);
        }
        if (!on) return;
        for (int i = 0; i < n; i++) {
            boolean held = down[i];
            fill.setColor(held ? argb(FLESH, alpha(0.9f)) : argb(GLASS, alpha(0.5f)));
            line.setColor(held ? argb(RIM, alpha(1f)) : argb(RIM, alpha(0.55f)));
            if (kind[i] == STICK) drawStick(c, i);
            else if (kind[i] == DPAD) drawDpad(c, i);
            else {
                if (shape[i] == SHAPE_SHOULDER) {
                    rect.set(cx[i] - r[i], cy[i] - r[i] * 0.62f, cx[i] + r[i], cy[i] + r[i] * 0.62f);
                    c.drawRoundRect(rect, r[i] * 0.5f, r[i] * 0.5f, fill);
                    c.drawRoundRect(rect, r[i] * 0.5f, r[i] * 0.5f, line);
                } else {
                    c.drawCircle(cx[i], cy[i], r[i], fill);
                    c.drawCircle(cx[i], cy[i], r[i], line);
                }
                text.setColor(held ? argb(INK, alpha(1f)) : argb(CORE, alpha(1f)));
                text.setTextSize(r[i] * (label[i].length() > 1 ? 0.72f : 0.95f));
                c.drawText(label[i], cx[i], cy[i] - (text.descent() + text.ascent()) / 2, text);
            }
        }
    }

    private void drawStick(Canvas c, int i) {
        float sx = sticks[2 * stick[i]], sy = sticks[2 * stick[i] + 1];
        boolean held = sx != 0 || sy != 0;
        fill.setColor(argb(GLASS, alpha(0.42f)));
        c.drawCircle(cx[i], cy[i], r[i], fill);
        line.setColor(argb(RIM, alpha(0.4f)));
        c.drawCircle(cx[i], cy[i], r[i], line);
        float k = r[i] * 0.55f, kx = cx[i] + sx * k, ky = cy[i] + sy * k;
        fill.setColor(held ? argb(RIM, alpha(0.95f)) : argb(CORE, alpha(0.8f)));   // the cream core, lime while it is moved
        c.drawCircle(kx, ky, r[i] * 0.45f, fill);
        line.setColor(argb(FLESH, alpha(1f)));
        c.drawCircle(kx, ky, r[i] * 0.45f, line);
    }

    private void drawDpad(Canvas c, int i) {
        float x = cx[i], y = cy[i], rr = r[i], w = rr * 0.36f;
        fill.setColor(argb(GLASS, alpha(0.42f)));
        c.drawCircle(x, y, rr, fill);
        line.setColor(argb(RIM, alpha(0.4f)));
        c.drawCircle(x, y, rr, line);
        for (int k = 0; k < 4; k++) {   // up, right, down, left
            path.reset();
            // a triangle pointing away from the centre, rotated a quarter turn per direction
            float[] pts = {0, -rr * 0.82f, w, -rr * 0.38f, -w, -rr * 0.38f};
            for (int j = 0; j < 6; j += 2) {
                float px = pts[j], py = pts[j + 1];
                for (int t = 0; t < k; t++) { float q = px; px = -py; py = q; }
                if (j == 0) path.moveTo(x + px, y + py); else path.lineTo(x + px, y + py);
            }
            path.close();
            fill.setColor(pad[k] ? argb(FLESH, alpha(1f)) : argb(CORE, alpha(0.55f)));
            c.drawPath(path, fill);
        }
    }

    // ---- Touches ----
    private boolean onToggle(float x, float y) { float dx = x - tx, dy = y - ty, g = tr * 2.4f; return button() && dx * dx + dy * dy <= g * g; }   // 24 units: a 48 dp target

    @Override public boolean onTouchEvent(MotionEvent e) {
        int act = e.getActionMasked(), idx = e.getActionIndex();
        switch (act) {
            case MotionEvent.ACTION_DOWN:
            case MotionEvent.ACTION_POINTER_DOWN:
                press(e.getPointerId(idx), e.getX(idx), e.getY(idx));
                break;
            case MotionEvent.ACTION_MOVE:
                for (int i = 0; i < e.getPointerCount(); i++) move(e.getPointerId(i), e.getX(i), e.getY(i));
                break;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_POINTER_UP:
                lift(e.getPointerId(idx), e.getX(idx), e.getY(idx));
                break;
            case MotionEvent.ACTION_CANCEL:
                releaseAll();
                break;
            default:
                break;
        }
        invalidate();
        return true;
    }

    private void tick() { if (CorePanelPrefs.controlsHaptics(getContext())) performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP); }

    private void press(int id, float x, float y) {
        if (toggleId < 0 && onToggle(x, y)) {
            toggleId = id;
            toggleLong = false;
            held.put(id, TOGGLE);
            postDelayed(longPress, 600);
            tick();
            return;
        }
        if (active()) {
            for (int i = 0; i < n; i++) {
                if (!hit(i, x, y)) continue;
                held.put(id, i);
                if (kind[i] == BUTTON) setKey(i, true);
                else if (kind[i] == DPAD) aim(i, x, y);
                else push(i, x, y);
                return;
            }
        }
        held.put(id, TOUCH);   // no control: the title's touchscreen
        ExtNative.input(ExtNative.TOUCH, 0, id, 0, x, y);
    }

    private boolean hit(int i, float x, float y) {
        float dx = x - cx[i], dy = y - cy[i];
        if (kind[i] == STICK) return dx * dx + dy * dy <= (r[i] * 1.4f) * (r[i] * 1.4f);
        if (kind[i] == DPAD) return dx * dx + dy * dy <= (r[i] * 1.2f) * (r[i] * 1.2f);
        if (shape[i] == SHAPE_SHOULDER) return Math.abs(dx) <= r[i] * 1.1f && Math.abs(dy) <= r[i] * 0.62f + 8;
        return dx * dx + dy * dy <= (r[i] * 1.15f) * (r[i] * 1.15f);
    }

    private void move(int id, float x, float y) {
        int h = held.get(id, NONE);
        if (h == TOUCH) ExtNative.input(ExtNative.TOUCH, 0, id, 2, x, y);
        else if (h >= 0 && h < n) {
            if (kind[h] == DPAD) aim(h, x, y);
            else if (kind[h] == STICK) push(h, x, y);
        }
    }

    private void lift(int id, float x, float y) {
        int h = held.get(id, NONE);
        held.delete(id);
        if (h == TOUCH) ExtNative.input(ExtNative.TOUCH, 0, id, 1, x, y);
        else if (h == TOGGLE) {
            removeCallbacks(longPress);
            toggleId = -1;
            if (!toggleLong) {   // a tap: the controls show or hide (kept)
                shown = !shown;
                CorePanelPrefs.controlsShown(getContext(), shown);
                if (!active()) releaseControls();
            }
        } else if (h >= 0 && h < n) {
            if (kind[h] == BUTTON) setKey(h, false);
            else if (kind[h] == DPAD) setPad(false, false, false, false);
            else send(h, 0f, 0f);
        }
    }

    /** Lets go of everything held (the controls hid, the panel opened, a gesture was cancelled) */
    public void releaseAll() {
        for (int i = 0; i < held.size(); i++) {
            int id = held.keyAt(i), h = held.valueAt(i);
            if (h == TOUCH) ExtNative.input(ExtNative.TOUCH, 0, id, 1, 0, 0);
        }
        held.clear();
        removeCallbacks(longPress);
        toggleId = -1;
        releaseControls();
    }

    private void releaseControls() {
        for (int i = 0; i < n; i++) {
            if (kind[i] == BUTTON) setKey(i, false);
            else if (kind[i] == STICK) send(i, 0f, 0f);
        }
        setPad(false, false, false, false);
        invalidate();
    }

    private void setKey(int i, boolean on) {
        if (down[i] == on) return;
        down[i] = on;
        if (on) tick();
        ExtNative.input(ExtNative.KEY, 0, key[i], on ? 1 : 0, 0f, 0f);
    }

    /** The D-pad from the touch's direction: a side is on past 38 % of the way out that way, so two sides give a diagonal; the centre holds nothing */
    private void aim(int i, float x, float y) {
        float dx = x - cx[i], dy = y - cy[i], d = (float) Math.hypot(dx, dy);
        if (d < r[i] * 0.22f) { setPad(false, false, false, false); return; }
        float ux = dx / d, uy = dy / d;
        setPad(uy < -0.38f, ux > 0.38f, uy > 0.38f, ux < -0.38f);
    }

    private void setPad(boolean up, boolean right, boolean downKey, boolean left) {
        boolean[] want = {up, right, downKey, left};
        int[] keys = {KEY_UP, KEY_RIGHT, KEY_DOWN, KEY_LEFT};
        for (int k = 0; k < 4; k++) {
            if (pad[k] == want[k]) continue;
            pad[k] = want[k];
            if (want[k]) tick();
            ExtNative.input(ExtNative.KEY, 0, keys[k], want[k] ? 1 : 0, 0f, 0f);
        }
        // the D-pad's own entry shows held through pad[]; nothing else to keep
    }

    /** The stick pushed toward the touch, as far as the touch is from its rest, at most all the way (y grows downwards) */
    private void push(int i, float x, float y) {
        float dx = (x - cx[i]) / r[i], dy = (y - cy[i]) / r[i], d = (float) Math.hypot(dx, dy);
        if (d > 1f) { dx /= d; dy /= d; }
        send(i, dx, dy);
    }

    private void send(int i, float x, float y) {
        int s = stick[i];
        if (sticks[2 * s] != x) { sticks[2 * s] = x; ExtNative.input(ExtNative.AXIS, 0, s == 0 ? AXIS_X : AXIS_Z, 0, x, 0f); }
        if (sticks[2 * s + 1] != y) { sticks[2 * s + 1] = y; ExtNative.input(ExtNative.AXIS, 0, s == 0 ? AXIS_Y : AXIS_RZ, 0, y, 0f); }
    }
}
