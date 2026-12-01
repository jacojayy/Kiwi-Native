package hernandez.kiwinative.kiwi.ui;

import android.graphics.Canvas;
import android.graphics.Paint;

/**
 * The app's kiwi (the slice of res/drawable-nodpi/kiwi_sprite.png drawn in code: a peel ring, green flesh, a pale core and a ring of seeds, 108 units across).
 * A clean cut sweeps down the peel from the top and the inside shows: a kiwi is cut open, never cracked into halves. Drawn by PrepareCover while shaders are
 * prepared, by CrackedKiwi on About and the second display, by CrackingKiwi while users switch and by Crack when a kiwi of the background is tapped.
 * Coordinates are the drawable's 108 units; the caller scales.
 */
final class KiwiArt {
    private static final float CX = 54, CY = 54, R = 36, TOP = 18, BOTTOM = 92;
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG), line = new Paint(Paint.ANTI_ALIAS_FLAG), peel = new Paint(Paint.ANTI_ALIAS_FLAG);

    KiwiArt() {
        peel.setColor(0xFF8A5A2E);                       // the whole kiwi, before the cut shows what is inside
        line.setStyle(Paint.Style.STROKE);
        line.setStrokeJoin(Paint.Join.ROUND);
        line.setStrokeCap(Paint.Cap.ROUND);
    }

    /**
     * cutT: how far the cut has swept down the peel (0 to 1); reveal: how far the inside has taken over (0 to 1, the cut line fades with it); deg: the whole
     * kiwi's slight turn; alpha: the whole kiwi's (255: opaque, drawn without a layer)
     */
    void draw(Canvas c, float cutT, float reveal, float deg, int alpha) {
        int layer = alpha < 255 ? c.saveLayerAlpha(0, 0, 108, 108, Math.max(0, alpha)) : -1;
        c.save();
        c.rotate(deg, CX, CY);
        inside(c);
        float cut = TOP + (BOTTOM - TOP) * Math.max(0f, Math.min(1f, cutT));
        if (cut < BOTTOM) {   // the peel still covers what the cut has not reached, to the right of a straight edge
            c.save();
            c.clipRect(cut, TOP - R, 108, BOTTOM + R);
            c.drawCircle(CX, CY, R, peel);
            c.restore();
        }
        if (cutT > 0f && reveal < 1f) {   // the cut itself, fading as the inside shows
            line.setColor(0xFF5E3A17);
            line.setStrokeWidth(1.8f);
            line.setAlpha((int) (255 * (1 - Math.max(0f, Math.min(1f, reveal)))));
            c.drawLine(cut, TOP, cut, BOTTOM, line);
            line.setAlpha(255);
        }
        line.setColor(0xFF15150F);
        line.setStrokeWidth(2f);
        c.drawCircle(CX, CY, R, line);   // the outline
        c.restore();
        if (layer >= 0) c.restoreToCount(layer);
    }

    private void inside(Canvas c) {
        fill.setColor(0xFF2E6B1E); c.drawCircle(CX, CY, R - 3.4f, fill);          // the flesh's dark rim
        fill.setColor(0xFF6DB02A); c.drawCircle(CX, CY, R - 5.2f, fill);          // the flesh
        fill.setColor(0xFF9CD13A); c.drawCircle(CX, CY, 21, fill);                // its lighter heart
        line.setColor(0xFFD4F06A); line.setStrokeWidth(1.4f);
        for (int i = 0; i < 8; i++) {                                             // the light rays
            double a = i * Math.PI / 4;
            c.drawLine(CX + (float) Math.cos(a) * 14, CY + (float) Math.sin(a) * 14, CX + (float) Math.cos(a) * 27, CY + (float) Math.sin(a) * 27, line);
        }
        fill.setColor(0xFFF4EDCB); c.drawCircle(CX, CY, 11, fill);                // the core
        fill.setColor(0xFF15150F);
        for (int i = 0; i < 8; i++) {                                             // the seeds, between the rays
            double a = (i + 0.5) * Math.PI / 4;
            float x = CX + (float) Math.cos(a) * 17.5f, y = CY + (float) Math.sin(a) * 17.5f;
            c.save(); c.rotate((float) Math.toDegrees(a), x, y); c.drawOval(x - 2.4f, y - 1.2f, x + 2.4f, y + 1.2f, fill); c.restore();
        }
    }
}
