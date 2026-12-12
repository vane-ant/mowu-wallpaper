package com.hoshi.wallpaper;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.MotionEvent;
import android.view.View;
import android.view.accessibility.AccessibilityEvent;

/** Minimal self-drawn switch so it shows up on every theme / OEM without drawable deps. */
public class Toggle extends View {
    public interface OnToggleListener { void onToggle(Toggle t, boolean checked); }

    private static final int TRACK_OFF = 0xFF3E4854;
    private static final int TRACK_ON = 0xFF8FD6C8;
    private static final int THUMB = 0xFFF4FAF8;

    private final Paint trackPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint thumbPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();
    private boolean checked;
    private OnToggleListener listener;

    public Toggle(Context c) {
        super(c);
        setClickable(true);
        setFocusable(true);
    }

    public void setChecked(boolean v) {
        if (checked != v) { checked = v; invalidate(); }
    }

    public boolean isChecked() { return checked; }

    public void setOnToggleListener(OnToggleListener l) { listener = l; }

    @Override protected void onMeasure(int widthSpec, int heightSpec) {
        float d = getResources().getDisplayMetrics().density;
        setMeasuredDimension(
                resolveSize((int) (d * 52), widthSpec),
                resolveSize((int) (d * 30), heightSpec));
    }

    @Override protected void onDraw(Canvas canvas) {
        float pad = getHeight() * 0.09f;
        float h = getHeight() - pad * 2f;
        float r = h / 2f;
        rect.set(pad, pad, getWidth() - pad, getHeight() - pad);
        trackPaint.setColor(checked ? TRACK_ON : TRACK_OFF);
        canvas.drawRoundRect(rect, r, r, trackPaint);
        float cx = checked ? rect.right - r : rect.left + r;
        float cy = getHeight() / 2f;
        float tr = r * (isPressed() ? 0.92f : 0.82f);
        thumbPaint.setColor(THUMB);
        canvas.drawCircle(cx, cy, tr, thumbPaint);
    }

    @Override public boolean performClick() {
        setPressed(false);
        checked = !checked;
        invalidate();
        if (listener != null) listener.onToggle(this, checked);
        sendAccessibilityEvent(AccessibilityEvent.TYPE_VIEW_CLICKED);
        return true;
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        int a = e.getAction();
        if (a == MotionEvent.ACTION_DOWN) {
            setPressed(true);
            invalidate();
            return true;
        }
        if (a == MotionEvent.ACTION_UP) {
            performClick();
            return true;
        }
        if (a == MotionEvent.ACTION_CANCEL) {
            setPressed(false);
            invalidate();
            return true;
        }
        return super.onTouchEvent(e);
    }
}
