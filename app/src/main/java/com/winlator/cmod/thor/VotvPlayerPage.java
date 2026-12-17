package com.winlator.cmod.thor;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * PLAYER tab: line art of the character whose face follows sanity, an ECG whose heart rate
 * follows sanity, small icons for the conditions affecting the character, and level meters for
 * health, food, sleep and sanity. Data comes from the game link's "vitals" block (ThorLink reads
 * the values the game's own HUD shows: mainPlayer.save_health/food/sleep, the light-sanity
 * ticker and the status-effect actors in gm.Effects).
 */
final class VotvPlayerPage {
    private VotvPlayerPage() {}

    static final int SANITY = Color.parseColor("#b48cff");
    static final int SLEEP = Color.parseColor("#7fd3ff");

    // ---------------------------------------------------------------- conditions

    /** A condition: icon id, short label, and how to tell it applies. */
    static final class Cond {
        final String id, label;
        Cond(String id, String label) { this.id = id; this.label = label; }
    }

    /** Status effects by list_effects row name, then conditions worked out from the vitals. */
    static final Cond[] CONDS = {
            new Cond("bloodLoss", "BLEEDING"), new Cond("foodPoison", "POISONED"), new Cond("nausea", "NAUSEA"),
            new Cond("sleepy", "SLEEPY"), new Cond("lsd", "LSD"), new Cond("poo", "TOILET"),
            new Cond("vaccine", "VACCINE"), new Cond("vaccine_a", "AFTER VAX"),
            new Cond(":burning", "BURNING"), new Cond(":radiation", "RADIATION"), new Cond(":air", "LOW AIR"),
            new Cond(":starving", "STARVING"), new Cond(":exhausted", "EXHAUSTED"), new Cond(":coffee", "CAFFEINE"),
            new Cond(":down", "DOWN"),
    };

    static String effectName(String row) {
        if (row == null) return "?";
        switch (row) {
            case "foodPoison": return "Food poisoning";
            case "nausea": return "Nausea";
            case "sleepy": return "Sleepiness";
            case "bloodLoss": return "Blood loss";
            case "lsd": return "LSD";
            case "poo": return "Needs the toilet";
            case "vaccine": return "Ariral vaccine";
            case "vaccine_a": return "After-vaccine";
            default: return row;
        }
    }

    /** Sanity comes as 0..1 from the ticker; older builds may use 0..100. Returns 0..1 or NaN. */
    static double sanity01(JSONObject v) {
        double s = v.optDouble("sanity", Double.NaN);
        if (Double.isNaN(s)) return s;
        return s > 1.5 ? s / 100.0 : s;
    }

    /** 0 = fine (smile), 1 = uneasy (slight frown, faster pulse), 2 = breaking (crazed, racing pulse). */
    static int mood(JSONObject v) {
        if (v == null || !v.optBoolean("sanityOn", true)) return 0;
        double s = sanity01(v);
        int tier = v.optInt("sanityTier", 0);
        if (tier >= 2 || (!Double.isNaN(s) && s < 0.25)) return 2;
        if (tier == 1 || (!Double.isNaN(s) && s < 0.6)) return 1;
        return 0;
    }

    static boolean applies(Cond c, JSONObject v) {
        if (v == null) return false;
        if (!c.id.startsWith(":")) {
            JSONArray fx = v.optJSONArray("effects");
            if (fx != null) for (int i = 0; i < fx.length(); i++) {
                JSONObject e = fx.optJSONObject(i);
                if (e != null && c.id.equals(e.optString("name"))) return true;
            }
            return false;
        }
        switch (c.id) {
            case ":starving": return v.optDouble("food", 100) < 15;
            case ":exhausted": return v.optBoolean("exhausted", false) || v.optDouble("sleep", 100) < 10;
            case ":burning": return v.optBoolean("burning", false);
            case ":radiation": return v.optDouble("radiation", 0) > 0.05;
            case ":air": return v.optBoolean("underwater", false) && v.optDouble("air", 100) < 60;
            case ":coffee": return v.optDouble("coffee", 0) > 0;
            case ":down": return v.optBoolean("dead", false) || v.optBoolean("ragdoll", false);
            default: return false;
        }
    }

    /** Text for the detail screen: active effects with time left, plus readings behind the icons. */
    static String details(JSONObject v) {
        StringBuilder b = new StringBuilder();
        JSONArray fx = v.optJSONArray("effects");
        java.util.Set<String> seen = new java.util.HashSet<>();
        if (fx != null) for (int i = 0; i < fx.length(); i++) {
            JSONObject e = fx.optJSONObject(i);
            if (e == null || !seen.add(e.optString("name"))) continue;
            double tl = e.optDouble("time", Double.NaN);
            b.append(effectName(e.optString("name")).toUpperCase(Locale.US));
            if (!Double.isNaN(tl) && tl > 0) b.append(String.format(Locale.US, "  %d:%02d", (int) tl / 60, (int) tl % 60));
            b.append('\n');
        }
        if (b.length() == 0) b.append("NO STATUS EFFECTS\n");
        double rad = v.optDouble("radiation", 0);
        if (rad > 0.05) b.append(String.format(Locale.US, "RADIATION  %.1f\n", rad));
        if (v.optBoolean("underwater", false)) b.append(String.format(Locale.US, "AIR  %d%%\n", (int) v.optDouble("air", 0)));
        return b.toString().trim();
    }

    // ---------------------------------------------------------------- level meter

    /** A horizontal LED bar meter in a recessed window: label, segments, value readout. */
    static final class Meter extends View {
        private final VotvTheme t;
        private final String label;
        private final int color;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF r = new RectF();
        private double frac = Double.NaN;
        private String readout = "--";

        Meter(Context c, VotvTheme t, String label, int color) {
            super(c);
            this.t = t; this.label = label; this.color = color;
        }

