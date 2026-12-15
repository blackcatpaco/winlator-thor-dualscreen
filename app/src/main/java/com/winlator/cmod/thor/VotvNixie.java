package com.winlator.cmod.thor;

import android.content.Context;
import android.graphics.BlurMaskFilter;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.view.View;

/**
 * Nixie clock parts drawn from scratch: glass tubes with a hex anode mesh, the unlit cathode
 * stack showing through, a glowing digit and a bakelite socket; plus the neon colon bulbs.
 * Drawn in software so the blur glow works everywhere; it only redraws when a digit changes.
 */
final class VotvNixie {
    private VotvNixie() {}

    static final int GLOW = Color.parseColor("#ff6a10");
    static final int CORE = Color.parseColor("#ffd9a8");
    /** Tube width in design px; the colon uses it to line up with the digits. */
    static final float TUBE_W = 44;

    /** One tube, IN-14 style: tall clear glass, domed top with a sealed tip, wire cage inside. */
    static final class Tube extends View {
        private final VotvTheme t;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path glass = new Path();
        private final Path mesh = new Path();
        private float top, bottom, cageTop, cageBottom;
        private char digit = '0';
        private boolean bright = true;

        Tube(Context c, VotvTheme t) {
            super(c);
            this.t = t;
            setLayerType(LAYER_TYPE_SOFTWARE, null);   // BlurMaskFilter needs software
            p.setTypeface(t.nixie);
            p.setTextAlign(Paint.Align.CENTER);
        }

        void set(char d, boolean bright) {
            if (d == digit && bright == this.bright) return;
            digit = d;
            this.bright = bright;
            invalidate();
        }

        @Override protected void onSizeChanged(int w, int h, int ow, int oh) {
            float tip = h * 0.07f;            // sealed exhaust tip
            top = tip;
            bottom = h - t.px(12);            // stands on the clock's wooden plinth
            float r = w * 0.5f;
            glass.rewind();
            // cylinder with a full dome, rounded shoulders at the base
            // a tall, full dome: shoulders rise steeply and round over at the top
            float dome = w * 0.62f;
            glass.moveTo(0, top + dome);
            glass.cubicTo(0, top + dome * 0.25f, w * 0.18f, top, w / 2, top);
            glass.cubicTo(w * 0.82f, top, w, top + dome * 0.25f, w, top + dome);
            glass.lineTo(w, bottom - t.px(4));
            glass.quadTo(w, bottom, w - t.px(4), bottom);
            glass.lineTo(t.px(4), bottom);
            glass.quadTo(0, bottom, 0, bottom - t.px(4));
            glass.close();
            cageTop = top + w * 0.56f;
            cageBottom = bottom - h * 0.06f;
            // diamond wire mesh (the anode) across the cage
            mesh.rewind();
            float step = w * 0.16f;
            float left = w * 0.14f, right = w * 0.86f;
            for (float x = left - (cageBottom - cageTop); x < right; x += step) {
                mesh.moveTo(x, cageBottom);
                mesh.lineTo(x + (cageBottom - cageTop), cageTop);
                mesh.moveTo(x, cageTop);
                mesh.lineTo(x + (cageBottom - cageTop), cageBottom);
            }
        }

