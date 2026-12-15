package com.winlator.cmod.thor;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.winlator.cmod.xserver.Window;
import com.winlator.cmod.xserver.WindowManager;
import com.winlator.cmod.xserver.XServer;

import org.json.JSONObject;

/**
 * Standby screen the bottom panel shows while the game is still starting, so the controls only
 * appear once the game is up. Without the game link we go by the game's X window: once it is
 * mapped at full size we wait a short grace period for the first load. With the game link, the
 * controls appear as soon as the mod reports a running game. SHOW CONTROLS always skips ahead.
 */
final class VotvStandby {
    interface OnReady { void onReady(); }

    static final String GAME_WINDOW = "votv-win64-shipping";
    /** After the game window appears, how long the first load usually keeps the screen busy. */
    static final long GRACE_MS = 20000;
    /** With the link on, fall back to the window rule if the mod never reports in. */
    static final long LINK_FALLBACK_MS = 90000;

    private final VotvTheme t;
    private final XServer xServer;
    private final boolean linkOn;
    private final OnReady onReady;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final FrameLayout view;
    private TextView status, cursor;
    private boolean done, windowUp;
    private long windowAt;

    private final WindowManager.OnWindowModificationListener windows = new WindowManager.OnWindowModificationListener() {
        @Override public void onMapWindow(Window w) { if (isGameWindow(w)) main.post(VotvStandby.this::gameWindowUp); }
    };

    private final Runnable blink = new Runnable() {
        @Override public void run() {
            if (done) return;
            cursor.setVisibility(cursor.getVisibility() == View.VISIBLE ? View.INVISIBLE : View.VISIBLE);
            main.postDelayed(this, 600);
        }
    };

    private final Runnable graceOver = this::onGraceOver;

    private void onGraceOver() { if (!linkOn) ready(); }
    private final Runnable linkFallback = this::ready;

    VotvStandby(Context ctx, VotvTheme t, XServer xServer, boolean linkOn, OnReady onReady) {
        this.t = t;
        this.xServer = xServer;
        this.linkOn = linkOn;
        this.onReady = onReady;
        view = build(ctx);
    }

    View view() { return view; }
    boolean isDone() { return done; }

    void start() {
        main.post(blink);
        if (xServer != null) {
            xServer.windowManager.addOnWindowModificationListener(windows);
            Window w = xServer.windowManager.findWindowByProcessName(GAME_WINDOW);
            if (isGameWindow(w)) gameWindowUp();
        }
    }

    /** Game-link state: a live game means we're in. */
    void onLive(JSONObject s) {
        if (!done && s != null && s.optBoolean("game", false)) ready();
    }

    void stop() {
        main.removeCallbacksAndMessages(null);
        if (xServer != null) xServer.windowManager.removeOnWindowModificationListener(windows);
    }

    private static boolean isGameWindow(Window w) {
        if (w == null || !w.attributes.isMapped()) return false;
        String cls = w.getClassName();
        return cls != null && cls.toLowerCase(java.util.Locale.ROOT).contains(GAME_WINDOW)
                && w.getWidth() >= 640 && w.getHeight() >= 360;
    }

    private void gameWindowUp() {
        if (done || windowUp) return;
        windowUp = true;
        windowAt = System.currentTimeMillis();
        status.setText(linkOn ? "GAME WINDOW OPEN\nWAITING FOR THE GAME LINK" : "GAME WINDOW OPEN\nLOADING THE WORLD");
        main.postDelayed(graceOver, GRACE_MS);
        if (linkOn) main.postDelayed(linkFallback, LINK_FALLBACK_MS);
    }

    private void ready() {
        if (done) return;
        done = true;
        stop();
        onReady.onReady();
    }

