package com.winlator.cmod.thor;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.util.DisplayMetrics;
import android.util.TypedValue;
import android.view.Gravity;
import android.widget.TextView;

/**
 * Look of the VotV bottom-screen panel: retro punk machinery. Bolted steel plates, bevelled keycaps,
 * hazard stripes, Dymo-tape labels and phosphor readouts.
 * All sizes are given in design pixels of the 1240x1080 bottom screen and scaled to the real display.
 * The Thor's bottom screen is about 420 ppi, so text sizes are boosted (TEXT_BOOST) and never go
 * below MIN_TEXT: 28 design px is roughly 8 pt on the device.
 */
final class VotvTheme {
    static final int BG = Color.parseColor("#141618");
    static final int NAV = Color.parseColor("#0d0f10");
    static final int PANEL_TOP = Color.parseColor("#2b2e30");
    static final int PANEL_BOTTOM = Color.parseColor("#1e2123");
    static final int EDGE = Color.parseColor("#0a0b0c");
    static final int BORDER = Color.parseColor("#3a3f42");
    static final int TEXT = Color.parseColor("#e8e2d0");
    static final int DIM = Color.parseColor("#8a8574");
    static final int GREEN = Color.parseColor("#6dffa8");
    static final int GREEN_DIM = Color.parseColor("#3fbf7a");
    static final int SCREEN = Color.parseColor("#06140c");
    static final int AMBER = Color.parseColor("#ffb03a");
    static final int NIXIE = Color.parseColor("#ffc48a");
    static final int RED = Color.parseColor("#ff5a4a");
    static final int HAZARD = Color.parseColor("#e8b21c");
    static final int STEEL_HI = Color.parseColor("#5b6064");
    static final int RUST = Color.parseColor("#6b3a1e");

    /** Rounded corners of the bottom screen: keep content this far in from every edge. */
    static final int SAFE_INSET = 34;
    static final float TEXT_BOOST = 1.32f;
    static final float MIN_TEXT = 26f;

    final Context ctx;
    final float scale;
    final Typeface ui;
    final Typeface mono;
    final Typeface nixie;
    final Typeface note;
    final VotvArt art;

    /** Text boost for the small, dense bottom screen; the launcher (top screen) keeps sizes as given. */
    private final float boost, minText;

    VotvTheme(Context ctx) {
        this(ctx, false);
    }

    VotvTheme(Context ctx, boolean bottomScreen) {
        this.ctx = ctx;
        boost = bottomScreen ? TEXT_BOOST : 1f;
        minText = bottomScreen ? MIN_TEXT : 0f;
        DisplayMetrics dm = ctx.getResources().getDisplayMetrics();
        // Fit the 1240x1080 design into whatever the display really is.
        scale = Math.min(dm.widthPixels / 1240f, dm.heightPixels / 1080f);
        art = new VotvArt(ctx);
        // Bundled open fonts (OFL) are the fallback; the game's own fonts are used if the
        // player's install was found.
        Typeface vt323 = load("thor/VT323-Regular.ttf", Typeface.MONOSPACE);
        Typeface fsex = art.font("FSEX300.ttf");
        Typeface stm = art.font("ShareTechMono.ttf");
        Typeface nt = art.font("NoteThis.ttf");
        ui = fsex != null ? fsex : vt323;
        mono = stm != null ? stm : vt323;
        note = nt != null ? nt : vt323;
        nixie = load("thor/NixieOne-Regular.ttf", Typeface.SERIF);
    }

    private Typeface load(String asset, Typeface fallback) {
        try {
            return Typeface.createFromAsset(ctx.getAssets(), asset);
        } catch (RuntimeException e) {
            return fallback;
        }
    }

    int px(float designPx) {
        return Math.round(designPx * scale);
    }

    TextView text(String s, float sizePx, int color, boolean readout) {
        TextView t = new TextView(ctx);
        t.setText(s);
        t.setTextColor(color);
        t.setTypeface(readout ? mono : ui);
        t.setTextSize(TypedValue.COMPLEX_UNIT_PX, px(Math.max(minText, sizePx * boost)));
        t.setIncludeFontPadding(false);
        if (readout) t.setShadowLayer(px(6), 0, 0, Color.argb(140, 109, 255, 168));
        return t;
    }

    /** Text at exactly this design size (for things drawn to fit a fixed frame, like nixie tubes). */
    TextView textExact(String s, float sizePx, int color, Typeface tf) {
        TextView t = new TextView(ctx);
        t.setText(s);
        t.setTextColor(color);
        t.setTypeface(tf);
        t.setTextSize(TypedValue.COMPLEX_UNIT_PX, px(sizePx));
        t.setIncludeFontPadding(false);
        return t;
    }

