package com.yamaremo.kiosk;

import android.content.Context;
import android.graphics.Canvas;
import android.view.MotionEvent;
import android.widget.FrameLayout;

/**
 * Holds the settings screen. An error anywhere inside it (measuring, layout, drawing, a tap)
 * is caught and reported instead of crashing the app, so settings (and Leave kiosk) stay reachable.
 */
class SafeFrame extends FrameLayout {
    interface OnError { void onError(Throwable t); }

    OnError onError;
    private boolean failed;

    SafeFrame(Context c) { super(c); }

    private void fail(Throwable t) {
        if (failed) return;
        failed = true;
        final Throwable e = t;
        post(new Runnable() { public void run() { if (onError != null) onError.onError(e); } });
    }

    @Override protected void onMeasure(int w, int h) {
        try { super.onMeasure(w, h); } catch (Throwable t) { setMeasuredDimension(MeasureSpec.getSize(w), MeasureSpec.getSize(h)); fail(t); }
    }

    @Override protected void onLayout(boolean changed, int l, int t, int r, int b) {
        try { super.onLayout(changed, l, t, r, b); } catch (Throwable e) { fail(e); }
    }

    @Override protected void dispatchDraw(Canvas c) {
        if (failed) return;
        try { super.dispatchDraw(c); } catch (Throwable e) { fail(e); }
    }

    @Override public boolean dispatchTouchEvent(MotionEvent ev) {
        if (failed) return true;
        try { return super.dispatchTouchEvent(ev); } catch (Throwable e) { fail(e); return true; }
    }
}
