package com.yamaremo.kiosk;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.View;

/** White vertical bar at the screen edge while the extra dim is dragged there (full = darkest). */
class EdgeDimBar extends View {
    boolean right;     // which edge
    float value;       // 0..1 of the maximum extra dim
    String label = "";
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF r = new RectF();

    EdgeDimBar(Context c) { super(c); }

    float d(float v) { return v * getResources().getDisplayMetrics().density; }

    @Override
    protected void onDraw(Canvas c) {
        float w = d(14), h = getHeight() * 0.6f, top = (getHeight() - h) / 2f;
        float x = right ? getWidth() - d(28) - w : d(28);
        r.set(x, top, x + w, top + h);
        p.setStyle(Paint.Style.FILL);
        p.setColor(0x40FFFFFF);
        c.drawRoundRect(r, w / 2, w / 2, p);
        // brightness-style: the filled part grows from the bottom and is what is left of the light,
        // so its top follows the finger (dragging down = darker = less filled)
        r.set(x, top + h - Math.max(w, h * (1 - value)), x + w, top + h);
        p.setColor(0xFFFFFFFF);
        c.drawRoundRect(r, w / 2, w / 2, p);
        p.setTextSize(d(22));
        p.setTypeface(Fonts.bold);
        p.setTextAlign(right ? Paint.Align.RIGHT : Paint.Align.LEFT);
        float tx = right ? x + w : x;
        c.drawText(label, tx, top - d(14), p);
        p.setTextSize(d(15));
        p.setTypeface(Fonts.regular);
        c.drawText("Extra dim", tx, top + h + d(26), p);
    }
}
