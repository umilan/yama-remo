package com.yamaremo.kiosk;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;

/**
 * Checkbox in the app's colours instead of Holo blue: a white box, ticked with the yellow accent.
 * Pressed shows a faint fill, disabled is dimmed. Drawn in code so it looks the same on every Android.
 */
class CheckDrawable extends Drawable {
    private final float d;            // pixels per dp
    private final int boxColor, tickColor;
    private final Paint box = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint tick = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF r = new RectF();
    private final Path p = new Path();
    private boolean checked, pressed, enabled = true;

    CheckDrawable(float density, int boxColor, int tickColor) {
        d = density;
        this.boxColor = boxColor;
        this.tickColor = tickColor;
        box.setStyle(Paint.Style.STROKE);
        box.setStrokeWidth(2 * d);
        fill.setStyle(Paint.Style.FILL);
        tick.setStyle(Paint.Style.STROKE);
        tick.setStrokeWidth(4 * d);
        tick.setStrokeCap(Paint.Cap.ROUND);
        tick.setStrokeJoin(Paint.Join.ROUND);
    }

    @Override public int getIntrinsicWidth() { return Math.round(40 * d); }
    @Override public int getIntrinsicHeight() { return Math.round(40 * d); }
    @Override public boolean isStateful() { return true; }

    @Override protected boolean onStateChange(int[] state) {
        if (state == null) return false; // Android 4.2 passes null while the checkbox is being set up
        boolean c = false, pr = false, en = false;
        for (int s : state) {
            if (s == android.R.attr.state_checked) c = true;
            else if (s == android.R.attr.state_pressed) pr = true;
            else if (s == android.R.attr.state_enabled) en = true;
        }
        boolean changed = c != checked || pr != pressed || en != enabled;
        checked = c; pressed = pr; enabled = en;
        if (changed) invalidateSelf();
        return changed;
    }

    @Override public void draw(Canvas c) {
        android.graphics.Rect b = getBounds();
        float s = 24 * d, cx = b.exactCenterX(), cy = b.exactCenterY();
        r.set(cx - s / 2, cy - s / 2, cx + s / 2, cy + s / 2);
        int alpha = enabled ? 255 : 90;
        if (pressed) {
            fill.setColor(0x33FFFFFF);
            c.drawRoundRect(r, 4 * d, 4 * d, fill);
        }
        box.setColor(boxColor);
        box.setAlpha(alpha);
        c.drawRoundRect(r, 4 * d, 4 * d, box);
        if (checked) {
            p.reset();
            p.moveTo(r.left + s * 0.22f, r.top + s * 0.52f);
            p.lineTo(r.left + s * 0.42f, r.top + s * 0.72f);
            p.lineTo(r.left + s * 0.80f, r.top + s * 0.28f);
            tick.setColor(tickColor);
            tick.setAlpha(alpha);
            c.drawPath(p, tick);
        }
    }

    @Override public void setAlpha(int a) { }
    @Override public void setColorFilter(ColorFilter cf) { }
    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
}
