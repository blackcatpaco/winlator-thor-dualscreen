package com.winlator.cmod.thor;

import android.animation.ValueAnimator;
import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.animation.OvershootInterpolator;

/**
 * An old eight-way arcade joystick seen from above: black wedge base, red fire button in the corner,
 * rubber boot and a stick that leans the way you push it. Pushing it holds W/A/S/D (two at once on the
 * diagonals); the fire button is its own key.
 */
class StolasJoystick extends View {
    interface Listener {
        /** Called whenever the held direction changes; all false when the stick is let go. */
        void onDirection(boolean up, boolean down, boolean left, boolean right);
        void onFire(boolean down);
    }

    private static final float DEAD = 0.22f;   // of the throw: no direction inside this
    private final VotvTheme t;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private Listener listener;
    private String fireLabel = "PING";

    // stick lean, -1..1 on each axis (drawn), and the held 8-way sector (-1 = centred)
    private float sx, sy;
    private int sector = -1;
    private boolean fireDown;
    private int stickPointer = -1, firePointer = -1;
    private ValueAnimator spring;

    // geometry, set in onSizeChanged
    private float cx, cy, half, throwR, fireX, fireY, fireR;
    private Shader baseShader, topShader, bootShader;

    StolasJoystick(Context ctx, VotvTheme t) {
        super(ctx);
        this.t = t;
        setClickable(true);
        setContentDescription("Joystick: push to move the cursor, red button to ping");
    }

    void setListener(Listener l) { listener = l; }

    void setFireLabel(String s) { fireLabel = s; invalidate(); }

    @Override protected void onMeasure(int w, int h) {
        int ws = MeasureSpec.getSize(w), hs = MeasureSpec.getSize(h);
        int s = Math.min(ws, hs);
        if (MeasureSpec.getMode(w) == MeasureSpec.UNSPECIFIED) s = hs;
        if (MeasureSpec.getMode(h) == MeasureSpec.UNSPECIFIED) s = ws;
        setMeasuredDimension(MeasureSpec.getMode(w) == MeasureSpec.EXACTLY ? ws : s,
                MeasureSpec.getMode(h) == MeasureSpec.EXACTLY ? hs : s);
    }

    @Override protected void onSizeChanged(int w, int h, int ow, int oh) {
        half = Math.min(w, h) / 2f - t.px(6);
        cx = w / 2f;
        cy = h / 2f;
        throwR = half * 0.30f;
        fireR = half * 0.15f;
        fireX = cx - half * 0.68f;
        fireY = cy - half * 0.68f;
        baseShader = new LinearGradient(0, cy - half, 0, cy + half, 0xff3a3633, 0xff0d0c0b, Shader.TileMode.CLAMP);
        topShader = new LinearGradient(0, cy - half, 0, cy + half, 0xff2c2926, 0xff141210, Shader.TileMode.CLAMP);
        bootShader = new RadialGradient(cx, cy - half * 0.05f, half * 0.36f,
                new int[]{0xff2e2b29, 0xff1a1817, 0xff070606}, new float[]{0f, 0.7f, 1f}, Shader.TileMode.CLAMP);
    }

    // ------------------------------------------------------------------ input

