package hernandez.kiwinative.kiwi.ui;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.view.View;
import android.view.animation.LinearInterpolator;

/**
 * The app's kiwi (KiwiArt, the one of About and the shader screen) cut open once, for a short wait such as switching users
 * (hernandez.kiwinative.kiwi.users.ProfileButton): a clean cut runs down it, the inside shows, then the straight line fades and the slice rests upright.
 * Under reduced motion, or with the system's animations off, it is drawn open at once.
 */
public final class CrackingKiwi extends View {
    private static final long CUT_MS = 520, REVEAL_MS = 640;
    private final KiwiArt art = new KiwiArt();
    private ValueAnimator anim;
    private float cutT, reveal, deg;

    public CrackingKiwi(Context c) {
        super(c);
        setLayerType(LAYER_TYPE_SOFTWARE, null);   // the cut's clip, on every device (as CrackedKiwi's)
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        if (!Motion.on() || !ValueAnimator.areAnimatorsEnabled()) { cutT = 1; reveal = 1; deg = 0f; return; }
        anim = ValueAnimator.ofFloat(0f, 1f);
        anim.setDuration(CUT_MS + REVEAL_MS);
        anim.setInterpolator(new LinearInterpolator());
        anim.addUpdateListener(v -> {
            float ms = (float) v.getAnimatedValue() * (CUT_MS + REVEAL_MS);
            cutT = Math.min(1f, ms / CUT_MS);
            float t = Math.max(0f, (ms - CUT_MS) / REVEAL_MS);
            reveal = 1f - (1f - t) * (1f - t) * (1f - t);   // eases out: opens fast, settles calmly
            deg = 3.5f * (1f - reveal);
            invalidate();
        });
        anim.start();
    }

    @Override protected void onDetachedFromWindow() {
        if (anim != null) { anim.cancel(); anim = null; }
        super.onDetachedFromWindow();
    }

    @Override protected void onDraw(Canvas c) {
        float s = Math.min(getWidth(), getHeight()) / 108f;
        c.save();
        c.translate(getWidth() / 2f - 54 * s, getHeight() / 2f - 56 * s);
        c.scale(s, s);
        art.draw(c, cutT, reveal, deg, 255);
        c.restore();
    }
}