    /** Embossed Dymo-tape label. */
    TextView tape(String s) {
        TextView t = text(s, 20, Color.parseColor("#f2f0e6"), false);
        t.setLetterSpacing(0.16f);
        t.setPadding(px(16), px(6), px(16), px(6));
        t.setShadowLayer(px(1.5f), 0, px(1.5f), Color.BLACK);
        t.setBackground(new TapeDrawable());
        t.setRotation(-1.2f);
        return t;
    }

    /** Bevelled steel keycap that drops and glows amber while pressed (or stays lit when selected). */
    Drawable button() {
        StateListDrawable s = new StateListDrawable();
        s.addState(new int[]{android.R.attr.state_pressed}, new KeyDrawable(2));
        s.addState(new int[]{android.R.attr.state_selected}, new KeyDrawable(1));
        s.addState(new int[]{}, new KeyDrawable(0));
        return s;
    }

    TextView button(String label, float sizePx) {
        TextView b = text(label, sizePx, TEXT, false);
        b.setGravity(Gravity.CENTER);
        b.setBackground(button());
        b.setClickable(true);
        b.setHapticFeedbackEnabled(true);
        b.setShadowLayer(px(1.5f), 0, px(2), Color.BLACK);
        b.setPadding(px(8), px(4), px(8), px(10));
        return b;
    }

    /** Bolted steel plate. */
    Drawable panel() {
        return new PanelDrawable();
    }

    /** CRT readout screen with scanlines, in a black bezel. */
    Drawable screen() {
        return new ScreenDrawable();
    }

    /** Whole-screen chassis: tread-plate backdrop and corner gussets that fill the screen's rounded corners. */
    Drawable chassis() {
        return new ChassisDrawable();
    }

    /** Yellow and black warning stripes. */
    Drawable hazard() {
        return new HazardDrawable();
    }

    /** A recessed strip set into a plate, held by two screws: one settings row. */
    Drawable inset() {
        return new InsetDrawable();
    }

    private class InsetDrawable extends Simple {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        @Override public void draw(Canvas c) {
            RectF r = new RectF(getBounds());
            float rad = px(8);
            p.setStyle(Paint.Style.FILL);
            p.setShader(null);
            p.setColor(Color.argb(150, 0, 0, 0));
            c.drawRoundRect(r, rad, rad, p);
            // shadow along the top edge, worn light along the bottom: the strip sits below the plate
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(px(2));
            p.setColor(Color.argb(200, 0, 0, 0));
            c.drawLine(r.left + rad, r.top + px(1), r.right - rad, r.top + px(1), p);
            p.setColor(Color.argb(40, 255, 255, 255));
            c.drawLine(r.left + rad, r.bottom - px(1), r.right - rad, r.bottom - px(1), p);
            float sr = px(5);
            screw(c, p, r.left - sr * 0.2f + px(2), r.centerY(), sr, 30);
        }
    }

    /** A tab plate on the selector bar. */
    Drawable tabPlate(boolean on) {
        return new TabDrawable(on);
    }

    // ------------------------------------------------------------------ drawing helpers

    private abstract static class Simple extends Drawable {
        @Override public void setAlpha(int a) {}
        @Override public void setColorFilter(ColorFilter cf) {}
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }

    /** Slotted screw head. */
    void screw(Canvas c, Paint p, float x, float y, float r, float slotAngle) {
        p.setStyle(Paint.Style.FILL);
        p.setShader(null);
        p.setColor(Color.parseColor("#0b0c0d"));
        c.drawCircle(x, y + r * 0.15f, r * 1.12f, p);
        p.setShader(new android.graphics.RadialGradient(x - r * 0.35f, y - r * 0.35f, r * 1.6f,
                Color.parseColor("#9aa0a3"), Color.parseColor("#33373a"), Shader.TileMode.CLAMP));
        c.drawCircle(x, y, r, p);
        p.setShader(null);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(Math.max(1, r * 0.28f));
        p.setColor(Color.parseColor("#1a1c1d"));
        double a = Math.toRadians(slotAngle);
        float dx = (float) Math.cos(a) * r * 0.75f, dy = (float) Math.sin(a) * r * 0.75f;
        c.drawLine(x - dx, y - dy, x + dx, y + dy, p);
        p.setStyle(Paint.Style.FILL);
    }

