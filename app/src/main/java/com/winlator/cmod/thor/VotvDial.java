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
 * Fluted bakelite twist knob on a machined skirt, seen from above, with a printed scale. Twisting it by 12 degrees fires one step.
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

    private final android.graphics.Path flutes = new android.graphics.Path();

    /** Outline of the grip seen from above: round with scalloped finger flutes, turned by angle. */
    private android.graphics.Path fluted(float cx, float cy, float r, int n, float depth, float turn) {
        flutes.rewind();
        int pts = n * 16;
        for (int i = 0; i <= pts; i++) {
            double t = Math.PI * 2 * i / pts;
            // broad rounded lands, narrow smooth grooves between them
            double k = Math.pow(Math.max(0, Math.cos(n * (t + Math.toRadians(turn)))), 6);
            float rr = r * (1 - depth * (float) k);
            float x = cx + (float) Math.cos(t) * rr, y = cy + (float) Math.sin(t) * rr;
            if (i == 0) flutes.moveTo(x, y); else flutes.lineTo(x, y);
        }
        flutes.close();
        return flutes;
    }

    // Shaders depend only on size, so build them once instead of every frame while twisting.
    private Shader skirtShader, gripShader, rimShader, capShader;

    @Override protected void onSizeChanged(int w, int h, int ow, int oh) {
        float cx = w / 2f, cy = h / 2f;
        float r = Math.min(cx, cy) - theme.px(4);
        float grip = r * 0.84f * 0.80f;
        skirtShader = new android.graphics.SweepGradient(cx, cy,
                new int[]{0xff6f6860, 0xffb8afa3, 0xff5e5750, 0xff9a9187, 0xff4f4943, 0xffaea598, 0xff6f6860}, null);
        gripShader = new android.graphics.LinearGradient(cx, cy - grip, cx, cy + grip,
                0xff3b332e, 0xff120e0c, Shader.TileMode.CLAMP);
        rimShader = new android.graphics.LinearGradient(cx, cy - grip, cx, cy + grip,
                0xff7a6d63, 0xff050403, Shader.TileMode.CLAMP);
        capShader = new android.graphics.SweepGradient(cx, cy,
                new int[]{0xff2a2420, 0xff4d443d, 0xff1f1a17, 0xff433a34, 0xff2a2420}, null);
    }

    @Override protected void onDraw(Canvas c) {
        float cx = getWidth() / 2f, cy = getHeight() / 2f;
        float r = Math.min(cx, cy) - theme.px(4);
        // printed scale on the panel
        p.setStyle(Paint.Style.STROKE);
        p.setColor(VotvTheme.DIM);
        for (int i = 0; i < 30; i++) {
            double a = Math.toRadians(i * 12);
            float in = r * (i % 5 == 0 ? 0.88f : 0.93f);
            p.setStrokeWidth(theme.px(i % 5 == 0 ? 3 : 1.5f));
            c.drawLine(cx + (float) Math.cos(a) * in, cy + (float) Math.sin(a) * in,
                    cx + (float) Math.cos(a) * r, cy + (float) Math.sin(a) * r, p);
        }
        double pa = Math.toRadians(angle - 90);
        float pc = (float) Math.cos(pa), ps = (float) Math.sin(pa);

        // skirt: flat machined disc with a conical (brushed) sheen and a rotating index mark
        float skirt = r * 0.84f;
        float sh = theme.px(6);
        p.setStyle(Paint.Style.FILL);
        p.setColor(0x88000000);
        c.drawCircle(cx + sh * 0.5f, cy + sh, skirt, p);
        p.setShader(skirtShader);
        c.drawCircle(cx, cy, skirt, p);
        p.setShader(null);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(theme.px(2));
        p.setColor(0xff17130f);
        c.drawCircle(cx, cy, skirt - theme.px(1), p);
        p.setStrokeWidth(theme.px(1.5f));
        for (int i = 0; i < 20; i++) {
            double a = Math.toRadians(i * 18 + angle);
            p.setColor(0xcc2a241e);
            c.drawLine(cx + (float) Math.cos(a) * skirt * 0.88f, cy + (float) Math.sin(a) * skirt * 0.88f,
                    cx + (float) Math.cos(a) * skirt * 0.97f, cy + (float) Math.sin(a) * skirt * 0.97f, p);
        }
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeWidth(theme.px(6));
        p.setColor(0xff14100d);
        c.drawLine(cx + pc * skirt * 0.80f, cy + ps * skirt * 0.80f, cx + pc * skirt * 0.97f, cy + ps * skirt * 0.97f, p);
        p.setStrokeCap(Paint.Cap.BUTT);

        // fluted grip: dark bakelite, lit evenly from the top so it reads flat, not round
        float grip = skirt * 0.80f;
        p.setStyle(Paint.Style.FILL);
        p.setColor(0x99000000);
        c.drawPath(fluted(cx + sh * 0.35f, cy + sh * 0.7f, grip, 12, 0.12f, angle), p);
        android.graphics.Path g = fluted(cx, cy, grip, 12, 0.12f, angle);
        p.setShader(gripShader);
        c.drawPath(g, p);
        p.setShader(null);
        // rim light on the upper edge, shade on the lower edge
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(theme.px(2.5f));
        p.setShader(rimShader);
        c.drawPath(g, p);
        p.setShader(null);

        // top face: a flat, slightly recessed cap insert with brushed sheen
        float cap = grip * 0.70f;
        p.setStyle(Paint.Style.FILL);
        p.setShader(capShader);
        c.drawCircle(cx, cy, cap, p);
        p.setShader(null);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(theme.px(2));
        p.setColor(0xff0a0807);
        c.drawCircle(cx, cy, cap, p);
        p.setColor(0x55a8998c);
        p.setStrokeWidth(theme.px(1.5f));
        c.drawArc(cx - cap + theme.px(2), cy - cap + theme.px(2), cx + cap - theme.px(2), cy + cap - theme.px(2),
                200, 140, false, p);

        // engraved pointer across the cap and grip: dark groove, white paint fill
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeWidth(theme.px(10));
        p.setColor(0xff070505);
        c.drawLine(cx + pc * cap * 0.15f, cy + ps * cap * 0.15f, cx + pc * grip * 0.86f, cy + ps * grip * 0.86f, p);
        p.setStrokeWidth(theme.px(5.5f));
        p.setColor(0xffecebe4);
        c.drawLine(cx + pc * cap * 0.15f, cy + ps * cap * 0.15f, cx + pc * grip * 0.86f, cy + ps * grip * 0.86f, p);
        p.setStrokeCap(Paint.Cap.BUTT);
    }
}
