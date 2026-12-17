package com.winlator.cmod.thor;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.Locale;

/**
 * PLAYER tab: the character's vitals as LED bar meters and the conditions affecting them as a
 * lamp annunciator, from the game link's "vitals" block (ThorLink reads the same values the
 * game's own HUD shows: mainPlayer.save_health/food/sleep, the light-sanity ticker and the
 * status-effect actors in gm.Effects).
 */
final class VotvPlayerPage {
    private VotvPlayerPage() {}

    static final int SANITY = Color.parseColor("#b48cff");
    static final int SLEEP = Color.parseColor("#7fd3ff");

    /** One lamp: label, how to tell it's lit, and whether it's a danger (red) or a warning (amber). */
    private static final class Lamp {
        final String label, effect; final boolean danger;
        Lamp(String label, String effect, boolean danger) { this.label = label; this.effect = effect; this.danger = danger; }
    }

    /** Status effects by list_effects row name, then conditions worked out from the vitals. */
    private static final Lamp[] LAMPS = {
            new Lamp("FOOD\nPOISON", "foodPoison", true), new Lamp("NAUSEA", "nausea", false),
            new Lamp("SLEEPY", "sleepy", false), new Lamp("BLOOD\nLOSS", "bloodLoss", true),
            new Lamp("LSD", "lsd", false), new Lamp("NEEDS\nTOILET", "poo", false),
            new Lamp("VACCINE", "vaccine", false), new Lamp("POST\nVACCINE", "vaccine_a", false),
            new Lamp("STARVING", ":starving", true), new Lamp("EXHAUSTED", ":exhausted", false),
            new Lamp("BURNING", ":burning", true), new Lamp("RADIATION", ":radiation", true),
            new Lamp("LOW AIR", ":air", true), new Lamp("CAFFEINE", ":coffee", false),
            new Lamp("LOSING\nIT", ":sanity", true), new Lamp("DOWN", ":down", true),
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

    static boolean lit(Lamp l, JSONObject v) {
        if (v == null) return false;
        if (!l.effect.startsWith(":")) {
            JSONArray fx = v.optJSONArray("effects");
            if (fx != null) for (int i = 0; i < fx.length(); i++) {
                JSONObject e = fx.optJSONObject(i);
                if (e != null && l.effect.equals(e.optString("name"))) return true;
            }
            return false;
        }
        switch (l.effect) {
            case ":starving": return v.optDouble("food", 100) < 15;
            case ":exhausted": return v.optBoolean("exhausted", false) || v.optDouble("sleep", 100) < 10;
            case ":burning": return v.optBoolean("burning", false);
            case ":radiation": return v.optDouble("radiation", 0) > 0.05;
            case ":air": return v.optBoolean("underwater", false) && v.optDouble("air", 100) < 60;
            case ":coffee": return v.optDouble("coffee", 0) > 0;
            case ":sanity": {
                double s = sanity01(v);
                return v.optBoolean("sanityOn", true) && !Double.isNaN(s) && s < 0.3;
            }
            case ":down": return v.optBoolean("dead", false) || v.optBoolean("ragdoll", false);
            default: return false;
        }
    }

    /** Text for the detail screen: active effects with time left, plus the readings behind the lamps. */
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
        double coffee = v.optDouble("coffee", 0);
        if (coffee > 0) b.append(String.format(Locale.US, "CAFFEINE  %d\n", (int) coffee));
        int tier = v.optInt("sanityTier", 0);
        if (tier > 0) b.append("SANITY EVENTS  TIER ").append(tier).append('\n');
        return b.toString().trim();
    }

    // ---------------------------------------------------------------- views

    /** A horizontal LED bar meter in a recessed window: label, 20 segments, value readout. */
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
            // recessed window
            p.setShader(null);
            p.setColor(VotvTheme.EDGE);
            r.set(0, 0, w, h);
            c.drawRoundRect(r, t.px(10), t.px(10), p);
            p.setShader(new LinearGradient(0, 0, 0, h, Color.parseColor("#0b1a12"), VotvTheme.SCREEN, Shader.TileMode.CLAMP));
            r.inset(t.px(3), t.px(3));
            c.drawRoundRect(r, t.px(8), t.px(8), p);
            p.setShader(null);