    /** Small deterministic noise so grime and scratches don't move between redraws. */
    private static float hash(float x, float y, int salt) {
        long h = (long) (x * 73856093L) ^ (long) (y * 19349663L) ^ (salt * 83492791L);
        h ^= (h >>> 13); h *= 0x5bd1e995L; h ^= (h >>> 15);
        return (h & 0xffff) / 65535f;
    }

    private class PanelDrawable extends Simple {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF r = new RectF();

        @Override public void draw(Canvas c) {
            r.set(getBounds());
            float rad = px(10);
            // drop shadow and plate
            p.setStyle(Paint.Style.FILL);
            p.setColor(Color.argb(150, 0, 0, 0));
            c.drawRoundRect(r.left + px(2), r.top + px(4), r.right + px(2), r.bottom + px(4), rad, rad, p);
            p.setShader(new LinearGradient(0, r.top, 0, r.bottom, Color.parseColor("#33373a"), Color.parseColor("#1b1e20"), Shader.TileMode.CLAMP));
            c.drawRoundRect(r, rad, rad, p);
            p.setShader(null);
            // brushed streaks
            p.setStrokeWidth(1);
            p.setColor(Color.argb(10, 255, 255, 255));
            for (float x = r.left - r.height(); x < r.right; x += px(6)) c.drawLine(x, r.bottom, x + r.height() * 0.35f, r.top, p);
            // grime in the lower corners, a little rust bloom
            p.setShader(new android.graphics.RadialGradient(r.left + px(10), r.bottom - px(6), Math.max(1, Math.min(r.width(), r.height()) * 0.45f),
                    Color.argb(70, 60, 32, 14), Color.argb(0, 60, 32, 14), Shader.TileMode.CLAMP));
            c.drawRoundRect(r, rad, rad, p);
            p.setShader(null);
            // scratches
            p.setColor(Color.argb(28, 255, 255, 255));
            for (int i = 0; i < 6; i++) {
                float sx = r.left + hash(r.width(), r.height(), i) * r.width();
                float sy = r.top + hash(r.height(), r.width(), i + 9) * r.height();
                float len = px(18 + 30 * hash(sx, sy, 3));
                c.drawLine(sx, sy, sx + len, sy - len * 0.25f, p);
            }
            // bevel: light top/left, dark bottom/right
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(Math.max(1, px(2)));
            p.setColor(Color.argb(60, 255, 255, 255));
            c.drawLine(r.left + rad, r.top + px(1), r.right - rad, r.top + px(1), p);
            p.setColor(EDGE);
            p.setStrokeWidth(Math.max(1, px(3)));
            c.drawRoundRect(r, rad, rad, p);
            // corner screws
            float o = px(15), sr = px(6.5f);
            screw(c, p, r.left + o, r.top + o, sr, 30);
            screw(c, p, r.right - o, r.top + o, sr, 105);
            screw(c, p, r.left + o, r.bottom - o, sr, 160);
            screw(c, p, r.right - o, r.bottom - o, sr, 70);
        }
    }

    /** state 0 = up, 1 = selected (lit, latched), 2 = pressed. */
    private class KeyDrawable extends Simple {
        private final int state;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF r = new RectF();

        KeyDrawable(int state) { this.state = state; }

        @Override public void draw(Canvas c) {
            r.set(getBounds());
            float rad = px(8), lip = px(state == 2 ? 2 : 7);
            float inset = px(2);
            // well the key sits in
            p.setStyle(Paint.Style.FILL);
            p.setColor(Color.parseColor("#08090a"));
            c.drawRoundRect(r, rad + inset, rad + inset, p);
            RectF face = new RectF(r.left + inset, r.top + inset + (state == 2 ? px(5) : 0), r.right - inset, r.bottom - inset - lip);
            // skirt (the key's side, seen below the face)
            p.setColor(state == 2 ? Color.parseColor("#7a4a0c") : state == 1 ? Color.parseColor("#4a3410") : Color.parseColor("#17191b"));
            c.drawRoundRect(face.left, face.top + lip, face.right, face.bottom + lip, rad, rad, p);
            // face
            int top, bottom;
            if (state == 2) { top = Color.parseColor("#ffc25a"); bottom = Color.parseColor("#d07f12"); }
            else if (state == 1) { top = Color.parseColor("#6a5224"); bottom = Color.parseColor("#3a2c12"); }
            else { top = Color.parseColor("#474c50"); bottom = Color.parseColor("#2a2e31"); }
            p.setShader(new LinearGradient(0, face.top, 0, face.bottom, top, bottom, Shader.TileMode.CLAMP));
            c.drawRoundRect(face, rad, rad, p);
            p.setShader(null);
            // top highlight and worn edges
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(Math.max(1, px(2)));
            p.setColor(state == 2 ? Color.argb(160, 255, 240, 200) : Color.argb(70, 255, 255, 255));
            c.drawLine(face.left + rad, face.top + px(2), face.right - rad, face.top + px(2), p);
            p.setColor(Color.argb(90, 0, 0, 0));
            c.drawRoundRect(face, rad, rad, p);
            // lamp strip on a latched key
            if (state == 1) {
                p.setStyle(Paint.Style.FILL);
                p.setColor(AMBER);
                p.setShadowLayer(px(8), 0, 0, AMBER);
                float w = Math.min(px(44), face.width() * 0.4f);
                c.drawRoundRect(face.centerX() - w / 2, face.top + px(6), face.centerX() + w / 2, face.top + px(11), px(3), px(3), p);
                p.clearShadowLayer();
            }
        }
    }