    @SuppressLint("ClickableViewAccessibility")
    @Override public boolean onTouchEvent(MotionEvent e) {
        int idx = e.getActionIndex();
        int id = e.getPointerId(idx);
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
            case MotionEvent.ACTION_POINTER_DOWN: {
                float x = e.getX(idx), y = e.getY(idx);
                getParent().requestDisallowInterceptTouchEvent(true);
                if (firePointer < 0 && Math.hypot(x - fireX, y - fireY) < fireR * 1.5f) {
                    firePointer = id;
                    setFire(true);
                } else if (stickPointer < 0) {
                    stickPointer = id;
                    if (spring != null) spring.cancel();
                    lean(x, y);
                }
                return true;
            }
            case MotionEvent.ACTION_MOVE:
                for (int i = 0; i < e.getPointerCount(); i++) {
                    if (e.getPointerId(i) == stickPointer) lean(e.getX(i), e.getY(i));
                }
                return true;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_POINTER_UP:
            case MotionEvent.ACTION_CANCEL: {
                boolean all = e.getActionMasked() != MotionEvent.ACTION_POINTER_UP;
                if (all || id == firePointer) { if (firePointer >= 0) setFire(false); firePointer = -1; }
                if (all || id == stickPointer) { if (stickPointer >= 0) letGo(); stickPointer = -1; }
                return true;
            }
        }
        return super.onTouchEvent(e);
    }

    private void lean(float x, float y) {
        float dx = (x - cx) / throwR, dy = (y - cy) / throwR;
        float len = (float) Math.hypot(dx, dy);
        if (len > 1) { dx /= len; dy /= len; len = 1; }
        sx = dx;
        sy = dy;
        int s = -1;
        if (len >= DEAD) {
            double a = Math.toDegrees(Math.atan2(dy, dx));   // 0 = right, 90 = down
            s = (int) Math.round(((a + 360) % 360) / 45.0) % 8;
        }
        if (s != sector) {
            sector = s;
            performHapticFeedback(s < 0 ? HapticFeedbackConstants.CLOCK_TICK : HapticFeedbackConstants.KEYBOARD_TAP);
            fireDirection();
        }
        invalidate();
    }

    private void letGo() {
        if (sector != -1) { sector = -1; fireDirection(); }
        final float fx = sx, fy = sy;
        spring = ValueAnimator.ofFloat(1f, 0f);
        spring.setDuration(260);
        spring.setInterpolator(new OvershootInterpolator(3f));
        spring.addUpdateListener(a -> {
            float k = (float) a.getAnimatedValue();
            sx = fx * k;
            sy = fy * k;
            invalidate();
        });
        spring.start();
    }

    /** Sector 0 = right, 2 = down, 4 = left, 6 = up; odd sectors are the diagonals. */
    private void fireDirection() {
        if (listener == null) return;
        int s = sector;
        boolean right = s == 7 || s == 0 || s == 1;
        boolean down = s == 1 || s == 2 || s == 3;
        boolean left = s == 3 || s == 4 || s == 5;
        boolean up = s == 5 || s == 6 || s == 7;
        listener.onDirection(up, down, left, right);
    }

    private void setFire(boolean down) {
        fireDown = down;
        performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
        if (listener != null) listener.onFire(down);
        invalidate();
    }

    /** Lets go of everything, e.g. when the page is closed mid-push. */
    void release() {
        if (spring != null) spring.cancel();
        if (sector != -1) { sector = -1; fireDirection(); }
        if (fireDown) { fireDown = false; if (listener != null) listener.onFire(false); }
        stickPointer = firePointer = -1;
        sx = sy = 0;
        invalidate();
    }

    // ------------------------------------------------------------------ drawing

    @Override protected void onDraw(Canvas c) {
        if (half <= 0) return;
        float r = half * 0.16f;
        RectF base = new RectF(cx - half, cy - half, cx + half, cy + half);

        // drop shadow, then the wedge base: a lit bevel around a darker top face
        p.setStyle(Paint.Style.FILL);
        p.setColor(0x99000000);
        c.drawRoundRect(base.left + t.px(4), base.top + t.px(10), base.right + t.px(4), base.bottom + t.px(10), r, r, p);
        p.setShader(baseShader);
        c.drawRoundRect(base, r, r, p);
        p.setShader(null);
        float bev = half * 0.07f;
        RectF top = new RectF(base.left + bev, base.top + bev * 0.8f, base.right - bev, base.bottom - bev * 1.3f);
        p.setShader(topShader);
        c.drawRoundRect(top, r * 0.7f, r * 0.7f, p);
        p.setShader(null);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(t.px(2));
        p.setColor(0x55ffffff);
        c.drawLine(base.left + r, base.top + t.px(2), base.right - r, base.top + t.px(2), p);
        p.setColor(0xff000000);
        c.drawRoundRect(top, r * 0.7f, r * 0.7f, p);

        // printed direction marks around the boot; the held one glows amber
        p.setStyle(Paint.Style.FILL);
        float markR = half * 0.62f;
        for (int i = 0; i < 8; i++) {
            double a = Math.toRadians(i * 45);
            float mx = cx + (float) Math.cos(a) * markR, my = cy + (float) Math.sin(a) * markR;
            float sz = half * (i % 2 == 0 ? 0.07f : 0.045f);
            path.rewind();
            path.moveTo(mx + (float) Math.cos(a) * sz, my + (float) Math.sin(a) * sz);
            path.lineTo(mx + (float) Math.cos(a + 2.3) * sz, my + (float) Math.sin(a + 2.3) * sz);
            path.lineTo(mx + (float) Math.cos(a - 2.3) * sz, my + (float) Math.sin(a - 2.3) * sz);
            path.close();
            boolean on = i == sector;
            if (on) p.setShadowLayer(t.px(10), 0, 0, VotvTheme.AMBER);
            p.setColor(on ? VotvTheme.AMBER : 0xff5a4f44);
            c.drawPath(path, p);
            p.clearShadowLayer();
        }

        // corner screws and a worn orange stripe along the bottom edge
        float sr = t.px(5);
        t.screw(c, p, base.right - bev * 1.6f, base.top + bev * 1.6f, sr, 30);
        t.screw(c, p, base.left + bev * 1.6f, base.bottom - bev * 2.0f, sr, 75);
        t.screw(c, p, base.right - bev * 1.6f, base.bottom - bev * 2.0f, sr, 10);
        p.setStyle(Paint.Style.FILL);
        float stripeY = base.bottom - bev * 0.95f;
        int[] cols = {0xffe0761c, 0xffe8b21c, 0xffc2401c};
        for (int i = 0; i < cols.length; i++) {
            p.setColor(cols[i]);
            c.drawRect(base.left + r + i * t.px(1), stripeY + i * t.px(4), base.right - half * 0.62f, stripeY + i * t.px(4) + t.px(3), p);
        }
        p.setTypeface(t.mono);
        p.setTextSize(half * 0.075f);
        p.setColor(0xff8c8172);
        p.setTextAlign(Paint.Align.RIGHT);
        c.drawText("STOLAS-CX", base.right - bev * 1.2f, base.bottom - bev * 0.25f, p);
        p.setTextAlign(Paint.Align.LEFT);

        drawFire(c);

        // rubber boot: ridged dome that squashes toward the lean
        float leanX = sx * half * 0.05f, leanY = sy * half * 0.05f;
        float bootR = half * 0.36f;
        p.setStyle(Paint.Style.FILL);
        p.setColor(0x88000000);
        c.drawCircle(cx + t.px(3), cy + t.px(8), bootR, p);
        p.setShader(bootShader);
        c.drawCircle(cx + leanX * 0.5f, cy + leanY * 0.5f, bootR, p);
        p.setShader(null);
        p.setStyle(Paint.Style.STROKE);
        for (int i = 1; i <= 3; i++) {
            float rr = bootR * (1f - i * 0.2f);
            float k = i / 3f;
            p.setStrokeWidth(t.px(2.5f));
            p.setColor(0xff000000);
            c.drawCircle(cx + leanX * k, cy + leanY * k + t.px(1.5f), rr, p);
            p.setStrokeWidth(t.px(1.2f));
            p.setColor(0x40ffffff);
            c.drawArc(cx + leanX * k - rr, cy + leanY * k - rr, cx + leanX * k + rr, cy + leanY * k + rr, 200, 140, false, p);
        }

        // the stick: shaft from the boot to a knob that leans out with the push
        float kx = cx + sx * half * 0.34f, ky = cy + sy * half * 0.34f - half * 0.04f;
        float shaftW = half * 0.13f;
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeWidth(shaftW + t.px(4));
        p.setColor(0xff000000);
        c.drawLine(cx + leanX, cy + leanY, kx, ky, p);
        p.setStrokeWidth(shaftW);
        p.setShader(new LinearGradient(cx - shaftW, 0, cx + shaftW, 0, 0xff4a4643, 0xff151312, Shader.TileMode.CLAMP));
        c.drawLine(cx + leanX, cy + leanY, kx, ky, p);
        p.setShader(null);
        p.setStrokeCap(Paint.Cap.BUTT);
        // knob top, with grip rings and a highlight
        float knobR = half * 0.15f;
        p.setStyle(Paint.Style.FILL);
        p.setColor(0x99000000);
        c.drawCircle(kx + t.px(3), ky + t.px(6), knobR, p);
        p.setShader(new RadialGradient(kx - knobR * 0.35f, ky - knobR * 0.4f, knobR * 1.3f,
                new int[]{0xff5c5753, 0xff252220, 0xff0a0908}, new float[]{0f, 0.55f, 1f}, Shader.TileMode.CLAMP));
        c.drawCircle(kx, ky, knobR, p);
        p.setShader(null);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(t.px(1.5f));
        p.setColor(0x30ffffff);
        c.drawCircle(kx, ky, knobR * 0.62f, p);
        p.setColor(0xff000000);
        c.drawCircle(kx, ky, knobR, p);
    }

    private void drawFire(Canvas c) {
        float press = fireDown ? t.px(3) : 0;
        p.setStyle(Paint.Style.FILL);
        // collar
        p.setColor(0xff070606);
        c.drawCircle(fireX, fireY + t.px(3), fireR * 1.22f, p);
        p.setColor(0x99000000);
        c.drawCircle(fireX + t.px(2), fireY + t.px(6), fireR, p);
        // red dome
        p.setShader(new RadialGradient(fireX - fireR * 0.35f, fireY - fireR * 0.4f + press, fireR * 1.4f,
                new int[]{fireDown ? 0xffff8a70 : 0xffff6a50, 0xffd2261a, 0xff6e0c08}, new float[]{0f, 0.5f, 1f},
                Shader.TileMode.CLAMP));
        c.drawCircle(fireX, fireY + press, fireR, p);
        p.setShader(null);
        p.setColor(0x66ffffff);
        c.drawOval(fireX - fireR * 0.55f, fireY - fireR * 0.7f + press, fireX - fireR * 0.05f, fireY - fireR * 0.35f + press, p);
        if (fireDown) {
            p.setColor(0x40ff4a30);
            c.drawCircle(fireX, fireY + press, fireR * 1.5f, p);
        }
        p.setTypeface(t.mono);
        p.setTextAlign(Paint.Align.CENTER);
        p.setTextSize(half * 0.075f);
        p.setColor(0xffd8cfb4);
        c.drawText(fireLabel, fireX, fireY + fireR * 1.25f + half * 0.09f, p);
        p.setTextAlign(Paint.Align.LEFT);
    }

    @Override protected void onDetachedFromWindow() {
        release();
        super.onDetachedFromWindow();
    }
}
