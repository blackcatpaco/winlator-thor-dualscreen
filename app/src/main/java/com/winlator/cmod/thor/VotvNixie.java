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

    /** One tube. */
    static final class Tube extends View {
        private final VotvTheme t;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path glass = new Path();
        private final Path hex = new Path();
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
            float base = h * 0.17f;
            float r = w * 0.5f;
            glass.rewind();
            glass.moveTo(0, r);
            glass.arcTo(new RectF(0, 0, w, 2 * r), 180, 180);
            glass.lineTo(w, h - base);
            glass.lineTo(0, h - base);
            glass.close();
            // hex anode mesh
            hex.rewind();
            float s = w * 0.085f;
            float hh = (float) (Math.sqrt(3) * s);
            for (float y = r * 0.55f, row = 0; y < h - base; y += hh / 2, row++) {
                for (float x = (row % 2 == 0 ? 0 : 1.5f * s); x < w + s; x += 3 * s) {
                    for (int k = 0; k < 6; k++) {
                        double a = Math.toRadians(60 * k);
                        float px = x + (float) Math.cos(a) * s, py = y + (float) Math.sin(a) * s;
                        if (k == 0) hex.moveTo(px, py); else hex.lineTo(px, py);
                    }
                    hex.close();
                }
            }
        }

        @Override protected void onDraw(Canvas c) {
            float w = getWidth(), h = getHeight();
            float base = h * 0.17f;
            float gh = h - base;
            int glow = bright ? GLOW : Color.parseColor("#c4581c");
            int core = bright ? CORE : Color.parseColor("#e8b48a");

            // tube interior: smoky glass lit warm from the digit
            c.save();
            c.clipPath(glass);
            p.setStyle(Paint.Style.FILL);
            p.setShader(new RadialGradient(w / 2, gh * 0.58f, w * 0.9f,
                    Color.argb(bright ? 120 : 70, 255, 90, 20), Color.parseColor("#0d0705"), Shader.TileMode.CLAMP));
            c.drawRect(0, 0, w, gh, p);
            p.setShader(null);

            // unlit cathodes behind the lit one
            p.setMaskFilter(null);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(Math.max(1, t.px(1.2f)));
            p.setColor(Color.argb(70, 120, 90, 70));
            float size = gh * 0.74f;
            p.setTextSize(size);
            float ty = gh * 0.56f + size * 0.36f;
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

            // anode mesh in front
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(Math.max(1, t.px(0.8f)));
            p.setColor(Color.argb(90, 40, 30, 26));
            c.drawPath(hex, p);

            // glass: left highlight streak, right rim reflection
            p.setStyle(Paint.Style.FILL);
            p.setShader(new LinearGradient(0, 0, w, 0,
                    new int[]{Color.argb(0, 255, 255, 255), Color.argb(80, 255, 245, 230), Color.argb(0, 255, 255, 255),
                            Color.argb(0, 255, 255, 255), Color.argb(45, 255, 230, 210)},
                    new float[]{0.04f, 0.16f, 0.32f, 0.82f, 0.96f}, Shader.TileMode.CLAMP));
            c.drawRect(0, 0, w, gh, p);
            p.setShader(null);
            c.restore();

            // envelope outline and getter tip
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(t.px(1.5f));
            p.setColor(Color.argb(150, 190, 170, 150));
            c.drawPath(glass, p);
            p.setStyle(Paint.Style.FILL);
            p.setColor(Color.argb(170, 200, 190, 180));
            c.drawCircle(w / 2, t.px(2.5f), t.px(2.5f), p);

            // socket: bakelite with a metal collar
            float sy = h - base;
            p.setShader(new LinearGradient(0, sy, 0, h, Color.parseColor("#3a2e26"), Color.parseColor("#0c0907"), Shader.TileMode.CLAMP));
            c.drawRoundRect(-t.px(1), sy, w + t.px(1), h, t.px(3), t.px(3), p);
            p.setShader(new LinearGradient(0, 0, w, 0,
                    new int[]{Color.parseColor("#5d564e"), Color.parseColor("#c8beb2"), Color.parseColor("#4a443e")},
                    null, Shader.TileMode.CLAMP));
            c.drawRect(0, sy, w, sy + t.px(4), p);
            p.setShader(null);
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
            float r = Math.min(w * 0.28f, t.px(5));
            for (float fy : new float[]{0.36f, 0.62f}) {
                float y = h * fy * 0.9f;
                p.setStyle(Paint.Style.FILL);
                p.setColor(Color.argb(60, 160, 140, 120));
                c.drawCircle(w / 2, y, r * 1.7f, p);   // tiny glass bulb
                p.setColor(bright ? GLOW : Color.parseColor("#b04c18"));
                p.setMaskFilter(new BlurMaskFilter(t.px(6), BlurMaskFilter.Blur.NORMAL));
                c.drawCircle(w / 2, y, r * 1.3f, p);
                p.setMaskFilter(null);
                p.setColor(bright ? CORE : Color.parseColor("#e0a070"));
                c.drawCircle(w / 2, y, r * 0.7f, p);
            }
        }
    }
}