    private class ScreenDrawable extends Simple {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        @Override public void draw(Canvas c) {
            RectF r = new RectF(getBounds());
            float rad = px(10);
            p.setStyle(Paint.Style.FILL);
            p.setColor(Color.parseColor("#050606"));
            c.drawRoundRect(r, rad, rad, p);
            RectF g = new RectF(r.left + px(5), r.top + px(5), r.right - px(5), r.bottom - px(5));
            p.setShader(new android.graphics.RadialGradient(g.centerX(), g.centerY(), Math.max(g.width(), g.height()) * 0.7f,
                    Color.parseColor("#0b2416"), Color.parseColor("#030a06"), Shader.TileMode.CLAMP));
            c.drawRoundRect(g, rad * 0.7f, rad * 0.7f, p);
            p.setShader(null);
            p.setColor(Color.argb(80, 0, 0, 0));
            for (float y = g.top; y < g.bottom; y += px(4)) c.drawRect(g.left, y, g.right, y + px(2), p);
            // glass glare
            p.setColor(Color.argb(14, 255, 255, 255));
            c.drawRoundRect(g.left, g.top, g.right, g.top + g.height() * 0.35f, rad * 0.7f, rad * 0.7f, p);
        }
    }

    private class TapeDrawable extends Simple {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        @Override public void draw(Canvas c) {
            RectF r = new RectF(getBounds());
            p.setStyle(Paint.Style.FILL);
            p.setColor(Color.argb(120, 0, 0, 0));
            c.drawRect(r.left + px(2), r.top + px(3), r.right + px(2), r.bottom + px(3), p);
            p.setShader(new LinearGradient(0, r.top, 0, r.bottom, Color.parseColor("#26282b"), Color.parseColor("#0f1011"), Shader.TileMode.CLAMP));
            c.drawRect(r, p);
            p.setShader(null);
            // notched ends like real cut tape
            p.setColor(Color.parseColor("#0a0b0c"));
            float n = px(4);
            c.drawRect(r.left, r.top, r.left + n * 0.5f, r.bottom, p);
            c.drawRect(r.right - n * 0.5f, r.top, r.right, r.bottom, p);
        }
    }

    private class HazardDrawable extends Simple {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        @Override public void draw(Canvas c) {
            RectF r = new RectF(getBounds());
            c.save();
            c.clipRect(r);
            p.setStyle(Paint.Style.FILL);
            p.setColor(Color.parseColor("#141414"));
            c.drawRect(r, p);
            p.setColor(HAZARD);
            float w = px(22);
            android.graphics.Path path = new android.graphics.Path();
            for (float x = r.left - r.height(); x < r.right + r.height(); x += w * 2) {
                path.reset();
                path.moveTo(x, r.bottom);
                path.lineTo(x + w, r.bottom);
                path.lineTo(x + w + r.height(), r.top);
                path.lineTo(x + r.height(), r.top);
                path.close();
                c.drawPath(path, p);
            }
            // worn paint
            p.setColor(Color.argb(70, 20, 20, 20));
            for (int i = 0; i < 40; i++) {
                float x = r.left + hash(i, r.width(), 5) * r.width();
                c.drawCircle(x, r.top + hash(r.width(), i, 6) * r.height(), px(1 + 3 * hash(i, i, 7)), p);
            }
            c.restore();
        }
    }