        void set(double frac, String readout) {
            if (frac == this.frac && readout.equals(this.readout)) return;
            this.frac = frac; this.readout = readout;
            invalidate();
        }

        @Override protected void onDraw(Canvas c) {
            float w = getWidth(), h = getHeight(), pad = t.px(10);
            p.setShader(null);
            p.setColor(VotvTheme.EDGE);
            r.set(0, 0, w, h);
            c.drawRoundRect(r, t.px(10), t.px(10), p);
            p.setShader(new LinearGradient(0, 0, 0, h, Color.parseColor("#0b1a12"), VotvTheme.SCREEN, Shader.TileMode.CLAMP));
            r.inset(t.px(3), t.px(3));
            c.drawRoundRect(r, t.px(8), t.px(8), p);
            p.setShader(null);

            boolean low = !Double.isNaN(frac) && frac < 0.25;
            boolean blinkOff = low && (SystemClock.uptimeMillis() / 500) % 2 == 1;
            int col = low ? VotvTheme.RED : color;
            p.setTypeface(t.mono);
            p.setTextSize(t.px(24));
            p.setColor(VotvTheme.DIM);
            c.drawText(label, pad + t.px(4), pad + t.px(22), p);
            p.setTextSize(t.px(30));
            p.setTextAlign(Paint.Align.RIGHT);
            p.setColor(Double.isNaN(frac) ? VotvTheme.DIM : col);
            if (!blinkOff) c.drawText(readout, w - pad - t.px(4), pad + t.px(26), p);
            p.setTextAlign(Paint.Align.LEFT);

            int n = 16;
            float top = pad + t.px(36), bottom = h - pad - t.px(4);
            float left = pad + t.px(4), right = w - pad - t.px(4);
            float gap = t.px(4), sw = (right - left - gap * (n - 1)) / n;
            int on = Double.isNaN(frac) ? 0 : (int) Math.ceil(Math.max(0, Math.min(1, frac)) * n);
            for (int i = 0; i < n; i++) {
                float x = left + i * (sw + gap);
                r.set(x, top, x + sw, bottom);
                boolean lit = i < on && !blinkOff;
                if (lit) {
                    p.setColor(Color.argb(70, Color.red(col), Color.green(col), Color.blue(col)));
                    c.drawRoundRect(r.left - t.px(2), r.top - t.px(2), r.right + t.px(2), r.bottom + t.px(2), t.px(4), t.px(4), p);
                    p.setColor(col);
                } else {
                    p.setColor(Color.argb(40, Color.red(col), Color.green(col), Color.blue(col)));
                }
                c.drawRoundRect(r, t.px(3), t.px(3), p);
            }
            if (low) postInvalidateDelayed(500);
        }
    }

    // ---------------------------------------------------------------- silhouette

    /**
     * The character as retro terminal line art: a stocky cartoon figure in a work jumpsuit (an
     * original drawing, no particular character), filling up with health from the boots, face
     * following sanity. Coordinates are fractions of a box about 2.2x taller than wide.
     */
    static final class Body extends View {
        private final VotvTheme t;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path body = new Path(), details = new Path();
        private double health = Double.NaN;
        private int mood;
        private boolean down;
        private float bx, by, bw, bh, hx, hy, hr;

        Body(Context c, VotvTheme t) { super(c); this.t = t; }

        void set(double health, int mood, boolean down) {
            if (health == this.health && mood == this.mood && down == this.down) return;
            this.health = health; this.mood = mood; this.down = down;
            invalidate();
        }

        private float X(float f) { return bx + bw * f; }
        private float Y(float f) { return by + bh * f; }

        /** Right half of the outline from the neck down to the crotch, as x-offset-from-centre, y pairs. */
        private static final float[] HALF = {
                0.075f, 0.238f,  0.13f, 0.248f,  0.22f, 0.262f,  0.265f, 0.30f,   // shoulder
                0.285f, 0.36f,   0.30f, 0.44f,   0.315f, 0.52f,                    // upper arm, elbow, forearm
                0.33f, 0.56f,    0.315f, 0.60f,  0.27f, 0.605f,  0.25f, 0.575f,    // mitt hand
                0.245f, 0.52f,   0.23f, 0.44f,   0.205f, 0.37f,                    // inner arm up to the armpit
                0.19f, 0.45f,    0.175f, 0.53f,  0.19f, 0.585f,                    // torso side, waist, hip
                0.195f, 0.70f,   0.185f, 0.84f,  0.19f, 0.905f,                    // leg
                0.225f, 0.935f,  0.235f, 0.975f, 0.17f, 0.985f, 0.035f, 0.985f,    // boot
                0.035f, 0.91f,   0.04f, 0.75f,   0.03f, 0.64f,   0.0f, 0.615f,     // inner leg up to the crotch
        };

