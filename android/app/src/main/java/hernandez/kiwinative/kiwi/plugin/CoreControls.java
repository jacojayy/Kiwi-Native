package hernandez.kiwinative.kiwi.plugin;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.util.SparseIntArray;
import android.view.InputDevice;
import android.view.MotionEvent;
import android.view.View;

import java.util.ArrayList;
import java.util.List;

import hernandez.kiwinative.kiwi.ingame.Look;

/**
 * Kiwi Core's on-screen controls over the title: the Switch's buttons (A B X Y, L R ZL ZR, Minus Plus, the stick buttons), a D-pad and two sticks, drawn in the panel's colours
 * and sent to the library as the key and axis values a real controller sends (ExtNative.input). A touch that lands on no control goes to the title as its touchscreen, as it
 * does with the controls off. Each finger holds the control it landed on until it lifts, so several controls work at once. Nothing is stored here: the mode and the opacity
 * are CorePanelPrefs'.
 */
public final class CoreControls extends View {
    /** Auto shows them while no controller is connected */
    public static final int AUTO = 0, ON = 1, OFF = 2;
    private static final String[] MODES = {"Auto", "On", "Off"};
    public static String[] modes() { return MODES.clone(); }

    // Android's key codes of the buttons (ExtNative's library maps them: A and B are the console's B and A, X and Y its Y and X)
    private static final int KEY_B = 96, KEY_A = 97, KEY_Y = 99, KEY_X = 100, KEY_L = 102, KEY_R = 103, KEY_ZL = 104, KEY_ZR = 105, KEY_L3 = 106, KEY_R3 = 107,
            KEY_PLUS = 108, KEY_MINUS = 109, KEY_UP = 19, KEY_DOWN = 20, KEY_LEFT = 21, KEY_RIGHT = 22;
    private static final int AXIS_X = 0, AXIS_Y = 1, AXIS_Z = 11, AXIS_RZ = 14;

    /** One round or pill-shaped button */
    private static final class Btn {
        final String label;
        final int key;
        final boolean pill;
        float cx, cy, r, w, h;   // a round button: centre and radius; a pill: centre and size
        boolean down;
        Btn(String label, int key, boolean pill) { this.label = label; this.key = key; this.pill = pill; }
        boolean hit(float x, float y) {
            if (pill) return Math.abs(x - cx) <= w / 2 + 8 && Math.abs(y - cy) <= h / 2 + 8;
            float dx = x - cx, dy = y - cy;
            return dx * dx + dy * dy <= (r * 1.15f) * (r * 1.15f);
        }
    }

    /** The D-pad: four keys from the direction of the touch, both at a diagonal */
    private static final class Pad {
        float cx, cy, r;
        boolean up, down, left, right;
    }

    /** A stick: where it rests and how far it is pushed (-1 to 1; y grows downwards, as Android's axes) */
    private static final class Stick {
        float cx, cy, r, x, y;
        final int axisX, axisY;
        Stick(int ax, int ay) { axisX = ax; axisY = ay; }
    }