    private class TabDrawable extends Simple {
        private final boolean on;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        TabDrawable(boolean on) { this.on = on; }
        @Override public void draw(Canvas c) {
            RectF r = new RectF(getBounds());
            RectF f = new RectF(r.left + px(4), r.top + px(10), r.right - px(4), r.bottom - px(8));
            float rad = px(6);
            p.setStyle(Paint.Style.FILL);
            p.setColor(Color.parseColor("#060707"));
            c.drawRoundRect(f.left - px(2), f.top - px(2), f.right + px(2), f.bottom + px(4), rad, rad, p);
            p.setShader(new LinearGradient(0, f.top, 0, f.bottom,
                    on ? Color.parseColor("#4c3a18") : Color.parseColor("#2c3033"),
                    on ? Color.parseColor("#22190a") : Color.parseColor("#17191b"), Shader.TileMode.CLAMP));
            c.drawRoundRect(f, rad, rad, p);
            p.setShader(null);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(Math.max(1, px(2)));
            p.setColor(on ? AMBER : Color.argb(50, 255, 255, 255));
            c.drawRoundRect(f, rad, rad, p);
            // indicator lamp
            p.setStyle(Paint.Style.FILL);
            float lx = f.centerX(), ly = f.bottom - px(10);
            p.setColor(Color.parseColor("#0a0a0a"));
            c.drawCircle(lx, ly, px(6), p);
            p.setColor(on ? AMBER : Color.parseColor("#3a2a12"));
            if (on) p.setShadowLayer(px(10), 0, 0, AMBER);
            c.drawCircle(lx, ly, px(4), p);
            p.clearShadowLayer();
        }
    }

    private class ChassisDrawable extends Simple {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        @Override public void draw(Canvas c) {
            RectF r = new RectF(getBounds());
            p.setStyle(Paint.Style.FILL);
            p.setColor(BG);
            c.drawRect(r, p);
            // tread plate: rows of raised diagonal lozenges
            float step = px(30);
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(px(5));
            int row = 0;
            for (float y = r.top; y < r.bottom + step; y += step, row++) {
                for (float x = r.left + (row % 2) * step / 2; x < r.right + step; x += step) {
                    boolean flip = ((int) ((x - r.left) / (step / 2)) + row) % 2 == 0;
                    float d = px(7);
                    p.setColor(Color.argb(28, 255, 255, 255));
                    if (flip) c.drawLine(x - d, y + d, x + d, y - d, p); else c.drawLine(x - d, y - d, x + d, y + d, p);
                    p.setColor(Color.argb(60, 0, 0, 0));
                    if (flip) c.drawLine(x - d + px(1), y + d + px(2), x + d + px(1), y - d + px(2), p);
                    else c.drawLine(x - d + px(1), y - d + px(2), x + d + px(1), y + d + px(2), p);
                }
            }
            p.setStrokeCap(Paint.Cap.BUTT);
            // vignette
            p.setStyle(Paint.Style.FILL);
            p.setShader(new android.graphics.RadialGradient(r.centerX(), r.centerY(), Math.max(r.width(), r.height()) * 0.72f,
                    Color.argb(0, 0, 0, 0), Color.argb(170, 0, 0, 0), Shader.TileMode.CLAMP));
            c.drawRect(r, p);
            p.setShader(null);
            // corner gussets: triangular brackets with a bolt, filling the screen's rounded corners
            float g = px(78);
            float[][] corners = {{r.left, r.top, 1, 1}, {r.right, r.top, -1, 1}, {r.left, r.bottom, 1, -1}, {r.right, r.bottom, -1, -1}};
            for (float[] k : corners) {
                float x = k[0], y = k[1], sx = k[2], sy = k[3];
                // a fresh path and paint per corner: reusing them left the first (top-left) bracket unfilled
                android.graphics.Path tri = new android.graphics.Path();
                tri.moveTo(x, y);
                tri.lineTo(x + sx * g, y);
                tri.lineTo(x, y + sy * g);
                tri.close();
                Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
                fill.setStyle(Paint.Style.FILL);
                fill.setShader(new LinearGradient(x, y, x + sx * g * 0.5f, y + sy * g * 0.5f,
                        Color.parseColor("#4a4f53"), Color.parseColor("#26292b"), Shader.TileMode.CLAMP));
                c.drawPath(tri, fill);
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(px(2));
                p.setColor(EDGE);
                c.drawLine(x + sx * g, y, x, y + sy * g, p);
                p.setStyle(Paint.Style.FILL);
                screw(c, p, x + sx * g * 0.3f, y + sy * g * 0.3f, px(7), 45 * sx * sy);
            }
        }
    }
}