        @Override protected void onDraw(Canvas c) {
            float w = getWidth(), h = getHeight();
            int glow = bright ? GLOW : Color.parseColor("#c4581c");
            int core = bright ? CORE : Color.parseColor("#e8b48a");
            float left = w * 0.14f, right = w * 0.86f;

            // sealed tip on top of the dome: a short rounded nub with a swollen base
            p.setStyle(Paint.Style.FILL);
            p.setShader(new LinearGradient(w * 0.4f, 0, w * 0.6f, 0, Color.argb(170, 175, 165, 155), Color.argb(235, 240, 235, 225), Shader.TileMode.MIRROR));
            Path tipPath = new Path();
            tipPath.moveTo(w / 2 - w * 0.17f, top + t.px(3));
            tipPath.cubicTo(w / 2 - w * 0.10f, top - t.px(1), w / 2 - w * 0.07f, top * 0.5f, w / 2 - w * 0.06f, top * 0.3f);
            tipPath.quadTo(w / 2, -top * 0.1f, w / 2 + w * 0.06f, top * 0.3f);
            tipPath.cubicTo(w / 2 + w * 0.07f, top * 0.5f, w / 2 + w * 0.10f, top - t.px(1), w / 2 + w * 0.17f, top + t.px(3));
            tipPath.close();
            c.drawPath(tipPath, p);
            p.setShader(null);

            c.save();
            c.clipPath(glass);
            // clear glass: you see the dark housing through it, warmed around the digit
            p.setShader(new RadialGradient(w / 2, (cageTop + cageBottom) / 2, w * 0.95f,
                    Color.argb(bright ? 110 : 60, 255, 100, 30), Color.argb(25, 255, 230, 200), Shader.TileMode.CLAMP));
            c.drawRect(0, 0, w, h, p);
            p.setShader(null);

            // cage: mica spacer near the top, side rods, a wire across the bottom
            p.setColor(Color.argb(150, 200, 190, 175));
            c.drawRect(w * 0.08f, cageTop - t.px(5), w * 0.92f, cageTop - t.px(2), p);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(Math.max(1, t.px(1.4f)));
            p.setColor(Color.argb(170, 150, 140, 130));
            c.drawLine(left, cageTop - t.px(2), left, cageBottom, p);
            c.drawLine(right, cageTop - t.px(2), right, cageBottom, p);
            c.drawLine(left, cageBottom, right, cageBottom, p);

            // dome hardware: top mica disc seen edge-on, support wires up to it, getter flash
            float discY = top + w * 0.26f;
            p.setStyle(Paint.Style.FILL);
            p.setColor(Color.argb(130, 205, 195, 180));
            c.drawOval(w * 0.16f, discY - t.px(3), w * 0.84f, discY + t.px(3), p);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(Math.max(1, t.px(1.1f)));
            p.setColor(Color.argb(150, 150, 140, 130));
            c.drawLine(left, cageTop - t.px(5), w * 0.24f, discY, p);
            c.drawLine(right, cageTop - t.px(5), w * 0.76f, discY, p);
            c.drawLine(w / 2, cageTop - t.px(5), w / 2, discY, p);
            p.setStyle(Paint.Style.FILL);
            p.setShader(new RadialGradient(w / 2, top + t.px(2), w * 0.45f,
                    Color.argb(70, 200, 200, 210), Color.argb(0, 200, 200, 210), Shader.TileMode.CLAMP));
            c.drawRect(0, 0, w, discY, p);
            p.setShader(null);

            // unlit cathodes stacked behind the lit one
            p.setStrokeWidth(Math.max(1, t.px(1.1f)));
            p.setColor(Color.argb(80, 140, 110, 90));
            float size = (cageBottom - cageTop) * 0.92f;
            p.setTextSize(size);
            float ty = cageBottom - (cageBottom - cageTop) * 0.10f;
            for (char d : "1234567890".toCharArray()) if (d != digit) c.drawText(String.valueOf(d), w / 2, ty, p);

            // the lit digit: wide soft glow, tighter glow, hot core
            String ds = String.valueOf(digit);
            p.setStyle(Paint.Style.FILL_AND_STROKE);
            p.setColor(glow);
            p.setStrokeWidth(t.px(3));
            p.setMaskFilter(new BlurMaskFilter(t.px(9), BlurMaskFilter.Blur.NORMAL));
            c.drawText(ds, w / 2, ty, p);
            p.setStrokeWidth(t.px(1.5f));
            p.setMaskFilter(new BlurMaskFilter(t.px(3), BlurMaskFilter.Blur.NORMAL));
            c.drawText(ds, w / 2, ty, p);
            p.setMaskFilter(null);
            p.setStyle(Paint.Style.FILL);
            p.setColor(core);
            c.drawText(ds, w / 2, ty, p);

            // anode mesh in front of the digits
            c.save();
            c.clipRect(left, cageTop, right, cageBottom);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(Math.max(1, t.px(0.7f)));
            p.setColor(Color.argb(110, 70, 45, 30));
            c.drawPath(mesh, p);
            c.restore();

            // cylinder reflections: bright streak down the left, softer one on the right
            p.setStyle(Paint.Style.FILL);
            p.setShader(new LinearGradient(0, 0, w, 0,
                    new int[]{Color.argb(120, 255, 255, 255), Color.argb(10, 255, 255, 255), Color.argb(150, 255, 250, 240),
                            Color.argb(0, 255, 255, 255), Color.argb(0, 255, 255, 255), Color.argb(70, 255, 240, 225), Color.argb(130, 255, 255, 255)},
                    new float[]{0f, 0.06f, 0.13f, 0.24f, 0.78f, 0.9f, 1f}, Shader.TileMode.CLAMP));
            c.drawRect(0, 0, w, h, p);
            p.setShader(null);
            // curved highlight across the dome
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setStrokeWidth(t.px(2.5f));
            p.setColor(Color.argb(150, 255, 252, 245));
            c.drawArc(w * 0.14f, top + t.px(3), w * 0.86f, top + w * 0.9f, 200, 50, false, p);
            p.setStrokeCap(Paint.Cap.BUTT);
            c.restore();

            // glass edge
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(t.px(1.4f));
            p.setColor(Color.argb(170, 215, 205, 195));
            c.drawPath(glass, p);

        }
    }

    /** Two neon dots for the colon. */
    static final class Colon extends View {
        private final VotvTheme t;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private boolean bright = true;

        Colon(Context c, VotvTheme t) {
            super(c);
            this.t = t;
            setLayerType(LAYER_TYPE_SOFTWARE, null);
        }

        void set(boolean bright) {
            if (bright == this.bright) return;
            this.bright = bright;
            invalidate();
        }

        @Override protected void onDraw(Canvas c) {
            float w = getWidth(), h = getHeight();
            // Line the dots up with the digits: same geometry as Tube, at the digit's thirds.
            float tw = t.px(TUBE_W);
            float cageTop = h * 0.07f + tw * 0.56f, cageBottom = h - t.px(12) - h * 0.06f;
            float base = cageBottom - (cageBottom - cageTop) * 0.10f;
            float digitH = (cageBottom - cageTop) * 0.92f * 0.70f;   // NixieOne cap height
            float r = Math.min(w * 0.18f, t.px(2.6f));
            for (float fy : new float[]{0.32f, 0.72f}) {
                float y = base - digitH * (1 - fy);
                p.setStyle(Paint.Style.FILL);
                p.setColor(Color.argb(60, 160, 140, 120));
                c.drawCircle(w / 2, y, r * 1.7f, p);   // tiny glass bulb
                p.setColor(bright ? GLOW : Color.parseColor("#b04c18"));
                p.setMaskFilter(new BlurMaskFilter(t.px(4), BlurMaskFilter.Blur.NORMAL));
                c.drawCircle(w / 2, y, r * 1.5f, p);
                p.setMaskFilter(null);
                p.setColor(bright ? CORE : Color.parseColor("#e0a070"));
                c.drawCircle(w / 2, y, r * 0.7f, p);
            }
        }
    }
}