        @Override protected void onSizeChanged(int w, int h, int ow, int oh) {
            bh = h * 0.94f;
            bw = Math.min(w * 0.98f, bh / 2.2f);
            bx = (w - bw) / 2f;
            by = (h - bh) / 2f;
            hx = X(0.5f); hy = Y(0.125f); hr = bw * 0.19f;

            body.reset();
            int n = HALF.length / 2;
            // right side top to bottom, then the left side mirrored bottom to top; smoothed with midpoints
            float[] xs = new float[n * 2], ys = new float[n * 2];
            for (int i = 0; i < n; i++) { xs[i] = X(0.5f + HALF[i * 2]); ys[i] = Y(HALF[i * 2 + 1]); }
            for (int i = 0; i < n; i++) { int j = n - 1 - i; xs[n + i] = X(0.5f - HALF[j * 2]); ys[n + i] = Y(HALF[j * 2 + 1]); }
            int m = xs.length;
            body.moveTo((xs[m - 1] + xs[0]) / 2, (ys[m - 1] + ys[0]) / 2);
            for (int i = 0; i < m; i++) {
                int k = (i + 1) % m;
                body.quadTo(xs[i], ys[i], (xs[i] + xs[k]) / 2, (ys[i] + ys[k]) / 2);
            }
            body.close();
            Path head = new Path();
            head.addOval(hx - hr, hy - hr * 1.02f, hx + hr, hy + hr * 0.98f, Path.Direction.CW);
            // ears
            head.addOval(hx - hr * 1.12f, hy - hr * 0.18f, hx - hr * 0.86f, hy + hr * 0.3f, Path.Direction.CW);
            head.addOval(hx + hr * 0.86f, hy - hr * 0.18f, hx + hr * 1.12f, hy + hr * 0.3f, Path.Direction.CW);
            Path neck = new Path();
            neck.addRect(X(0.44f), Y(0.2f), X(0.56f), Y(0.25f), Path.Direction.CW);
            body.op(neck, Path.Op.UNION);
            body.op(head, Path.Op.UNION);

            // jumpsuit seams: collar, zip, belt and buckle, cuffs, knees, boot tops, short hair line
            details.reset();
            details.moveTo(X(0.40f), Y(0.245f)); details.lineTo(X(0.5f), Y(0.30f)); details.lineTo(X(0.60f), Y(0.245f));
            details.moveTo(X(0.5f), Y(0.30f)); details.lineTo(X(0.5f), Y(0.52f));
            details.moveTo(X(0.33f), Y(0.535f)); details.lineTo(X(0.67f), Y(0.535f));
            details.moveTo(X(0.33f), Y(0.565f)); details.lineTo(X(0.67f), Y(0.565f));
            details.addRect(X(0.465f), Y(0.53f), X(0.535f), Y(0.57f), Path.Direction.CW);
            for (int s = -1; s <= 1; s += 2) {
                details.moveTo(X(0.5f + s * 0.245f), Y(0.545f)); details.lineTo(X(0.5f + s * 0.318f), Y(0.53f));   // cuff
                details.moveTo(X(0.5f + s * 0.06f), Y(0.76f)); details.quadTo(X(0.5f + s * 0.11f), Y(0.77f), X(0.5f + s * 0.17f), Y(0.76f)); // knee
                details.moveTo(X(0.5f + s * 0.04f), Y(0.905f)); details.lineTo(X(0.5f + s * 0.19f), Y(0.905f));  // boot top
                details.moveTo(X(0.5f + s * 0.16f), Y(0.33f)); details.quadTo(X(0.5f + s * 0.12f), Y(0.36f), X(0.5f + s * 0.16f), Y(0.40f)); // chest pocket
            }
            // cropped hair line across the top of the head
            details.moveTo(hx - hr * 0.92f, hy - hr * 0.25f);
            details.cubicTo(hx - hr * 0.8f, hy - hr * 1.0f, hx + hr * 0.7f, hy - hr * 1.15f, hx + hr * 0.94f, hy - hr * 0.3f);
            details.moveTo(hx - hr * 0.35f, hy - hr * 0.95f); details.quadTo(hx - hr * 0.1f, hy - hr * 0.7f, hx + hr * 0.05f, hy - hr * 0.72f);
        }

        @Override protected void onDraw(Canvas c) {
            float w = getWidth(), h = getHeight();
            int mainCol = down ? VotvTheme.RED : VotvTheme.GREEN;
            p.setStyle(Paint.Style.FILL);
            p.setColor(Color.argb(18, 109, 255, 168));
            for (float y = 0; y < h; y += t.px(6)) c.drawRect(0, y, w, y + t.px(2), p);

            // a faint tremble when sanity is gone
            float jx = 0;
            if (mood == 2) jx = (float) Math.sin(SystemClock.uptimeMillis() / 60.0) * t.px(1.5f);
            c.save();
            c.translate(jx, 0);

            c.save();
            c.clipPath(body);
            p.setColor(Color.argb(45, Color.red(mainCol), Color.green(mainCol), Color.blue(mainCol)));
            c.drawRect(0, 0, w, h, p);
            if (!Double.isNaN(health)) {
                float top = by + bh * (1f - (float) Math.max(0, Math.min(1, health)));
                int fill = health < 0.25 ? VotvTheme.RED : mainCol;
                p.setShader(new LinearGradient(0, top, 0, by + bh, Color.argb(150, Color.red(fill), Color.green(fill), Color.blue(fill)),
                        Color.argb(80, Color.red(fill), Color.green(fill), Color.blue(fill)), Shader.TileMode.CLAMP));
                c.drawRect(0, top, w, h, p);
                p.setShader(null);
                p.setColor(fill);
                p.setStrokeWidth(t.px(2));
                c.drawLine(0, top, w, top, p);
            }
            c.restore();

            p.setStyle(Paint.Style.STROKE);
            p.setStrokeJoin(Paint.Join.ROUND);
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setColor(Color.argb(60, Color.red(mainCol), Color.green(mainCol), Color.blue(mainCol)));
            p.setStrokeWidth(t.px(10));
            c.drawPath(body, p);
            p.setColor(mainCol);
            p.setStrokeWidth(t.px(3.5f));
            c.drawPath(body, p);
            p.setStrokeWidth(t.px(2));
            c.drawPath(details, p);

            drawFace(c, mainCol);
            c.restore();
            if (mood == 2) postInvalidateDelayed(120);
        }