    private static final int NONE = -1, TOUCH = -2;   // a finger that holds no control, or forwards its touch to the title
    private final List<Btn> buttons = new ArrayList<>();
    private final Pad pad = new Pad();
    private final Stick left = new Stick(AXIS_X, AXIS_Y), right = new Stick(AXIS_Z, AXIS_RZ);
    private final SparseIntArray held = new SparseIntArray();   // pointer id -> button index, PAD, LEFT, RIGHT or TOUCH
    private static final int PAD = 1000, LEFT = 1001, RIGHT = 1002;
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG), ring = new Paint(Paint.ANTI_ALIAS_FLAG), text = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();
    private final float dp;

    public CoreControls(Context c) {
        super(c);
        dp = c.getResources().getDisplayMetrics().density;
        ring.setStyle(Paint.Style.STROKE);
        ring.setStrokeWidth(Math.max(1f, 1.5f * dp));
        text.setTypeface(Typeface.DEFAULT_BOLD);
        text.setTextAlign(Paint.Align.CENTER);
        // Switch layout: the left stick over the D-pad, the buttons over the right stick; the shoulders at the corners, Minus and Plus at the top
        buttons.add(new Btn("A", KEY_A, false));
        buttons.add(new Btn("B", KEY_B, false));
        buttons.add(new Btn("X", KEY_X, false));
        buttons.add(new Btn("Y", KEY_Y, false));
        buttons.add(new Btn("L", KEY_L, true));
        buttons.add(new Btn("ZL", KEY_ZL, true));
        buttons.add(new Btn("R", KEY_R, true));
        buttons.add(new Btn("ZR", KEY_ZR, true));
        buttons.add(new Btn("−", KEY_MINUS, true));
        buttons.add(new Btn("+", KEY_PLUS, true));
        buttons.add(new Btn("L3", KEY_L3, false));
        buttons.add(new Btn("R3", KEY_R3, false));
        setVisibility(GONE);
        setContentDescription("On-screen controls");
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

    /** Shown or hidden by the player's mode (CorePanelPrefs.controlsMode) and whether a controller is connected; whatever was held is let go when they hide */
    public void refresh() {
        int mode = CorePanelPrefs.controlsMode(getContext());
        boolean show = mode == ON || (mode == AUTO && !padConnected());
        if (!show) releaseAll();
        int vis = show ? VISIBLE : GONE;
        if (getVisibility() != vis) setVisibility(vis);
        setAlpha(CorePanelPrefs.controlsOpacity(getContext()) / 100f);
    }

    @Override protected void onSizeChanged(int w, int h, int ow, int oh) {
        float d = dp;
        float side = 16 * d;
        left.r = 50 * d;
        left.cx = side + 56 * d;
        left.cy = h * 0.43f;
        pad.r = 56 * d;
        pad.cx = side + 74 * d;
        pad.cy = Math.min(h - 62 * d, left.cy + left.r + 22 * d + pad.r);
        right.r = 46 * d;
        right.cx = w - side - 74 * d;
        right.cy = Math.min(h - 56 * d, h * 0.43f + 38 * d + 52 * d + right.r);
        float bx = w - side - 74 * d, by = h * 0.43f - 4 * d, o = 38 * d, br = 27 * d;
        place(0, bx + o, by, br);   // A, east
        place(1, bx, by + o, br);   // B, south
        place(2, bx, by - o, br);   // X, north
        place(3, bx - o, by, br);   // Y, west
        pill(4, side + 34 * d, 22 * d, 68 * d, 34 * d);        // L
        pill(5, side + 34 * d + 76 * d, 22 * d, 68 * d, 34 * d);   // ZL
        pill(6, w - side - 34 * d, 22 * d, 68 * d, 34 * d);    // R
        pill(7, w - side - 34 * d - 76 * d, 22 * d, 68 * d, 34 * d);   // ZR
        pill(8, w / 2f - 40 * d, 22 * d, 56 * d, 30 * d);      // Minus
        pill(9, w / 2f + 40 * d, 22 * d, 56 * d, 30 * d);      // Plus
        place(10, left.cx + left.r * 0.95f, left.cy - left.r * 0.95f, 16 * d);   // L3, at the left stick's corner
        place(11, right.cx - right.r * 0.95f, right.cy - right.r * 0.95f, 16 * d);   // R3
    }

    private void place(int i, float cx, float cy, float r) { Btn b = buttons.get(i); b.cx = cx; b.cy = cy; b.r = r; }

    private void pill(int i, float cx, float cy, float w, float h) { Btn b = buttons.get(i); b.cx = cx; b.cy = cy; b.w = w; b.h = h; }

    // ---- drawing ----

    @Override protected void onDraw(Canvas c) {
        for (Btn b : buttons) {
            boolean small = b.label.equals("L3") || b.label.equals("R3");
            fill.setColor(b.down ? Look.YELLOW : 0xCC16221A);
            ring.setColor(b.down ? Look.LIME : 0x66EEF8DC);
            text.setColor(b.down ? Look.ON_YELLOW : Look.TEXT);
            text.setTextSize((small ? 10 : b.pill ? 13 : 18) * dp);
            if (b.pill) {
                rect.set(b.cx - b.w / 2, b.cy - b.h / 2, b.cx + b.w / 2, b.cy + b.h / 2);
                c.drawRoundRect(rect, b.h / 2, b.h / 2, fill);
                c.drawRoundRect(rect, b.h / 2, b.h / 2, ring);
            } else {
                c.drawCircle(b.cx, b.cy, b.r, fill);
                c.drawCircle(b.cx, b.cy, b.r, ring);
            }
            c.drawText(b.label, b.cx, b.cy + text.getTextSize() * 0.35f, text);
        }
        drawPad(c);
        drawStick(c, left);
        drawStick(c, right);
    }

    private void drawPad(Canvas c) {
        float a = pad.r * 0.34f;   // the arms' half width
        fill.setColor(0xCC16221A);
        ring.setColor(0x66EEF8DC);
        rect.set(pad.cx - pad.r, pad.cy - a, pad.cx + pad.r, pad.cy + a);
        c.drawRoundRect(rect, a, a, fill);
        c.drawRoundRect(rect, a, a, ring);
        rect.set(pad.cx - a, pad.cy - pad.r, pad.cx + a, pad.cy + pad.r);
        c.drawRoundRect(rect, a, a, fill);
        c.drawRoundRect(rect, a, a, ring);
        fill.setColor(Look.YELLOW);
        float t = pad.r * 0.18f;
        if (pad.up) c.drawCircle(pad.cx, pad.cy - pad.r * 0.7f, t, fill);
        if (pad.down) c.drawCircle(pad.cx, pad.cy + pad.r * 0.7f, t, fill);
        if (pad.left) c.drawCircle(pad.cx - pad.r * 0.7f, pad.cy, t, fill);
        if (pad.right) c.drawCircle(pad.cx + pad.r * 0.7f, pad.cy, t, fill);
    }

    private void drawStick(Canvas c, Stick s) {
        fill.setColor(0x8816221A);
        ring.setColor(0x66EEF8DC);
        c.drawCircle(s.cx, s.cy, s.r, fill);
        c.drawCircle(s.cx, s.cy, s.r, ring);
        boolean on = s.x != 0 || s.y != 0;
        fill.setColor(on ? Look.YELLOW : 0xCC20331F);
        c.drawCircle(s.cx + s.x * s.r * 0.7f, s.cy + s.y * s.r * 0.7f, s.r * 0.44f, fill);
    }

    // ---- touches ----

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

    private void press(int id, float x, float y) {
        for (int i = 0; i < buttons.size(); i++) {
            Btn b = buttons.get(i);
            if (b.hit(x, y)) { held.put(id, i); setButton(b, true); return; }
        }
        if (inside(x, y, pad.cx, pad.cy, pad.r * 1.2f)) { held.put(id, PAD); aim(x, y); return; }
        if (inside(x, y, left.cx, left.cy, left.r * 1.4f)) { held.put(id, LEFT); push(left, x, y); return; }
        if (inside(x, y, right.cx, right.cy, right.r * 1.4f)) { held.put(id, RIGHT); push(right, x, y); return; }
        held.put(id, TOUCH);   // no control: the title's touchscreen
        ExtNative.input(ExtNative.TOUCH, 0, id, 0, x, y);
    }

    private void move(int id, float x, float y) {
        int h = held.get(id, NONE);
        if (h == PAD) aim(x, y);
        else if (h == LEFT) push(left, x, y);
        else if (h == RIGHT) push(right, x, y);
        else if (h == TOUCH) ExtNative.input(ExtNative.TOUCH, 0, id, 2, x, y);
    }

    private void lift(int id, float x, float y) {
        int h = held.get(id, NONE);
        held.delete(id);
        if (h >= 0 && h < buttons.size()) setButton(buttons.get(h), false);
        else if (h == PAD) setPad(false, false, false, false);
        else if (h == LEFT) release(left);
        else if (h == RIGHT) release(right);
        else if (h == TOUCH) ExtNative.input(ExtNative.TOUCH, 0, id, 1, x, y);
    }

    /** Lets go of everything held (the controls hid, the panel opened, a gesture was cancelled) */
    public void releaseAll() {
        for (int i = 0; i < held.size(); i++) {
            int id = held.keyAt(i), h = held.valueAt(i);
            if (h == TOUCH) ExtNative.input(ExtNative.TOUCH, 0, id, 1, 0, 0);
        }
        held.clear();
        for (Btn b : buttons) setButton(b, false);
        setPad(false, false, false, false);
        release(left);
        release(right);
        invalidate();
    }

    private static boolean inside(float x, float y, float cx, float cy, float r) { float dx = x - cx, dy = y - cy; return dx * dx + dy * dy <= r * r; }

    private void setButton(Btn b, boolean down) {
        if (b.down == down) return;
        b.down = down;
        ExtNative.input(ExtNative.KEY, 0, b.key, down ? 1 : 0, 0f, 0f);
    }

    /** The D-pad from the touch's direction: a side is on past 38 % of the way out that way, so two sides give a diagonal; the centre holds nothing */
    private void aim(float x, float y) {
        float dx = x - pad.cx, dy = y - pad.cy, d = (float) Math.hypot(dx, dy);
        if (d < pad.r * 0.22f) { setPad(false, false, false, false); return; }
        float cx = dx / d, cy = dy / d;
        setPad(cy < -0.38f, cy > 0.38f, cx < -0.38f, cx > 0.38f);
    }

    private void setPad(boolean up, boolean down, boolean l, boolean r) {
        if (pad.up != up) { pad.up = up; ExtNative.input(ExtNative.KEY, 0, KEY_UP, up ? 1 : 0, 0f, 0f); }
        if (pad.down != down) { pad.down = down; ExtNative.input(ExtNative.KEY, 0, KEY_DOWN, down ? 1 : 0, 0f, 0f); }
        if (pad.left != l) { pad.left = l; ExtNative.input(ExtNative.KEY, 0, KEY_LEFT, l ? 1 : 0, 0f, 0f); }
        if (pad.right != r) { pad.right = r; ExtNative.input(ExtNative.KEY, 0, KEY_RIGHT, r ? 1 : 0, 0f, 0f); }
    }

    /** The stick pushed toward the touch, as far as the touch is from its rest, at most all the way (y grows downwards) */
    private void push(Stick s, float x, float y) {
        float dx = (x - s.cx) / s.r, dy = (y - s.cy) / s.r, d = (float) Math.hypot(dx, dy);
        if (d > 1f) { dx /= d; dy /= d; }
        send(s, dx, dy);
    }

    private void release(Stick s) { send(s, 0f, 0f); }

    private void send(Stick s, float x, float y) {
        if (s.x != x) { s.x = x; ExtNative.input(ExtNative.AXIS, 0, s.axisX, 0, x, 0f); }
        if (s.y != y) { s.y = y; ExtNative.input(ExtNative.AXIS, 0, s.axisY, 0, y, 0f); }
    }
}
