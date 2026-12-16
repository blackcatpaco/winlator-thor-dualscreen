package com.winlator.cmod.thor;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.StateListDrawable;
import android.view.Gravity;
import android.widget.TextView;

/**
 * The PortaSTOLAS look: a late-70s home computer in a walnut case. Wood-grain body, cream plastic trim,
 * brown and cream keycaps, orange LED windows and the desk's orange and yellow stripes.
 * Everything is drawn here; no game files are needed.
 */
final class StolasLook {
    static final int WALNUT_LIGHT = 0xff6e4425;
    static final int WALNUT_DARK = 0xff3b2210;
    static final int CREAM = 0xffd9cfb0;
    static final int CREAM_DARK = 0xffb3a582;
    static final int KEY_BROWN = 0xff4b3b2f;
    static final int KEY_BROWN_TOP = 0xff65513f;
    static final int LEGEND = 0xffeee6cf;
    static final int LED = 0xffff8a1e;
    static final int LED_DIM = 0xff5a2a08;
    static final int LAMP_GREEN = 0xff7dff6a;
    static final int LAMP_RED = 0xffff4a3a;
    static final int LAMP_YELLOW = 0xffffd23a;
    static final int[] STRIPES = {0xffc2401c, 0xffe0761c, 0xffe8b21c, 0xfff2d36a};

    enum Key { BROWN, CREAM, RED, GREEN }

    private final VotvTheme t;

    StolasLook(VotvTheme t) { this.t = t; }

    private abstract static class Simple extends Drawable {
        @Override public void setAlpha(int a) {}
        @Override public void setColorFilter(ColorFilter cf) {}
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }

    // ------------------------------------------------------------------ wood

    /** Walnut veneer with a soft varnish sheen, rounded and with a dark edge. Cached per size. */
    Drawable wood(float radius) { return new Wood(radius, 0); }

    Drawable wood(float radius, int seed) { return new Wood(radius, seed); }

    private final class Wood extends Simple {
        private final float radius;
        private final int seed;
        private Bitmap cache;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);

        Wood(float radius, int seed) { this.radius = radius; this.seed = seed; }

        @Override public void draw(Canvas c) {
            Rect b = getBounds();
            if (b.width() <= 0 || b.height() <= 0) return;
            if (cache == null || cache.getWidth() != b.width() || cache.getHeight() != b.height()) {
                cache = Bitmap.createBitmap(b.width(), b.height(), Bitmap.Config.ARGB_8888);
                paint(new Canvas(cache), b.width(), b.height());
            }
            c.drawBitmap(cache, b.left, b.top, p);
        }