        private void drawFace(Canvas c, int col) {
            float cx = hx, cy = hy + hr * 0.08f, r = hr;
            p.setColor(col);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setStrokeWidth(r * 0.08f);
            float ey = cy - r * 0.12f, ex = r * 0.36f;
            Path m = new Path();
            if (down) {
                for (int s = -1; s <= 1; s += 2) {
                    float x = cx + s * ex, d = r * 0.12f;
                    c.drawLine(x - d, ey - d, x + d, ey + d, p);
                    c.drawLine(x - d, ey + d, x + d, ey - d, p);
                }
                c.drawLine(cx - r * 0.3f, cy + r * 0.45f, cx + r * 0.3f, cy + r * 0.45f, p);
                return;
            }
            // nose
            m.moveTo(cx - r * 0.02f, cy + r * 0.0f);
            m.quadTo(cx + r * 0.12f, cy + r * 0.12f, cx - r * 0.04f, cy + r * 0.2f);
            c.drawPath(m, p);
            m.reset();
            if (mood == 0) {
                p.setStyle(Paint.Style.FILL);
                c.drawOval(cx - ex - r * 0.07f, ey - r * 0.12f, cx - ex + r * 0.07f, ey + r * 0.1f, p);
                c.drawOval(cx + ex - r * 0.07f, ey - r * 0.12f, cx + ex + r * 0.07f, ey + r * 0.1f, p);
                p.setStyle(Paint.Style.STROKE);
                c.drawLine(cx - ex - r * 0.13f, ey - r * 0.27f, cx - ex + r * 0.12f, ey - r * 0.3f, p);
                c.drawLine(cx + ex + r * 0.13f, ey - r * 0.27f, cx + ex - r * 0.12f, ey - r * 0.3f, p);
                m.moveTo(cx - r * 0.36f, cy + r * 0.36f);
                m.quadTo(cx, cy + r * 0.66f, cx + r * 0.36f, cy + r * 0.36f);
                c.drawPath(m, p);
            } else if (mood == 1) {
                p.setStyle(Paint.Style.FILL);
                c.drawOval(cx - ex - r * 0.06f, ey - r * 0.09f, cx - ex + r * 0.06f, ey + r * 0.09f, p);
                c.drawOval(cx + ex - r * 0.06f, ey - r * 0.09f, cx + ex + r * 0.06f, ey + r * 0.09f, p);
                p.setStyle(Paint.Style.STROKE);
                // worried brows, raised in the middle
                c.drawLine(cx - ex - r * 0.15f, ey - r * 0.22f, cx - ex + r * 0.12f, ey - r * 0.32f, p);
                c.drawLine(cx + ex + r * 0.15f, ey - r * 0.22f, cx + ex - r * 0.12f, ey - r * 0.32f, p);
                m.moveTo(cx - r * 0.28f, cy + r * 0.52f);
                m.quadTo(cx, cy + r * 0.38f, cx + r * 0.28f, cy + r * 0.52f);
                c.drawPath(m, p);
            } else {
                // in pain: eyes screwed shut, brows knotted up in the middle, gritted teeth, sweat
                for (int s = -1; s <= 1; s += 2) {
                    float x = cx + s * ex;
                    m.reset();   // squeezed eye: a chevron pointing to the nose
                    m.moveTo(x - s * r * 0.13f, ey - r * 0.08f);
                    m.lineTo(x + s * r * 0.06f, ey);
                    m.lineTo(x - s * r * 0.13f, ey + r * 0.07f);
                    c.drawPath(m, p);
                    c.drawLine(x + s * r * 0.17f, ey - r * 0.16f, x - s * r * 0.1f, ey - r * 0.36f, p);  // brow
                }
                // creases between the brows and on the forehead
                p.setStrokeWidth(r * 0.05f);
                c.drawLine(cx - r * 0.05f, ey - r * 0.36f, cx - r * 0.07f, ey - r * 0.22f, p);
                c.drawLine(cx + r * 0.05f, ey - r * 0.36f, cx + r * 0.07f, ey - r * 0.22f, p);
                m.reset();
                m.moveTo(cx - r * 0.3f, cy - r * 0.62f); m.quadTo(cx, cy - r * 0.68f, cx + r * 0.3f, cy - r * 0.62f);
                c.drawPath(m, p);
                p.setStrokeWidth(r * 0.08f);
                // gritted teeth: a wide mouth, corners pulled down, with tooth lines
                RectF mouth = new RectF(cx - r * 0.38f, cy + r * 0.32f, cx + r * 0.38f, cy + r * 0.56f);
                m.reset();
                m.moveTo(mouth.left, mouth.bottom + r * 0.04f);
                m.quadTo(cx, mouth.top - r * 0.08f, mouth.right, mouth.bottom + r * 0.04f);
                m.quadTo(cx, mouth.bottom + r * 0.02f, mouth.left, mouth.bottom + r * 0.04f);
                m.close();
                c.drawPath(m, p);
                p.setStrokeWidth(r * 0.045f);
                float midY = mouth.centerY() + r * 0.04f;
                c.drawLine(mouth.left + r * 0.08f, midY, mouth.right - r * 0.08f, midY, p);
                for (int i = -2; i <= 2; i++) c.drawLine(cx + i * r * 0.13f, mouth.top + r * 0.05f, cx + i * r * 0.13f, mouth.bottom - r * 0.0f, p);
                // a bead of sweat at the temple
                p.setStyle(Paint.Style.FILL);
                Path d = new Path();
                float sx = cx + r * 0.78f, sy = cy - r * 0.35f, ss = r * 0.12f;
                d.moveTo(sx, sy - ss * 1.6f);
                d.quadTo(sx + ss, sy, sx, sy + ss);
                d.quadTo(sx - ss, sy, sx, sy - ss * 1.6f);
                c.drawPath(d, p);
            }
        }
    }

    // ---------------------------------------------------------------- ECG

    /** Scrolling ECG trace. Heart rate follows mood: calm, uneasy, racing (with an irregular beat). */
    static final class Ecg extends View {
        private final VotvTheme t;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path trace = new Path();
        private int mood;
        private boolean active, down;

        Ecg(Context c, VotvTheme t) { super(c); this.t = t; }

        void set(boolean active, int mood, boolean down) {
            this.active = active; this.mood = mood; this.down = down;
            invalidate();
        }

        int bpm() { return down ? 0 : mood == 2 ? 142 : mood == 1 ? 96 : 68; }