            // label on top, readout on the right
            p.setTypeface(t.mono);
            p.setTextSize(t.px(24));
            p.setColor(VotvTheme.DIM);
            c.drawText(label, pad + t.px(4), pad + t.px(22), p);
            p.setTextSize(t.px(44));
            p.setTextAlign(Paint.Align.RIGHT);
            boolean low = !Double.isNaN(frac) && frac < 0.25;
            boolean blinkOff = low && (SystemClock.uptimeMillis() / 500) % 2 == 1;
            p.setColor(Double.isNaN(frac) ? VotvTheme.DIM : low ? VotvTheme.RED : color);
            if (!blinkOff) c.drawText(readout, w - pad - t.px(4), h - pad - t.px(6), p);
            p.setTextAlign(Paint.Align.LEFT);

            // segments
            int n = 20;
            float top = pad + t.px(34), bottom = h - pad - t.px(4);
            float left = pad + t.px(4), right = w - pad - t.px(150);
            float gap = t.px(4), sw = (right - left - gap * (n - 1)) / n;
            int on = Double.isNaN(frac) ? 0 : (int) Math.ceil(Math.max(0, Math.min(1, frac)) * n);
            for (int i = 0; i < n; i++) {
                float x = left + i * (sw + gap);
                r.set(x, top, x + sw, bottom);
                boolean lit = i < on && !blinkOff;
                int col = low ? VotvTheme.RED : color;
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

    /** A 4x4 grid of square indicator lamps, like an aircraft warning panel. */
    static final class Annunciator extends View {
        private final VotvTheme t;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF r = new RectF();
        private final boolean[] lit = new boolean[LAMPS.length];

        Annunciator(Context c, VotvTheme t) { super(c); this.t = t; }

        void set(JSONObject vitals) {
            boolean changed = false;
            for (int i = 0; i < LAMPS.length; i++) {
                boolean l = lit(LAMPS[i], vitals);
                if (l != lit[i]) { lit[i] = l; changed = true; }
            }
            if (changed) invalidate();
        }

        @Override protected void onDraw(Canvas c) {
            int cols = 4, rows = (LAMPS.length + cols - 1) / cols;
            float gap = t.px(10);
            float cw = (getWidth() - gap * (cols - 1)) / cols, ch = (getHeight() - gap * (rows - 1)) / rows;
            p.setTypeface(t.mono);
            p.setTextAlign(Paint.Align.CENTER);
            p.setTextSize(t.px(21));
            for (int i = 0; i < LAMPS.length; i++) {
                float x = (i % cols) * (cw + gap), y = (i / cols) * (ch + gap);
                r.set(x, y, x + cw, y + ch);
                // bezel
                p.setShader(null);
                p.setColor(VotvTheme.EDGE);
                c.drawRoundRect(r, t.px(6), t.px(6), p);
                r.inset(t.px(4), t.px(4));
                int on = LAMPS[i].danger ? VotvTheme.RED : VotvTheme.AMBER;
                if (lit[i]) {
                    p.setShader(new LinearGradient(0, r.top, 0, r.bottom, brighten(on), on, Shader.TileMode.CLAMP));
                } else {
                    p.setColor(Color.rgb(Color.red(on) / 6 + 14, Color.green(on) / 6 + 12, Color.blue(on) / 6 + 10));
                }
                c.drawRoundRect(r, t.px(4), t.px(4), p);
                p.setShader(null);
                // glass highlight
                p.setColor(Color.argb(lit[i] ? 60 : 22, 255, 255, 255));
                c.drawRoundRect(r.left + t.px(3), r.top + t.px(3), r.right - t.px(3), r.top + (r.bottom - r.top) * 0.32f, t.px(3), t.px(3), p);
                p.setColor(lit[i] ? Color.parseColor("#1a0c06") : Color.argb(110, Color.red(on), Color.green(on), Color.blue(on)));
                String[] lines = LAMPS[i].label.split("\n");
                float lh = t.px(24), cy = r.centerY() - (lines.length - 1) * lh / 2 + t.px(8);
                for (int k = 0; k < lines.length; k++) c.drawText(lines[k], r.centerX(), cy + k * lh, p);
            }
        }

        private static int brighten(int c) {
            return Color.rgb(Math.min(255, Color.red(c) + 60), Math.min(255, Color.green(c) + 60), Math.min(255, Color.blue(c) + 60));
        }
    }

    // ---------------------------------------------------------------- page

    interface Live { void onLive(GameLink.Listener l); }

    static View build(Context ctx, VotvTheme t, boolean linkOn, Live live) {
        int g = t.px(18);
        LinearLayout page = new LinearLayout(ctx);
        page.setOrientation(LinearLayout.HORIZONTAL);

        LinearLayout left = col(ctx, t.px(12));
        left.setBackground(t.panel());
        left.setPadding(t.px(28), t.px(26), t.px(28), t.px(30));
        page.addView(left, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1));
        LinearLayout gapView = new LinearLayout(ctx);
        page.addView(gapView, new LinearLayout.LayoutParams(g, 1));
        LinearLayout right = col(ctx, t.px(12));
        right.setBackground(t.panel());
        right.setPadding(t.px(28), t.px(26), t.px(28), t.px(30));
        page.addView(right, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1));