        private void paint(Canvas c, int w, int h) {
            Paint q = new Paint(Paint.ANTI_ALIAS_FLAG);
            RectF r = new RectF(0, 0, w, h);
            Path clip = new Path();
            clip.addRoundRect(r, radius, radius, Path.Direction.CW);
            c.save();
            c.clipPath(clip);
            q.setShader(new LinearGradient(0, 0, w * 0.3f, h, WALNUT_LIGHT, WALNUT_DARK, Shader.TileMode.CLAMP));
            c.drawRect(r, q);
            q.setShader(null);
            // grain: long wavy strokes, darker late wood and paler early wood
            java.util.Random rnd = new java.util.Random(1234 + seed);
            q.setStyle(Paint.Style.STROKE);
            float spacing = Math.max(3, t.px(7));
            Path g = new Path();
            for (float y0 = -spacing * 2; y0 < h + spacing * 2; y0 += spacing * (0.6f + rnd.nextFloat() * 0.9f)) {
                float amp = t.px(4) + rnd.nextFloat() * t.px(10);
                float freq = 0.002f + rnd.nextFloat() * 0.004f;
                float ph = rnd.nextFloat() * 6.28f;
                g.rewind();
                for (int x = 0; x <= w; x += Math.max(4, t.px(8))) {
                    float y = y0 + (float) (Math.sin(x * freq + ph) * amp + Math.sin(x * freq * 3.1 + ph * 2) * amp * 0.25);
                    if (x == 0) g.moveTo(x, y); else g.lineTo(x, y);
                }
                boolean dark = rnd.nextFloat() < 0.6f;
                q.setStrokeWidth(dark ? t.px(1.2f + rnd.nextFloat() * 2.2f) : t.px(0.8f + rnd.nextFloat()));
                q.setColor(dark ? Color.argb(40 + rnd.nextInt(60), 25, 12, 4) : Color.argb(18 + rnd.nextInt(30), 220, 160, 100));
                c.drawPath(g, q);
            }
            // a knot or two
            for (int k = 0; k < 2; k++) {
                float kx = w * (0.2f + rnd.nextFloat() * 0.6f), ky = h * (0.2f + rnd.nextFloat() * 0.6f);
                for (int i = 1; i <= 5; i++) {
                    q.setStrokeWidth(t.px(1.2f));
                    q.setColor(Color.argb(55, 30, 14, 4));
                    float rx = t.px(8) * i * 1.7f, ry = t.px(3) * i;
                    c.drawOval(kx - rx, ky - ry, kx + rx, ky + ry, q);
                }
            }
            // varnish sheen and edge shading
            q.setStyle(Paint.Style.FILL);
            q.setShader(new LinearGradient(0, 0, 0, h, new int[]{0x30fff0d8, 0x00000000, 0x40000000},
                    new float[]{0f, 0.45f, 1f}, Shader.TileMode.CLAMP));
            c.drawRect(r, q);
            q.setShader(null);
            c.restore();
            q.setStyle(Paint.Style.STROKE);
            q.setStrokeWidth(t.px(3));
            q.setColor(0xff1a0e05);
            c.drawRoundRect(new RectF(t.px(1.5f), t.px(1.5f), w - t.px(1.5f), h - t.px(1.5f)), radius, radius, q);
            q.setStrokeWidth(t.px(1.5f));
            q.setColor(0x40ffd9a8);
            c.drawLine(radius, t.px(4), w - radius, t.px(4), q);
        }
    }

    // ------------------------------------------------------------------ cream trim

    /** Cream moulded plastic strip with a groove and a top highlight. */
    Drawable cream(float radius) {
        return new Simple() {
            private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
            @Override public void draw(Canvas c) {
                RectF r = new RectF(getBounds());
                p.setStyle(Paint.Style.FILL);
                p.setColor(0x99000000);
                c.drawRoundRect(r.left, r.top + t.px(4), r.right, r.bottom + t.px(3), radius, radius, p);
                p.setShader(new LinearGradient(0, r.top, 0, r.bottom, CREAM, CREAM_DARK, Shader.TileMode.CLAMP));
                c.drawRoundRect(r, radius, radius, p);
                p.setShader(null);
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(t.px(1.5f));
                p.setColor(0x90ffffff);
                c.drawLine(r.left + radius, r.top + t.px(1.5f), r.right - radius, r.top + t.px(1.5f), p);
                p.setColor(0x60584a30);
                c.drawRoundRect(r.left + t.px(1), r.top + t.px(1), r.right - t.px(1), r.bottom - t.px(1), radius, radius, p);
            }
        };
    }

    /** The desk's stripes: red, orange, yellow, pale yellow bands. */
    Drawable stripes() {
        return new Simple() {
            private final Paint p = new Paint();
            @Override public void draw(Canvas c) {
                Rect r = getBounds();
                float bh = r.height() / (float) STRIPES.length;
                for (int i = 0; i < STRIPES.length; i++) {
                    p.setColor(STRIPES[i]);
                    c.drawRect(r.left, r.top + i * bh, r.right, r.top + (i + 1) * bh - Math.max(1, t.px(1.5f)), p);
                }
            }
        };
    }

    // ------------------------------------------------------------------ keys

    /** A chunky keycap. Drops while pressed; a selected key keeps a lit lamp. */
    Drawable key(Key kind) {
        StateListDrawable s = new StateListDrawable();
        s.addState(new int[]{android.R.attr.state_pressed}, new KeyCap(kind, true, false));
        s.addState(new int[]{android.R.attr.state_selected}, new KeyCap(kind, false, true));
        s.addState(new int[]{}, new KeyCap(kind, false, false));
        return s;
    }

    TextView keyView(String label, float size, Key kind) {
        TextView b = t.textExact(label, size, kind == Key.CREAM ? 0xff2e241c : LEGEND, t.ui);
        b.setGravity(Gravity.CENTER);
        b.setBackground(key(kind));
        b.setClickable(true);
        b.setHapticFeedbackEnabled(true);
        b.setPadding(t.px(10), t.px(6), t.px(10), t.px(16));
        if (kind != Key.CREAM) b.setShadowLayer(t.px(1), 0, t.px(1.5f), Color.BLACK);
        return b;
    }

    private final class KeyCap extends Simple {
        private final Key kind;
        private final boolean pressed, selected;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);

        KeyCap(Key kind, boolean pressed, boolean selected) {
            this.kind = kind;
            this.pressed = pressed;
            this.selected = selected;
        }

        @Override public void draw(Canvas c) {
            RectF r = new RectF(getBounds());
            r.inset(t.px(3), t.px(3));
            float rad = t.px(9);
            float lip = pressed ? t.px(4) : t.px(10);
            int side, top, top2;
            switch (kind) {
                case CREAM: side = 0xff8f8262; top = 0xffe4dbbf; top2 = 0xffc9bd9a; break;
                case RED: side = 0xff5e120c; top = 0xffd2402e; top2 = 0xffa0261a; break;
                case GREEN: side = 0xff123d18; top = 0xff4fae4a; top2 = 0xff2c7a2e; break;
                default: side = 0xff221a14; top = KEY_BROWN_TOP; top2 = KEY_BROWN; break;
            }
            float drop = pressed ? t.px(6) : 0;
            p.setStyle(Paint.Style.FILL);
            p.setShader(null);
            // well shadow
            p.setColor(0xaa000000);
            c.drawRoundRect(r.left, r.top + t.px(4), r.right, r.bottom + t.px(2), rad, rad, p);
            // key skirt (the sides you see below the top)
            p.setColor(side);
            c.drawRoundRect(r.left, r.top + drop, r.right, r.bottom, rad, rad, p);
            // dished top face
            RectF face = new RectF(r.left + t.px(5), r.top + drop + t.px(2), r.right - t.px(5), r.bottom - lip);
            p.setShader(new LinearGradient(0, face.top, 0, face.bottom, top, top2, Shader.TileMode.CLAMP));
            c.drawRoundRect(face, rad * 0.8f, rad * 0.8f, p);
            p.setShader(null);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(t.px(1.5f));
            p.setColor(0x50ffffff);
            c.drawLine(face.left + rad, face.top + t.px(1), face.right - rad, face.top + t.px(1), p);
            p.setStyle(Paint.Style.FILL);
            if (selected || pressed) {
                // little lamp in the key's corner
                float lr = t.px(6);
                p.setColor(LED);
                p.setShadowLayer(t.px(8), 0, 0, LED);
                c.drawCircle(face.right - lr * 2, face.top + lr * 2, lr, p);
                p.clearShadowLayer();
            }
        }
    }

    // ------------------------------------------------------------------ LED window

    /** Black glass window for orange LED text. */
    Drawable ledWindow() {
        return new Simple() {
            private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
            @Override public void draw(Canvas c) {
                RectF r = new RectF(getBounds());
                float rad = t.px(8);
                p.setStyle(Paint.Style.FILL);
                p.setShader(null);
                p.setColor(0xff17110c);
                c.drawRoundRect(r, rad, rad, p);
                RectF g = new RectF(r.left + t.px(5), r.top + t.px(5), r.right - t.px(5), r.bottom - t.px(5));
                p.setColor(0xff0a0503);
                c.drawRoundRect(g, rad * 0.6f, rad * 0.6f, p);
                p.setShader(new LinearGradient(0, g.top, 0, g.top + g.height() * 0.5f, 0x18ffb070, 0x00000000, Shader.TileMode.CLAMP));
                c.drawRoundRect(g, rad * 0.6f, rad * 0.6f, p);
                p.setShader(null);
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(t.px(1.5f));
                p.setColor(0x40ffffff);
                c.drawLine(r.left + rad, r.bottom - t.px(1), r.right - rad, r.bottom - t.px(1), p);
            }
        };
    }

    TextView led(String s, float size) {
        TextView v = t.textExact(s, size, LED, t.mono);
        v.setShadowLayer(t.px(8), 0, 0, 0xccff6a00);
        v.setBackground(ledWindow());
        v.setPadding(t.px(18), t.px(12), t.px(18), t.px(12));
        v.setGravity(Gravity.CENTER_VERTICAL);
        v.setLineSpacing(0, 1.05f);
        return v;
    }

    /** A round indicator lamp. */
    Drawable lamp(int color, boolean on) {
        return new Simple() {
            private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
            @Override public void draw(Canvas c) {
                Rect b = getBounds();
                float r = Math.min(b.width(), b.height()) / 2f * 0.62f;
                float x = b.exactCenterX(), y = b.exactCenterY();
                p.setStyle(Paint.Style.FILL);
                p.setColor(0xff0c0907);
                c.drawCircle(x, y, r + t.px(2), p);
                int col = on ? color : Color.rgb(Color.red(color) / 5, Color.green(color) / 5, Color.blue(color) / 5);
                if (on) p.setShadowLayer(r * 0.55f, 0, 0, color);
                p.setShader(new RadialGradient(x - r * 0.3f, y - r * 0.3f, r * 1.3f, on ? 0xffffffff : 0xff3a3530, col, Shader.TileMode.CLAMP));
                c.drawCircle(x, y, r, p);
                p.setShader(null);
                p.clearShadowLayer();
            }
        };
    }

    /** Engraved caption on cream plastic. */
    TextView caption(String s, float size) {
        TextView v = t.textExact(s, size, 0xffe9dcc0, t.ui);
        v.setLetterSpacing(0.12f);
        v.setShadowLayer(t.px(1.5f), 0, t.px(1.5f), 0xff000000);
        v.setGravity(Gravity.CENTER);
        return v;
    }
}