        /** One heartbeat, phase 0..1: P wave, QRS spike, T wave. */
        static float beat(float ph) {
            return g(ph, 0.16f, 0.025f) * 0.12f - g(ph, 0.29f, 0.008f) * 0.12f + g(ph, 0.31f, 0.010f) * 1f
                    - g(ph, 0.335f, 0.010f) * 0.28f + g(ph, 0.55f, 0.045f) * 0.26f;
        }

        private static float g(float x, float mu, float s) {
            float d = (x - mu) / s;
            return (float) Math.exp(-0.5 * d * d);
        }

        @Override protected void onDraw(Canvas c) {
            float w = getWidth(), h = getHeight();
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(Math.max(1, t.px(1)));
            p.setColor(Color.argb(36, 109, 255, 168));
            for (float x = 0; x < w; x += t.px(30)) c.drawLine(x, 0, x, h, p);
            for (float y = 0; y < h; y += t.px(30)) c.drawLine(0, y, w, y, p);

            int col = mood == 2 || down ? VotvTheme.RED : mood == 1 ? VotvTheme.AMBER : VotvTheme.GREEN;
            p.setStyle(Paint.Style.FILL);
            p.setTypeface(t.mono);
            p.setTextSize(t.px(26));
            p.setColor(col);
            int b = bpm();
            c.drawText(active ? (down ? "FLATLINE" : "HR " + b + " BPM") : "HR --", t.px(14), t.px(30), p);
            p.setTextAlign(Paint.Align.RIGHT);
            p.setColor(VotvTheme.DIM);
            c.drawText(mood == 2 ? "SANITY: BREAKING" : mood == 1 ? "SANITY: UNEASY" : "SANITY: STABLE", w - t.px(14), t.px(30), p);
            p.setTextAlign(Paint.Align.LEFT);

            float mid = h * 0.62f, amp = h * 0.42f;
            double now = SystemClock.uptimeMillis() / 1000.0, window = 3.0;
            trace.reset();
            int step = Math.max(1, t.px(3));
            float lastY = mid;
            for (int x = 0; x <= w; x += step) {
                double tt = now - (w - x) / w * window;
                float y = mid;
                if (active && !down) {
                    double period = 60.0 / b;
                    // racing heart: the beat length wobbles, like an irregular rhythm
                    if (mood == 2) period *= 1 + 0.18 * Math.sin(Math.floor(tt / period) * 2.7);
                    float ph = (float) ((tt / period) - Math.floor(tt / period));
                    y = mid - beat(ph) * amp;
                }
                if (x == 0) trace.moveTo(x, y); else trace.lineTo(x, y);
                lastY = y;
            }
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeJoin(Paint.Join.ROUND);
            p.setColor(Color.argb(70, Color.red(col), Color.green(col), Color.blue(col)));
            p.setStrokeWidth(t.px(8));
            c.drawPath(trace, p);
            p.setColor(col);
            p.setStrokeWidth(t.px(3));
            c.drawPath(trace, p);
            p.setStyle(Paint.Style.FILL);
            c.drawCircle(w - t.px(4), lastY, t.px(6), p);
            // about 20 frames a second while on screen: smooth enough, cheap on the GPU
            if (active && isShown()) postInvalidateDelayed(50);
        }
    }

    // ---------------------------------------------------------------- condition icons

    /** Condition telltales, laid out like a car's dashboard indicator lights. */
    static final class Icons extends View {
        private final VotvTheme t;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF r = new RectF();
        private final List<Cond> shown = new ArrayList<>();
        private boolean linked;

        Icons(Context c, VotvTheme t) { super(c); this.t = t; }

        void set(JSONObject v) {
            List<Cond> next = new ArrayList<>();
            if (v != null) for (Cond cd : CONDS) if (applies(cd, v)) next.add(cd);
            if (next.equals(shown) && linked == (v != null)) return;
            shown.clear();
            shown.addAll(next);
            linked = v != null;
            invalidate();
        }

        /** Dashboard telltales: every condition has a fixed lamp, dark until it applies. */
        @Override protected void onDraw(Canvas c) {
            float w = getWidth(), h = getHeight();
            int cols = 3, rows = (CONDS.length + cols - 1) / cols;
            // the cluster's black bezel
            r.set(0, 0, w, h);
            p.setStyle(Paint.Style.FILL);
            p.setColor(Color.parseColor("#050706"));
            c.drawRoundRect(r, t.px(14), t.px(14), p);
            float pad = t.px(8), cw = (w - pad * 2) / cols, ch = (h - pad * 2) / rows;
            p.setTypeface(t.mono);
            p.setTextAlign(Paint.Align.CENTER);
            for (int i = 0; i < CONDS.length; i++) {
                Cond cd = CONDS[i];
                boolean on = shown.contains(cd);
                float x = pad + (i % cols) * cw, y = pad + (i / cols) * ch;
                float s = Math.min(cw, ch) * 0.27f, cx = x + cw / 2, cy = y + ch * 0.42f;
                int col = color(cd.id);
                if (on) {
                    p.setStyle(Paint.Style.FILL);
                    p.setShader(new android.graphics.RadialGradient(cx, cy, s * 1.9f,
                            Color.argb(90, Color.red(col), Color.green(col), Color.blue(col)), Color.TRANSPARENT, Shader.TileMode.CLAMP));
                    c.drawCircle(cx, cy, s * 1.9f, p);
                    p.setShader(null);
                    p.setShadowLayer(t.px(6), 0, 0, col);
                }
                glyph(c, cd.id, cx, cy, s, on ? col : Color.parseColor("#1d2421"), on);
                p.clearShadowLayer();
                p.setStyle(Paint.Style.FILL);
                p.setTextSize(t.px(14));
                p.setColor(on ? col : Color.parseColor("#26302b"));
                c.drawText(cd.label, cx, y + ch - t.px(6), p);
            }
        }

