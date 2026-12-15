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
 * Look of the VotV bottom-screen panel: worn riveted gunmetal, Dymo-tape labels, phosphor readouts.
 * All sizes are given in design pixels of the 1240x1080 bottom screen and scaled to the real display.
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

    final Context ctx;
    final float scale;
    final Typeface ui;
    final Typeface mono;
    final Typeface nixie;
    final Typeface note;
    final VotvArt art;

    VotvTheme(Context ctx) {
        this.ctx = ctx;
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
        t.setTextSize(TypedValue.COMPLEX_UNIT_PX, px(sizePx));
        t.setIncludeFontPadding(false);
        if (readout) t.setShadowLayer(px(6), 0, 0, Color.argb(140, 109, 255, 168));
        return t;
    }

    /** Dymo-tape label. */
    TextView tape(String s) {
        TextView t = text(s, 18, Color.parseColor("#ecebe4"), false);
        t.setLetterSpacing(0.18f);
        t.setPadding(px(12), px(4), px(12), px(4));
        GradientDrawable d = new GradientDrawable();
        d.setColor(Color.parseColor("#121314"));
        d.setCornerRadius(px(2));
        t.setBackground(d);
        t.setRotation(-1f);
        return t;
    }

    /** Raised gunmetal button that turns amber while pressed (or while selected). */
    Drawable button() {
        StateListDrawable s = new StateListDrawable();
        s.addState(new int[]{android.R.attr.state_pressed}, buttonFace(AMBER, Color.parseColor("#c77d14")));
        s.addState(new int[]{android.R.attr.state_selected}, buttonFace(Color.parseColor("#4a3a1c"), Color.parseColor("#2a2010")));
        s.addState(new int[]{}, buttonFace(Color.parseColor("#383c3f"), Color.parseColor("#1f2224")));
        return s;
    }

    private Drawable buttonFace(int top, int bottom) {
        GradientDrawable d = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{top, bottom});
        d.setCornerRadius(px(4));
        d.setStroke(Math.max(1, px(2)), EDGE);
        return d;
    }

    TextView button(String label, float sizePx) {
        TextView b = text(label, sizePx, TEXT, false);
        b.setGravity(Gravity.CENTER);
        b.setBackground(button());
        b.setClickable(true);
        b.setHapticFeedbackEnabled(true);
        return b;
    }

    /** Riveted metal panel. */
    Drawable panel() {
        return new PanelDrawable();
    }

    /** CRT readout screen with scanlines. */
    Drawable screen() {
        return new ScreenDrawable();
    }

    private class PanelDrawable extends Drawable {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF r = new RectF();

        @Override public void draw(Canvas c) {
            r.set(getBounds());
            float rad = px(6);
            p.setStyle(Paint.Style.FILL);
            p.setShader(new LinearGradient(0, r.top, 0, r.bottom, PANEL_TOP, PANEL_BOTTOM, Shader.TileMode.CLAMP));
            c.drawRoundRect(r, rad, rad, p);
            p.setShader(null);
            // brushed streaks
            p.setColor(Color.argb(8, 255, 255, 255));
            for (float x = r.left - r.height(); x < r.right; x += px(7)) c.drawLine(x, r.bottom, x + r.height() * 0.4f, r.top, p);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(Math.max(1, px(2)));
            p.setColor(EDGE);
            c.drawRoundRect(r, rad, rad, p);
            p.setStyle(Paint.Style.FILL);
            float o = px(12), rr = px(3.5f);
            float[][] pts = {{r.left + o, r.top + o}, {r.right - o, r.top + o}, {r.left + o, r.bottom - o}, {r.right - o, r.bottom - o}};
            for (float[] pt : pts) {
                p.setColor(Color.parseColor("#141617"));
                c.drawCircle(pt[0], pt[1], rr, p);
                p.setColor(Color.parseColor("#7a7f82"));
                c.drawCircle(pt[0] - rr * 0.2f, pt[1] - rr * 0.2f, rr * 0.55f, p);
            }
        }
        @Override public void setAlpha(int a) {}
        @Override public void setColorFilter(ColorFilter cf) {}
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }

    private class ScreenDrawable extends Drawable {
        private final Paint p = new Paint();
        @Override public void draw(Canvas c) {
            RectF r = new RectF(getBounds());
            p.setStyle(Paint.Style.FILL);
            p.setColor(SCREEN);
            c.drawRoundRect(r, px(4), px(4), p);
            p.setColor(Color.argb(70, 0, 0, 0));
            for (float y = r.top; y < r.bottom; y += px(4)) c.drawRect(r.left, y, r.right, y + px(2), p);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(Math.max(1, px(3)));
            p.setColor(EDGE);
            c.drawRoundRect(r, px(4), px(4), p);
        }
        @Override public void setAlpha(int a) {}
        @Override public void setColorFilter(ColorFilter cf) {}
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }
}
