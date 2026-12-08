package com.yamaremo.kiosk;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.view.MotionEvent;
import android.view.View;

/**
 * Square curve editor for auto brightness, like "curves" in image editors.
 * X = room light (light sensor lux on a log scale, or camera reading 0-255), Y = screen brightness 1-100 %.
 * Two draggable points: left = dark room, right = bright room. Flat before the left point and after
 * the right one; a straight line between. The current room light is shown as a vertical marker.
 */
public class BrightnessCurve extends View {
    interface Listener { void onChange(); }

    boolean logX;        // light sensor: lux on a log scale
    float xMax = 255;    // right edge of the chart, in reading units
    float x1, y1, x2, y2; // the two points: reading, brightness %
    float now = -1;      // current reading, -1 = unknown
    int maxSide = 0;     // largest square in px (0 = 420 dp), so the page fits without scrolling
    String unit = "";    // shown next to the point values
    Listener listener;

    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF box = new RectF();
    private int dragging = 0; // 1 = left point, 2 = right point

    public BrightnessCurve(Context c) { super(c); }

    float d(float v) { return v * getResources().getDisplayMetrics().density; }

    @Override
    protected void onMeasure(int wSpec, int hSpec) {
        int w = MeasureSpec.getSize(wSpec);
        int side = (int) Math.min(w, maxSide > 0 ? maxSide : d(420));
        // square chart; centred when given a fixed width, otherwise just the square (e.g. beside the test panel)
        setMeasuredDimension(MeasureSpec.getMode(wSpec) == MeasureSpec.EXACTLY ? w : side, side);
    }

    // reading <-> 0..1
    float nx(float v) {
        float f = logX ? (float) (Math.log1p(Math.max(0, v)) / Math.log1p(xMax)) : v / xMax;
        return Math.max(0, Math.min(1, f));
    }

    float vx(float f) {
        f = Math.max(0, Math.min(1, f));
        return logX ? (float) Math.expm1(f * Math.log1p(xMax)) : f * xMax;
    }

    float px(float v) { return box.left + nx(v) * box.width(); }
    float py(float pct) { return box.bottom - (pct - 1) / 99f * box.height(); }

    @Override
    protected void onDraw(Canvas c) {
        float side = getHeight();
        float pad = d(22);
        float left = (getWidth() - side) / 2f;
        box.set(left + pad + d(26), pad, left + side - pad, side - pad - d(22));

        // background and grid
        p.setStyle(Paint.Style.FILL);
        p.setColor(0xFF161616);
        c.drawRoundRect(box, d(10), d(10), p);
        p.setColor(0xFF2C2C2C);
        p.setStrokeWidth(d(1));
        for (int i = 1; i < 4; i++) {
            float gx = box.left + box.width() * i / 4f, gy = box.top + box.height() * i / 4f;
            c.drawLine(gx, box.top, gx, box.bottom, p);
            c.drawLine(box.left, gy, box.right, gy, p);
        }

        // axis labels
        p.setColor(MainActivity.C_DIM);
        p.setTextSize(d(14));
        p.setTypeface(Fonts.regular);
        p.setTextAlign(Paint.Align.LEFT);
        c.drawText("dark room", box.left, box.bottom + d(18), p);
        p.setTextAlign(Paint.Align.RIGHT);
        c.drawText("bright room", box.right, box.bottom + d(18), p);
        c.drawText("100%", box.left - d(4), box.top + d(12), p);
        c.drawText("1%", box.left - d(4), box.bottom, p);

        // current room light
        if (now >= 0) {
            float x = px(now);
            p.setColor(0xFF555555);
            p.setStrokeWidth(d(2));
            c.drawLine(x, box.top, x, box.bottom, p);
        }

        // the curve: flat, line between the points, flat
        Path path = new Path();
        path.moveTo(box.left, py(y1));
        path.lineTo(px(x1), py(y1));
        path.lineTo(px(x2), py(y2));
        path.lineTo(box.right, py(y2));
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(d(4));
        p.setColor(MainActivity.C_TEXT);
        c.drawPath(path, p);

        // the dot where the room is now
        if (now >= 0) {
            p.setStyle(Paint.Style.FILL);
            p.setColor(MainActivity.C_TEXT);
            c.drawCircle(px(now), py(valueAt(now)), d(7), p);
        }

        // draggable points
        p.setStyle(Paint.Style.FILL);
        for (int i = 1; i <= 2; i++) {
            float hx = px(i == 1 ? x1 : x2), hy = py(i == 1 ? y1 : y2);
            p.setColor(dragging == i ? 0xFFFFFFFF : MainActivity.C_ACCENT);
            c.drawCircle(hx, hy, d(dragging == i ? 18 : 15), p);
        }
        // values of the point being dragged
        if (dragging != 0) {
            float hx = px(dragging == 1 ? x1 : x2), hy = py(dragging == 1 ? y1 : y2);
            String t = Math.round(dragging == 1 ? x1 : x2) + unit + " \u2192 " + Math.round(dragging == 1 ? y1 : y2) + " %";
            p.setTextSize(d(17));
            p.setTypeface(Fonts.bold);
            p.setTextAlign(Paint.Align.CENTER);
            float tw = p.measureText(t) / 2 + d(8);
            float tx = Math.max(box.left + tw, Math.min(box.right - tw, hx));
            float ty = hy - d(30) < box.top + d(20) ? hy + d(44) : hy - d(30);
            p.setColor(0xE0000000);
            c.drawRoundRect(new RectF(tx - tw, ty - d(20), tx + tw, ty + d(8)), d(6), d(6), p);
            p.setColor(MainActivity.C_TEXT);
            c.drawText(t, tx, ty, p);
        }
    }

    /** 0 at or left of the dark-room point, 1 at or right of the bright one. */
    float levelAt(float v) {
        float n = nx(v), a = nx(x1), b = nx(x2);
        if (n <= a) return 0;
        if (n >= b) return 1;
        return (n - a) / (b - a);
    }

    /** Brightness % the curve gives for a reading. */
    float valueAt(float v) {
        float n = nx(v), a = nx(x1), b = nx(x2);
        if (n <= a) return y1;
        if (n >= b) return y2;
        return y1 + (y2 - y1) * (n - a) / (b - a);
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        float x = e.getX(), y = e.getY();
        switch (e.getActionMasked()) {
        case MotionEvent.ACTION_DOWN: {
            float d1 = dist(x, y, px(x1), py(y1)), d2 = dist(x, y, px(x2), py(y2));
            dragging = Math.min(d1, d2) > d(56) ? 0 : (d1 <= d2 ? 1 : 2);
            if (dragging == 0) return false;
            getParent().requestDisallowInterceptTouchEvent(true); // the settings page must not scroll
            invalidate();
            return true;
        }
        case MotionEvent.ACTION_MOVE: {
            if (dragging == 0) return false;
            float f = (x - box.left) / box.width();
            float pct = 1 + 99 * (box.bottom - y) / box.height();
            pct = Math.max(1, Math.min(100, Math.round(pct)));
            if (dragging == 1) { x1 = Math.round(vx(Math.min(f, nx(x2) - 0.05f))); y1 = pct; }
            else { x2 = Math.round(vx(Math.max(f, nx(x1) + 0.05f))); y2 = pct; }
            if (listener != null) listener.onChange();
            invalidate();
            return true;
        }
        case MotionEvent.ACTION_UP:
        case MotionEvent.ACTION_CANCEL:
            dragging = 0;
            invalidate();
            return true;
        }
        return false;
    }

    private static float dist(float ax, float ay, float bx, float by) {
        return (float) Math.hypot(ax - bx, ay - by);
    }
}