        static int color(String id) {
            switch (id) {
                case "bloodLoss": case ":burning": case ":down": case ":starving": return VotvTheme.RED;
                case "foodPoison": case "nausea": return Color.parseColor("#9be05a");
                case "sleepy": case ":exhausted": case ":air": return SLEEP;
                case "lsd": return SANITY;
                case "poo": return Color.parseColor("#e6e2d3");
                case ":coffee": return Color.parseColor("#d9a066");
                case ":radiation": return Color.parseColor("#ffe14a");
                default: return VotvTheme.AMBER;
            }
        }

        private void glyph(Canvas c, String id, float cx, float cy, float s, int col, boolean on) {
            int hole = Color.parseColor("#050706");
            p.setColor(col);
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setStrokeJoin(Paint.Join.ROUND);
            p.setStrokeWidth(s * 0.16f);
            Path path = new Path();
            switch (id) {
                case "bloodLoss": { // droplet
                    p.setStyle(Paint.Style.FILL);
                    path.moveTo(cx, cy - s);
                    path.cubicTo(cx + s * 0.25f, cy - s * 0.45f, cx + s * 0.75f, cy, cx + s * 0.7f, cy + s * 0.4f);
                    path.arcTo(new RectF(cx - s * 0.7f, cy - s * 0.3f, cx + s * 0.7f, cy + s * 1.0f), 0, 180);
                    path.cubicTo(cx - s * 0.75f, cy, cx - s * 0.25f, cy - s * 0.45f, cx, cy - s);
                    c.drawPath(path, p);
                    if (on) { p.setColor(Color.argb(140, 255, 255, 255)); c.drawCircle(cx - s * 0.28f, cy + s * 0.3f, s * 0.13f, p); }
                    break;
                }
                case "foodPoison": { // skull
                    p.setStyle(Paint.Style.FILL);
                    c.drawCircle(cx, cy - s * 0.15f, s * 0.7f, p);
                    c.drawRoundRect(cx - s * 0.4f, cy + s * 0.2f, cx + s * 0.4f, cy + s * 0.8f, s * 0.12f, s * 0.12f, p);
                    p.setColor(hole);
                    c.drawCircle(cx - s * 0.27f, cy - s * 0.15f, s * 0.18f, p);
                    c.drawCircle(cx + s * 0.27f, cy - s * 0.15f, s * 0.18f, p);
                    p.setStrokeWidth(s * 0.1f);
                    p.setStyle(Paint.Style.STROKE);
                    for (int i = -1; i <= 1; i++) c.drawLine(cx + i * s * 0.18f, cy + s * 0.45f, cx + i * s * 0.18f, cy + s * 0.8f, p);
                    break;
                }
                case "nausea": { // spiral
                    p.setStyle(Paint.Style.STROKE);
                    for (int i = 0; i <= 60; i++) {
                        double a = i * 0.33, rr = s * 0.05 + s * 0.95 * i / 60.0;
                        float x = cx + (float) (Math.cos(a) * rr), y = cy + (float) (Math.sin(a) * rr);
                        if (i == 0) path.moveTo(x, y); else path.lineTo(x, y);
                    }
                    c.drawPath(path, p);
                    break;
                }
                case "sleepy": { // Zz
                    p.setStyle(Paint.Style.FILL);
                    p.setTypeface(t.mono);
                    p.setTextAlign(Paint.Align.CENTER);
                    p.setTextSize(s * 1.4f);
                    c.drawText("Z", cx - s * 0.25f, cy + s * 0.55f, p);
                    p.setTextSize(s * 0.9f);
                    c.drawText("z", cx + s * 0.6f, cy - s * 0.1f, p);
                    break;
                }
                case "lsd": { // eye
                    p.setStyle(Paint.Style.STROKE);
                    path.moveTo(cx - s, cy);
                    path.quadTo(cx, cy - s * 1.1f, cx + s, cy);
                    path.quadTo(cx, cy + s * 1.1f, cx - s, cy);
                    c.drawPath(path, p);
                    p.setStyle(Paint.Style.FILL);
                    c.drawCircle(cx, cy, s * 0.36f, p);
                    p.setColor(hole);
                    c.drawCircle(cx, cy, s * 0.14f, p);
                    break;
                }
                case "poo": { // toilet, side view: tank at the back, seat, bowl, pedestal
                    p.setStyle(Paint.Style.FILL);
                    c.drawRoundRect(cx - s * 0.95f, cy - s * 0.95f, cx - s * 0.4f, cy - s * 0.05f, s * 0.12f, s * 0.12f, p);   // tank
                    c.drawRoundRect(cx - s * 1.02f, cy - s * 1.05f, cx - s * 0.33f, cy - s * 0.88f, s * 0.06f, s * 0.06f, p);  // tank lid
                    c.drawRoundRect(cx - s * 0.5f, cy - s * 0.12f, cx + s * 0.95f, cy + s * 0.06f, s * 0.08f, s * 0.08f, p);   // seat
                    path.moveTo(cx - s * 0.45f, cy + s * 0.02f);   // bowl curving down into the pedestal
                    path.lineTo(cx + s * 0.9f, cy + s * 0.02f);
                    path.cubicTo(cx + s * 0.85f, cy + s * 0.45f, cx + s * 0.5f, cy + s * 0.55f, cx + s * 0.25f, cy + s * 0.6f);
                    path.lineTo(cx + s * 0.35f, cy + s * 0.85f);
                    path.lineTo(cx - s * 0.4f, cy + s * 0.85f);
                    path.lineTo(cx - s * 0.25f, cy + s * 0.5f);
                    path.cubicTo(cx - s * 0.4f, cy + s * 0.4f, cx - s * 0.45f, cy + s * 0.25f, cx - s * 0.45f, cy + s * 0.02f);
                    path.close();
                    c.drawPath(path, p);
                    c.drawRoundRect(cx - s * 0.55f, cy + s * 0.82f, cx + s * 0.5f, cy + s * 0.95f, s * 0.05f, s * 0.05f, p);   // foot
                    p.setColor(hole);
                    c.drawRoundRect(cx - s * 0.85f, cy - s * 0.72f, cx - s * 0.62f, cy - s * 0.62f, s * 0.04f, s * 0.04f, p);  // flush lever
                    p.setStyle(Paint.Style.STROKE);
                    p.setStrokeWidth(s * 0.06f);
                    c.drawLine(cx - s * 0.4f, cy + s * 0.18f, cx + s * 0.6f, cy + s * 0.18f, p);   // rim line
                    break;
                }
                case "vaccine": case "vaccine_a": { // syringe
                    c.save();
                    c.rotate(-45, cx, cy);
                    p.setStyle(Paint.Style.STROKE);
                    c.drawRect(cx - s * 0.75f, cy - s * 0.25f, cx + s * 0.35f, cy + s * 0.25f, p);
                    c.drawLine(cx + s * 0.35f, cy, cx + s * 1.0f, cy, p);
                    c.drawLine(cx - s * 0.75f, cy, cx - s * 1.0f, cy, p);
                    c.drawLine(cx - s * 1.0f, cy - s * 0.3f, cx - s * 1.0f, cy + s * 0.3f, p);
                    p.setStyle(Paint.Style.FILL);
                    c.drawRect(cx - s * 0.2f, cy - s * 0.2f, cx + s * 0.3f, cy + s * 0.2f, p);
                    c.restore();
                    if (id.equals("vaccine_a")) {
                        p.setStyle(Paint.Style.STROKE);
                        p.setColor(on ? VotvTheme.GREEN : col);
                        path.moveTo(cx + s * 0.25f, cy + s * 0.6f);
                        path.lineTo(cx + s * 0.5f, cy + s * 0.85f);
                        path.lineTo(cx + s * 0.95f, cy + s * 0.35f);
                        c.drawPath(path, p);
                    }
                    break;
                }
                case ":burning": { // flame
                    p.setStyle(Paint.Style.FILL);
                    path.moveTo(cx, cy - s);
                    path.cubicTo(cx + s * 0.9f, cy - s * 0.2f, cx + s * 0.8f, cy + s * 0.9f, cx, cy + s * 0.9f);
                    path.cubicTo(cx - s * 0.8f, cy + s * 0.9f, cx - s * 0.9f, cy, cx - s * 0.3f, cy - s * 0.4f);
                    path.cubicTo(cx - s * 0.3f, cy, cx - s * 0.1f, cy + s * 0.1f, cx, cy - s);
                    c.drawPath(path, p);
                    p.setColor(on ? VotvTheme.AMBER : hole);
                    c.drawOval(cx - s * 0.3f, cy + s * 0.1f, cx + s * 0.3f, cy + s * 0.85f, p);
                    break;
                }
                case ":radiation": { // trefoil
                    p.setStyle(Paint.Style.FILL);
                    RectF o = new RectF(cx - s, cy - s, cx + s, cy + s);
                    for (int i = 0; i < 3; i++) c.drawArc(o, -90 - 30 + i * 120, 60, true, p);
                    p.setColor(hole);
                    c.drawCircle(cx, cy, s * 0.32f, p);
                    p.setColor(col);
                    c.drawCircle(cx, cy, s * 0.2f, p);
                    break;
                }
                case ":air": { // O2
                    p.setStyle(Paint.Style.STROKE);
                    p.setStrokeWidth(s * 0.2f);
                    c.drawCircle(cx - s * 0.25f, cy - s * 0.05f, s * 0.62f, p);
                    p.setStyle(Paint.Style.FILL);
                    p.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
                    p.setTextAlign(Paint.Align.CENTER);
                    p.setTextSize(s * 0.9f);
                    c.drawText("2", cx + s * 0.72f, cy + s * 0.75f, p);
                    p.setTypeface(t.mono);
                    break;
                }
                case ":starving": { // fork and knife
                    p.setStyle(Paint.Style.STROKE);
                    float fx = cx - s * 0.4f;
                    c.drawLine(fx, cy - s * 0.2f, fx, cy + s, p);
                    for (int i = -1; i <= 1; i++) c.drawLine(fx + i * s * 0.22f, cy - s, fx + i * s * 0.22f, cy - s * 0.25f, p);
                    c.drawLine(fx - s * 0.22f, cy - s * 0.25f, fx + s * 0.22f, cy - s * 0.25f, p);
                    float kx = cx + s * 0.45f;
                    c.drawLine(kx, cy, kx, cy + s, p);
                    p.setStyle(Paint.Style.FILL);
                    path.moveTo(kx - s * 0.08f, cy);
                    path.lineTo(kx - s * 0.08f, cy - s);
                    path.quadTo(kx + s * 0.35f, cy - s * 0.6f, kx + s * 0.1f, cy);
                    path.close();
                    c.drawPath(path, p);
                    break;
                }
                case ":exhausted": { // low battery
                    p.setStyle(Paint.Style.STROKE);
                    c.drawRoundRect(cx - s, cy - s * 0.5f, cx + s * 0.8f, cy + s * 0.5f, s * 0.12f, s * 0.12f, p);
                    p.setStyle(Paint.Style.FILL);
                    c.drawRect(cx + s * 0.8f, cy - s * 0.2f, cx + s, cy + s * 0.2f, p);
                    p.setColor(on ? VotvTheme.RED : col);
                    c.drawRect(cx - s * 0.8f, cy - s * 0.3f, cx - s * 0.45f, cy + s * 0.3f, p);
                    break;
                }
                case ":coffee": { // cup with steam
                    p.setStyle(Paint.Style.FILL);
                    c.drawRoundRect(cx - s * 0.75f, cy - s * 0.1f, cx + s * 0.45f, cy + s * 0.85f, s * 0.2f, s * 0.2f, p);
                    p.setStyle(Paint.Style.STROKE);
                    c.drawCircle(cx + s * 0.6f, cy + s * 0.3f, s * 0.25f, p);
                    for (int i = -1; i <= 1; i += 2) {
                        Path st = new Path();
                        float sx = cx - s * 0.15f + i * s * 0.25f;
                        st.moveTo(sx, cy - s * 0.25f);
                        st.quadTo(sx + s * 0.2f, cy - s * 0.55f, sx, cy - s * 0.85f);
                        c.drawPath(st, p);
                    }
                    break;
                }
                default: { // down: warning triangle
                    p.setStyle(Paint.Style.STROKE);
                    path.moveTo(cx, cy - s);
                    path.lineTo(cx + s, cy + s * 0.8f);
                    path.lineTo(cx - s, cy + s * 0.8f);
                    path.close();
                    c.drawPath(path, p);
                    c.drawLine(cx, cy - s * 0.35f, cx, cy + s * 0.25f, p);
                    p.setStyle(Paint.Style.FILL);
                    c.drawCircle(cx, cy + s * 0.55f, s * 0.09f, p);
                }
            }
        }
    }