        left.addView(tape(ctx, t, "VITALS"));
        Meter health = new Meter(ctx, t, "HEALTH", VotvTheme.RED);
        Meter food = new Meter(ctx, t, "FOOD", VotvTheme.AMBER);
        Meter sleep = new Meter(ctx, t, "SLEEP", SLEEP);
        Meter sanity = new Meter(ctx, t, "SANITY", SANITY);
        for (Meter m : new Meter[]{health, food, sleep, sanity}) {
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1);
            lp.topMargin = t.px(12);
            left.addView(m, lp);
        }

        right.addView(tape(ctx, t, "CONDITIONS"));
        Annunciator lamps = new Annunciator(ctx, t);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 3);
        lp.topMargin = t.px(14);
        right.addView(lamps, lp);
        TextView detail = t.text(linkOn ? "WAITING FOR GAME LINK" : "Turn on Game link (beta) in the launcher's settings to see your character here.",
                22, VotvTheme.GREEN, true);
        detail.setBackground(t.screen());
        detail.setPadding(t.px(16), t.px(12), t.px(16), t.px(12));
        detail.setGravity(Gravity.TOP | Gravity.START);
        LinearLayout.LayoutParams dp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 2);
        dp.topMargin = t.px(14);
        right.addView(detail, dp);

        if (linkOn) live.onLive(st -> {
            JSONObject v = st == null || !st.optBoolean("game", false) ? null : st.optJSONObject("vitals");
            if (v == null) {
                for (Meter m : new Meter[]{health, food, sleep, sanity}) m.set(Double.NaN, "--");
                lamps.set(null);
                detail.setText("WAITING FOR GAME LINK");
                return;
            }
            double max = v.optDouble("maxHealth", 100);
            if (!(max > 0)) max = 100;
            setPct(health, v.optDouble("health", Double.NaN), max);
            setPct(food, v.optDouble("food", Double.NaN), 100);
            setPct(sleep, v.optDouble("sleep", Double.NaN), 100);
            double s = sanity01(v);
            if (!v.optBoolean("sanityOn", true)) sanity.set(Double.NaN, "OFF");
            else sanity.set(s, Double.isNaN(s) ? "--" : Math.round(s * 100) + "%");
            lamps.set(v);
            detail.setText(details(v));
        });
        return page;
    }

    private static void setPct(Meter m, double v, double max) {
        if (Double.isNaN(v)) { m.set(Double.NaN, "--"); return; }
        double f = v / max;
        m.set(f, Math.round(Math.max(0, f) * 100) + "%");
    }

    private static LinearLayout col(Context ctx, int pad) {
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