    // ---------------------------------------------------------------- look
    private FrameLayout build(Context ctx) {
        FrameLayout root = new FrameLayout(ctx);
        root.setBackground(t.chassis());
        root.setClickable(true);   // nothing underneath can be pressed while on standby

        LinearLayout plate = new LinearLayout(ctx);
        plate.setOrientation(LinearLayout.VERTICAL);
        plate.setGravity(Gravity.CENTER_HORIZONTAL);
        plate.setBackground(t.panel());
        plate.setPadding(t.px(40), t.px(36), t.px(40), t.px(36));

        LinearLayout tapeRow = new LinearLayout(ctx);
        tapeRow.setGravity(Gravity.CENTER_VERTICAL);
        tapeRow.addView(t.tape("BOTTOM SCREEN"));
        View stripe = new View(ctx);
        stripe.setBackground(t.hazard());
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(0, t.px(12), 1);
        slp.leftMargin = t.px(18);
        tapeRow.addView(stripe, slp);
        plate.addView(tapeRow, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // CRT with a dish glyph, STANDBY and a blinking cursor
        FrameLayout crt = new FrameLayout(ctx);
        crt.setBackground(t.screen());
        LinearLayout inner = new LinearLayout(ctx);
        inner.setOrientation(LinearLayout.VERTICAL);
        inner.setGravity(Gravity.CENTER);
        inner.addView(new DishGlyph(ctx), new LinearLayout.LayoutParams(t.px(300), t.px(220)));
        LinearLayout word = new LinearLayout(ctx);
        word.setGravity(Gravity.CENTER);
        TextView standby = t.textExact("STANDBY", 92, VotvTheme.GREEN, t.mono);
        standby.setShadowLayer(t.px(14), 0, 0, VotvTheme.GREEN);
        word.addView(standby);
        cursor = t.textExact("_", 92, VotvTheme.GREEN, t.mono);
        cursor.setShadowLayer(t.px(14), 0, 0, VotvTheme.GREEN);
        word.addView(cursor);
        inner.addView(word);
        status = t.textExact("WAITING FOR THE GAME TO START", 34, VotvTheme.AMBER, t.mono);
        status.setGravity(Gravity.CENTER);
        inner.addView(status);
        crt.addView(inner, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1);
        clp.topMargin = t.px(24);
        clp.bottomMargin = t.px(24);
        plate.addView(crt, clp);

        TextView hint = t.textExact("Controls appear here once the game is running.", 30, VotvTheme.DIM, t.ui);
        hint.setGravity(Gravity.CENTER);
        plate.addView(hint);
        TextView skip = t.button("SHOW CONTROLS NOW", 30);
        skip.setOnClickListener(v -> ready());
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(t.px(520), t.px(96));
        blp.topMargin = t.px(18);
        plate.addView(skip, blp);

        int safe = t.px(VotvTheme.SAFE_INSET + 10);
        FrameLayout.LayoutParams plp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
        plp.setMargins(safe, safe, safe, safe);
        root.addView(plate, plp);
        return root;
    }

    /** A radio dish on a mast, drawn in phosphor green. Original artwork. */
    private final class DishGlyph extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        DishGlyph(Context c) { super(c); }

        @Override protected void onDraw(Canvas c) {
            float w = getWidth(), h = getHeight();
            int g = VotvTheme.GREEN;
            p.setColor(g);
            p.setShadowLayer(t.px(10), 0, 0, g);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setStrokeWidth(t.px(6));
            // bowl, tilted up and to the right
            c.save();
            c.rotate(30, w * 0.42f, h * 0.48f);
            RectF bowl = new RectF(w * 0.12f, h * 0.18f, w * 0.72f, h * 0.78f);
            c.drawArc(bowl, 20, 140, false, p);
            c.drawLine(bowl.centerX(), bowl.centerY() + bowl.height() * 0.05f, bowl.centerX(), bowl.top + bowl.height() * 0.15f, p);
            p.setStyle(Paint.Style.FILL);
            c.drawCircle(bowl.centerX(), bowl.top + bowl.height() * 0.12f, t.px(7), p);
            c.restore();
            // mast and base
            p.setStyle(Paint.Style.STROKE);
            c.drawLine(w * 0.42f, h * 0.62f, w * 0.42f, h * 0.92f, p);
            c.drawLine(w * 0.24f, h * 0.94f, w * 0.60f, h * 0.94f, p);
            // signal arcs, coming in from the upper right
            p.clearShadowLayer();
            p.setStrokeWidth(t.px(4));
            for (int i = 0; i < 3; i++) {
                float r = t.px(16 + i * 18);
                p.setAlpha(230 - i * 60);
                c.drawArc(w * 0.70f - r, h * 0.30f - r, w * 0.70f + r, h * 0.30f + r, -80, 70, false, p);
            }
            p.setAlpha(255);
            p.clearShadowLayer();
        }
    }
}