    // ---------------------------------------------------------------- page

    interface Live { void onLive(GameLink.Listener l); }

    static View build(Context ctx, VotvTheme t, boolean linkOn, Live live) {
        int g = t.px(18);
        LinearLayout page = new LinearLayout(ctx);
        page.setOrientation(LinearLayout.HORIZONTAL);

        // left: the subject on a phosphor screen, condition icons beside it, ECG underneath
        LinearLayout left = col(ctx);
        left.setBackground(t.panel());
        left.setPadding(t.px(28), t.px(26), t.px(28), t.px(30));
        page.addView(left, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1.45f));
        page.addView(new View(ctx), new LinearLayout.LayoutParams(g, 1));
        LinearLayout right = col(ctx);
        right.setBackground(t.panel());
        right.setPadding(t.px(28), t.px(26), t.px(28), t.px(30));
        page.addView(right, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1));

        left.addView(tape(ctx, t, "SUBJECT"));
        LinearLayout screen = new LinearLayout(ctx);
        screen.setOrientation(LinearLayout.HORIZONTAL);
        screen.setBackground(t.screen());
        screen.setPadding(t.px(12), t.px(12), t.px(12), t.px(12));
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1);
        sp.topMargin = t.px(14);
        left.addView(screen, sp);
        Body body = new Body(ctx, t);
        screen.addView(body, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1));
        Icons icons = new Icons(ctx, t);
        screen.addView(icons, new LinearLayout.LayoutParams(t.px(280), LinearLayout.LayoutParams.MATCH_PARENT));
        Ecg ecg = new Ecg(ctx, t);
        ecg.setBackground(t.screen());
        LinearLayout.LayoutParams ep = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, t.px(170));
        ep.topMargin = t.px(14);
        left.addView(ecg, ep);

        // right: levels and the effect timers
        right.addView(tape(ctx, t, "LEVELS"));
        Meter health = new Meter(ctx, t, "HEALTH", VotvTheme.RED);
        Meter food = new Meter(ctx, t, "HUNGER", VotvTheme.AMBER);
        Meter sleep = new Meter(ctx, t, "SLEEP", SLEEP);
        Meter sanity = new Meter(ctx, t, "SANITY", SANITY);
        for (Meter m : new Meter[]{health, food, sleep, sanity}) {
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1);
            lp.topMargin = t.px(12);
            right.addView(m, lp);
        }
        TextView detail = t.text(linkOn ? "WAITING FOR GAME LINK" : "Turn on Game link (beta) in the launcher's settings to see your character here.",
                20, VotvTheme.GREEN, true);
        detail.setBackground(t.screen());
        detail.setPadding(t.px(14), t.px(10), t.px(14), t.px(10));
        detail.setGravity(Gravity.TOP | Gravity.START);
        LinearLayout.LayoutParams dp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1.3f);
        dp.topMargin = t.px(14);
        right.addView(detail, dp);

        if (linkOn) live.onLive(st -> {
            JSONObject v = st == null || !st.optBoolean("game", false) ? null : st.optJSONObject("vitals");
            if (v == null) {
                for (Meter m : new Meter[]{health, food, sleep, sanity}) m.set(Double.NaN, "--");
                body.set(Double.NaN, 0, false);
                icons.set(null);
                ecg.set(false, 0, false);
                detail.setText("WAITING FOR GAME LINK");
                return;
            }
            double max = v.optDouble("maxHealth", 100);
            if (!(max > 0)) max = 100;
            double hp = v.optDouble("health", Double.NaN);
            setPct(health, hp, max);
            setPct(food, v.optDouble("food", Double.NaN), 100);
            setPct(sleep, v.optDouble("sleep", Double.NaN), 100);
            double s = sanity01(v);
            if (!v.optBoolean("sanityOn", true)) sanity.set(Double.NaN, "OFF");
            else sanity.set(s, Double.isNaN(s) ? "--" : Math.round(s * 100) + "%");
            int mood = mood(v);
            boolean down = v.optBoolean("dead", false);
            body.set(Double.isNaN(hp) ? Double.NaN : hp / max, mood, down);
            icons.set(v);
            ecg.set(true, mood, down);
            detail.setText(details(v));
        });
        return page;
    }

    private static void setPct(Meter m, double v, double max) {
        if (Double.isNaN(v)) { m.set(Double.NaN, "--"); return; }
        double f = v / max;
        m.set(f, Math.round(Math.max(0, f) * 100) + "%");
    }

    private static LinearLayout col(Context ctx) {
        LinearLayout l = new LinearLayout(ctx);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    private static View tape(Context ctx, VotvTheme t, String label) {
        LinearLayout r = new LinearLayout(ctx);
        r.addView(t.tape(label));
        return r;
    }
}
