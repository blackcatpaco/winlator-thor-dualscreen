package com.winlator.cmod.thor;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.view.MotionEvent;
import android.view.View;

/**
 * Bakelite knob with a knurled skirt and printed scale. Twisting it by 12 degrees fires one step.
 */
class VotvDial extends View {
    interface OnStep { void onStep(int dir); }

    private static final float DEG_PER_STEP = 12f;
    private final VotvTheme theme;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private OnStep onStep;
    private float angle;      // drawn pointer angle
    private float lastTouch;  // finger angle at last event
    private float acc;

    VotvDial(Context ctx, VotvTheme theme) {
        super(ctx);
        this.theme = theme;
        setClickable(true);
    }

    void setOnStep(OnStep s) { onStep = s; }

    private float touchAngle(MotionEvent e) {
        return (float) Math.toDegrees(Math.atan2(e.getY() - getHeight() / 2f, e.getX() - getWidth() / 2f));
    }

    @SuppressLint("ClickableViewAccessibility")
    @Override public boolean onTouchEvent(MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                lastTouch = touchAngle(e);
                acc = 0;
                getParent().requestDisallowInterceptTouchEvent(true);
                return true;
            case MotionEvent.ACTION_MOVE: {
                float a = touchAngle(e);
                float d = a - lastTouch;
                if (d > 180) d -= 360;
                if (d < -180) d += 360;
                lastTouch = a;
                acc += d;
                angle += d;
                while (Math.abs(acc) >= DEG_PER_STEP) {
                    int dir = acc > 0 ? 1 : -1;
                    acc -= dir * DEG_PER_STEP;
                    VotvControls.tick(this);
                    if (onStep != null) onStep.onStep(dir);
                }
                invalidate();
                return true;
            }
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                return true;
        }
        return super.onTouchEvent(e);
    }

    /** Turn the drawn knob by one step (for the -/+ buttons). */
    void nudge(int dir) {
        angle += dir * DEG_PER_STEP;
        invalidate();
    }

    @Override protected void onDraw(Canvas c) {
        float cx = getWidth() / 2f, cy = getHeight() / 2f;
        float r = Math.min(cx, cy) - theme.px(4);
        // printed scale
        p.setStyle(Paint.Style.STROKE);
        p.setColor(VotvTheme.DIM);
        for (int i = 0; i < 30; i++) {
            double a = Math.toRadians(i * 12);
            float in = r * (i % 5 == 0 ? 0.86f : 0.91f);
            p.setStrokeWidth(theme.px(i % 5 == 0 ? 3 : 1.5f));
            c.drawLine(cx + (float) Math.cos(a) * in, cy + (float) Math.sin(a) * in,
                    cx + (float) Math.cos(a) * r, cy + (float) Math.sin(a) * r, p);
        }
        // knurled skirt
        float skirt = r * 0.80f;
        p.setStyle(Paint.Style.FILL);
        p.setShader(new RadialGradient(cx - skirt * 0.3f, cy - skirt * 0.3f, skirt * 1.4f,
                Color.parseColor("#3a3330"), Color.parseColor("#0c0a09"), Shader.TileMode.CLAMP));
        c.drawCircle(cx, cy, skirt, p);
        p.setShader(null);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(theme.px(2));
        p.setColor(Color.parseColor("#050404"));
        for (int i = 0; i < 48; i++) {
            double a = Math.toRadians(i * 7.5 + angle);
            c.drawLine(cx + (float) Math.cos(a) * skirt * 0.86f, cy + (float) Math.sin(a) * skirt * 0.86f,
                    cx + (float) Math.cos(a) * skirt, cy + (float) Math.sin(a) * skirt, p);
        }
        // cap
        float cap = skirt * 0.78f;
        p.setStyle(Paint.Style.FILL);
        p.setShader(new RadialGradient(cx - cap * 0.35f, cy - cap * 0.4f, cap * 1.3f,
                Color.parseColor("#5a4c44"), Color.parseColor("#17110e"), Shader.TileMode.CLAMP));
        c.drawCircle(cx, cy, cap, p);
        p.setShader(null);
        // pointer line
        double a = Math.toRadians(angle - 90);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeWidth(theme.px(7));
        p.setColor(Color.parseColor("#ecebe4"));
        c.drawLine(cx + (float) Math.cos(a) * cap * 0.25f, cy + (float) Math.sin(a) * cap * 0.25f,
                cx + (float) Math.cos(a) * cap * 0.92f, cy + (float) Math.sin(a) * cap * 0.92f, p);
        p.setStrokeCap(Paint.Cap.BUTT);
    }
}
