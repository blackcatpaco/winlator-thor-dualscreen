package com.winlator.cmod.thor;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.preference.PreferenceManager;

import com.winlator.cmod.xserver.Pointer;
import com.winlator.cmod.xserver.XKeycode;
import com.winlator.cmod.xserver.XServer;

import org.json.JSONArray;
import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * Voices of the Void bottom-screen panel. Controls drive the game through input injection;
 * with the game link on (ThorLink mod), pages also show live game state.
 * Pages: DOWNLOAD, COORDS, MAP, BASE, KIT, plus ATV (opened from KIT).
 * Design: /second-screen/DESIGN.md in the project files.
 */
public class VotvPanel implements BottomPanel {
    private static final String[] TABS = {"DOWNLOAD", "COORDS", "MAP", "BASE", "KIT", "GAME"};
    private static final int SETUP_TAB = 5;
    private static final String PREF_NOTES = "thor_votv_notes";
    private static final String PREF_JOBS = "thor_votv_jobs";
    private static final String PREF_TAB = "thor_votv_tab";

    private Context ctx;
    private VotvTheme t;
    private VotvControls ctl;
    private SharedPreferences prefs;
    private FrameLayout content;
    private final TextView[] tabViews = new TextView[TABS.length];
    private final Handler main = new Handler(Looper.getMainLooper());
    private Runnable clockTick;

    private FrameLayout host;
    private InputBridge bridge;

    // ---- game link (optional): live state from the ThorLink mod
    private GameLink link;
    private JSONObject live;
    private final List<GameLink.Listener> pageListeners = new ArrayList<>();
    private VotvStandby standby;
    private XServer xServer;
    private final GameLink.Listener linkListener = s -> {
        live = s;
        if (standby != null) standby.onLive(s);
        updateLinkLamp();
        updateClock();
        for (GameLink.Listener l : new ArrayList<>(pageListeners)) l.onState(s);
    };
    private TextView linkLamp;
    private Runnable updateClockNow;

    @Override
    public View createView(Context context, XServer xServer) {
        ctx = context;
        prefs = PreferenceManager.getDefaultSharedPreferences(context);
        this.xServer = xServer;
        bridge = new InputBridge(xServer);
        host = new FrameLayout(ctx);
        if (ThorLink.isEnabled(ctx)) {
            java.io.File dir = ThorLink.linkDir(ctx);
            if (dir != null) {
                link = new GameLink(dir);
                link.start();
            }
        }
        // Standby screen until the game is up, so the controls don't show over a loading game.
        standby = new VotvStandby(ctx, new VotvTheme(ctx, true), xServer, link != null, () -> {
            View v = standby.view();
            if (v.getParent() != null) host.removeView(v);
        });
        build();
        standby.start();
        if (link != null) link.addListener(linkListener);
        return host;
    }

    /** (Re)builds the whole panel, e.g. after the game's art has been loaded. */
    private void build() {
        if (clockTick != null) main.removeCallbacks(clockTick);
        if (ctl != null) ctl.release();
        t = new VotvTheme(ctx, true);
        ctl = new VotvControls(t, bridge);
        host.removeAllViews();

        LinearLayout root = new LinearLayout(ctx);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackground(t.chassis());

        // Selector bar. Inset from the sides so nothing sits under the screen's rounded corners.
        LinearLayout nav = new LinearLayout(ctx);
        nav.setGravity(Gravity.CENTER_VERTICAL);
        nav.setPadding(t.px(VotvTheme.SAFE_INSET + 40), t.px(6), t.px(VotvTheme.SAFE_INSET + 40), 0);
        for (int i = 0; i < TABS.length; i++) {
            final int idx = i;
            TextView tab = t.textExact(TABS[i], 25, VotvTheme.TEXT, t.ui);
            tab.setGravity(Gravity.CENTER);
            tab.setPadding(0, 0, 0, t.px(14));
            tab.setShadowLayer(t.px(1.5f), 0, t.px(2), Color.BLACK);
            tab.setOnClickListener(v -> showTab(idx));
            tabViews[i] = tab;
            nav.addView(tab, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1));
        }
        if (link != null) {
            linkLamp = t.textExact("LINK", 19, VotvTheme.DIM, t.mono);
            linkLamp.setGravity(Gravity.CENTER);
            linkLamp.setContentDescription("Game link status");
            nav.addView(linkLamp, new LinearLayout.LayoutParams(t.px(62), ViewGroup.LayoutParams.MATCH_PARENT));
            updateLinkLamp();
        }
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(t.px(246), t.px(104));
        clp.leftMargin = t.px(8);
        nav.addView(nixieClock(), clp);
        root.addView(nav, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, t.px(112)));
        View stripe = new View(ctx);
        stripe.setBackground(t.hazard());
        root.addView(stripe, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, t.px(12)));

        content = new FrameLayout(ctx);
        int safe = t.px(VotvTheme.SAFE_INSET);
        content.setPadding(safe, t.px(18), safe, safe);
        root.addView(content, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));

        showTab(Math.max(0, Math.min(TABS.length - 1, prefs.getInt(PREF_TAB, 0))));
        host.addView(root);
        if (standby != null && !standby.isDone()) {
            View v = standby.view();
            if (v.getParent() != null) ((ViewGroup) v.getParent()).removeView(v);
            host.addView(v);
        }
    }

    private Runnable quitAction;

    @Override
    public void setQuitAction(Runnable quit) { this.quitAction = quit; }

    @Override
    public void setVisible(boolean visible) {
        if (link != null) link.setPaused(!visible);
    }

    @Override
    public void onDetach() {
        if (standby != null) standby.stop();
        if (clockTick != null) main.removeCallbacks(clockTick);
        if (ctl != null) ctl.release();
        if (link != null) {
            link.removeListener(linkListener);
            link.stop();
            link = null;
        }
    }

    private void updateLinkLamp() {
        if (linkLamp == null) return;
        boolean up = live != null && live.optBoolean("game", false);
        linkLamp.setTextColor(up ? VotvTheme.GREEN : live != null ? VotvTheme.AMBER : VotvTheme.DIM);
        if (up) linkLamp.setShadowLayer(t.px(8), 0, 0, VotvTheme.GREEN);
        else linkLamp.setShadowLayer(0, 0, 0, 0);
    }

    private void updateClock() {
        if (updateClockNow != null) updateClockNow.run();
    }

    /** Registers a live-state listener for the current page only (cleared when the page changes). */
    private void onLive(GameLink.Listener l) {
        if (link == null) return;
        pageListeners.add(l);
        l.onState(live);
    }

    private void showTab(int idx) {
        pageListeners.clear();
        if (idx != SETUP_TAB) prefs.edit().putInt(PREF_TAB, idx).apply();
        for (int i = 0; i < tabViews.length; i++) {
            boolean on = i == idx;
            tabViews[i].setTextColor(on ? VotvTheme.AMBER : VotvTheme.TEXT);
            tabViews[i].setBackground(t.tabPlate(on));
        }
        View page;
        switch (idx) {
            case 1: page = coordsPage(); break;
            case 2: page = mapPage(); break;
            case 3: page = basePage(); break;
            case 4: page = kitPage(); break;
            case SETUP_TAB: page = setupPage(); break;
            default: page = downloadPage(); break;
        }
        setPage(page);
    }

    private void setPage(View page) {
        ctl.release();
        content.removeAllViews();
        content.addView(page, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
    }

    private GradientDrawable tabOn() {
        GradientDrawable d = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{VotvTheme.PANEL_TOP, VotvTheme.PANEL_BOTTOM});
        d.setStroke(t.px(1), VotvTheme.AMBER);
        return d;
    }

    // ---------------------------------------------------------------- clock
    private View nixieClock() {
        LinearLayout c = new LinearLayout(ctx);
        c.setGravity(Gravity.CENTER);
        c.setPadding(t.px(10), t.px(3), t.px(10), t.px(3));
        c.setBackground(new ClockHousing());
        VotvNixie.Tube[] tubes = new VotvNixie.Tube[4];
        VotvNixie.Colon colon = new VotvNixie.Colon(ctx, t);
        for (int i = 0; i < 4; i++) {
            tubes[i] = new VotvNixie.Tube(ctx, t);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(t.px(VotvNixie.TUBE_W), t.px(98));
            lp.setMargins(t.px(2), 0, t.px(2), 0);
            if (i == 2) c.addView(colon, new LinearLayout.LayoutParams(t.px(16), t.px(98)));
            c.addView(tubes[i], lp);
        }
        c.setContentDescription("Clock");
        SimpleDateFormat f = new SimpleDateFormat("HHmm", Locale.US);
        // With the game link up the tubes show the in-game time, otherwise the device time.
        updateClockNow = () -> {
            String s = f.format(new Date());
            double h = GameLink.num(live, "clock.hour"), m = GameLink.num(live, "clock.minute");
            boolean game = !Double.isNaN(h) && !Double.isNaN(m);
            if (game) s = String.format(Locale.US, "%02d%02d", (int) h % 24, (int) m % 60);
            String key = s + game;
            if (key.equals(c.getTag())) return;
            c.setTag(key);
            for (int i = 0; i < 4; i++) tubes[i].set(s.charAt(i), game);
            colon.set(game);
            c.setContentDescription(game ? "In-game time" : "Clock");
        };
        clockTick = new Runnable() {
            @Override public void run() {
                updateClockNow.run();
                main.postDelayed(this, 15000);
            }
        };
        clockTick.run();
        return c;
    }

    /** Riveted steel box with a dark window the tubes sit in. */
    private final class ClockHousing extends android.graphics.drawable.Drawable {
        private final android.graphics.Paint p = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        @Override public void draw(android.graphics.Canvas cv) {
            android.graphics.RectF r = new android.graphics.RectF(getBounds());
            float rad = t.px(8);
            p.setShader(new android.graphics.LinearGradient(0, r.top, 0, r.bottom,
                    Color.parseColor("#4a4440"), Color.parseColor("#1c1917"), android.graphics.Shader.TileMode.CLAMP));
            cv.drawRoundRect(r, rad, rad, p);
            p.setShader(null);
            android.graphics.RectF win = new android.graphics.RectF(r.left + t.px(6), r.top + t.px(4), r.right - t.px(6), r.bottom - t.px(4));
            p.setColor(Color.parseColor("#070504"));
            cv.drawRoundRect(win, rad * 0.6f, rad * 0.6f, p);
            p.setStyle(android.graphics.Paint.Style.STROKE);
            p.setStrokeWidth(t.px(1.5f));
            p.setColor(Color.argb(60, 255, 255, 255));
            cv.drawLine(r.left + rad, r.top + t.px(1), r.right - rad, r.top + t.px(1), p);
            // the tubes stand on a worn wooden plinth, like a bench-built clock
            float plank = t.px(10);
            android.graphics.RectF wood = new android.graphics.RectF(win.left, win.bottom - plank, win.right, win.bottom);
            p.setStyle(android.graphics.Paint.Style.FILL);
            p.setShader(new android.graphics.LinearGradient(0, wood.top, 0, wood.bottom,
                    Color.parseColor("#a8703a"), Color.parseColor("#55331a"), android.graphics.Shader.TileMode.CLAMP));
            cv.drawRect(wood, p);
            p.setShader(null);
            p.setStrokeWidth(Math.max(1, t.px(0.8f)));
            p.setStyle(android.graphics.Paint.Style.STROKE);
            p.setColor(Color.argb(70, 30, 15, 5));
            for (int i = 1; i < 4; i++) {
                float y = wood.top + plank * i / 4f;
                cv.drawLine(wood.left, y, wood.right, y + t.px(i % 2 == 0 ? 1 : -1), p);
            }
            p.setColor(Color.argb(90, 255, 210, 160));
            cv.drawLine(wood.left, wood.top, wood.right, wood.top, p);
            p.setStyle(android.graphics.Paint.Style.FILL);
            float sr = t.px(3);
            for (float y : new float[]{r.top + t.px(9), r.bottom - t.px(9)}) {
                t.screw(cv, p, r.left + t.px(3) + sr * 0.2f, y, sr, 20);
                t.screw(cv, p, r.right - t.px(3) - sr * 0.2f, y, sr, 70);
            }
        }
        @Override public void setAlpha(int a) {}
        @Override public void setColorFilter(android.graphics.ColorFilter f) {}
        @Override public int getOpacity() { return android.graphics.PixelFormat.TRANSLUCENT; }
    }

    // ---------------------------------------------------------------- layout helpers
    private LinearLayout row(int gap) {
        LinearLayout l = new LinearLayout(ctx);
        l.setOrientation(LinearLayout.HORIZONTAL);
        l.setTag(gap);
        return l;
    }

    private LinearLayout col(int gap) {
        LinearLayout l = new LinearLayout(ctx);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setTag(gap);
        return l;
    }

    /** Adds a child with a weight along the parent's axis, with the parent's gap. */
    private <V extends View> V add(LinearLayout parent, V child, float weight) {
        int gap = parent.getTag() instanceof Integer ? (Integer) parent.getTag() : 0;
        boolean horiz = parent.getOrientation() == LinearLayout.HORIZONTAL;
        LinearLayout.LayoutParams lp = horiz
                ? new LinearLayout.LayoutParams(weight > 0 ? 0 : ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT, weight)
                : new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, weight > 0 ? 0 : ViewGroup.LayoutParams.WRAP_CONTENT, weight);
        if (parent.getChildCount() > 0) {
            if (horiz) lp.leftMargin = gap; else lp.topMargin = gap;
        }
        parent.addView(child, lp);
        return child;
    }

    private LinearLayout panel(LinearLayout inner) {
        inner.setBackground(t.panel());
        inner.setPadding(t.px(28), t.px(26), t.px(28), t.px(30));
        return inner;
    }

    private TextView hint(String s) {
        TextView h = t.text(s, 22, VotvTheme.GREEN, true);
        h.setBackground(t.screen());
        h.setPadding(t.px(14), t.px(10), t.px(14), t.px(10));
        h.setGravity(Gravity.CENTER_VERTICAL);
        return h;
    }

    private LinearLayout tapeRow(String label) {
        LinearLayout r = row(0);
        r.addView(t.tape(label));
        return r;
    }

    /** Art from the player's game, or a plain text plate if it isn't available. */
    private View art(String name, String fallback, float fallbackSize) {
        android.graphics.Bitmap b = t.art.image(name);
        if (b != null) {
            ImageView iv = new ImageView(ctx);
            iv.setImageBitmap(b);
            iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
            return iv;
        }
        TextView tv = t.text(fallback, fallbackSize, VotvTheme.TEXT, false);
        tv.setGravity(Gravity.CENTER);
        GradientDrawable d = new GradientDrawable();
        d.setColor(Color.parseColor("#24272a"));
        d.setStroke(t.px(2), VotvTheme.BORDER);
        tv.setBackground(d);
        return tv;
    }

    // ---------------------------------------------------------------- DOWNLOAD
    private View downloadPage() {
        int g = t.px(18);
        LinearLayout page = col(g);
        LinearLayout knobs = add(page, row(g), 1);
        add(knobs, knobColumn("FREQUENCY", "plate_freq",
                new String[]{"plate_1", "plate_10", "plate_100"}, "fr"), 1);
        add(knobs, knobColumn("POLARITY", "plate_pol",
                new String[]{"plate_1", "plate_5", "plate_15"}, "po"), 1);

        LinearLayout bottom = row(g);
        add(page, bottom, 0).getLayoutParams().height = t.px(120);
        String aim = "AIM AT A KNOB, THEN TURN. 1 CLICK = E + 1 WHEEL TICK.\nFIND IT ON 100 / 15, FINE TUNE ON 10 / 5, THEN 1.";
        TextView status = add(bottom, hint(aim), 3);
        onLive(st -> status.setText(linked(st) ? downloadStatus(st) : aim));
        LinearLayout press = row(0);
        press.setGravity(Gravity.CENTER);
        press.setBackground(t.panel());
        View red = art("red_button", "E", 40);
        red.setContentDescription("Press E");
        red.setOnClickListener(v -> { VotvControls.tick(v); ctl.input.tapKey(XKeycode.KEY_E); });
        press.addView(red, new LinearLayout.LayoutParams(t.px(96), t.px(96)));
        TextView pl = t.text(" PRESS (E)", 22, VotvTheme.TEXT, false);
        press.addView(pl);
        add(bottom, press, 1.4f);
        return page;
    }

    private View knobColumn(String name, String plateRes, String[] stepRes, String liveKey) {
        int g = t.px(14);
        LinearLayout c = panel(col(g));
        LinearLayout head = row(t.px(12));
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.addView(art(plateRes, name.substring(0, 1), 34), new LinearLayout.LayoutParams(t.px(64), t.px(64)));
        TextView tape = t.tape(name);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tlp.leftMargin = t.px(12);
        head.addView(tape, tlp);
        add(c, head, 0);
        if (link != null) {
            TextView readout = t.text("", 22, VotvTheme.GREEN, true);
            readout.setBackground(t.screen());
            readout.setPadding(t.px(12), t.px(6), t.px(12), t.px(6));
            add(c, readout, 0);
            onLive(st -> readout.setText(linked(st)
                    ? "SIGNAL " + fmt(GameLink.num(st, "download." + liveKey), 2)
                      + "   FILTER " + signed(GameLink.num(st, "download." + liveKey + "Offset"))
                      + (Boolean.TRUE.equals(GameLink.bool(st, "download." + liveKey + "Filter")) ? "  ON" : "")
                    : "WAITING FOR GAME LINK"));
        }

        VotvDial dial = new VotvDial(ctx, t);
        dial.setOnStep(ctl::knobStep);
        add(c, dial, 1);

        // step plates: pick which in-game knob you are aiming at
        LinearLayout plates = row(t.px(12));
        TextView[] holders = new TextView[stepRes.length];
        FrameLayout[] frames = new FrameLayout[stepRes.length];
        for (int i = 0; i < stepRes.length; i++) {
            FrameLayout f = new FrameLayout(ctx);
            f.setBackground(t.button());
            f.setClickable(true);
            View iv = art(stepRes[i], "x" + stepRes[i].substring(6), 28);
            // Sit the plate inside the key face: clear of the bevel, the lamp strip and the lip.
            iv.setClipToOutline(true);
            iv.setOutlineProvider(new android.view.ViewOutlineProvider() {
                @Override public void getOutline(View v, android.graphics.Outline o) {
                    o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), t.px(5));
                }
            });
            f.setPadding(t.px(16), t.px(16), t.px(16), t.px(17));
            boolean img = iv instanceof ImageView;
            if (img) ((ImageView) iv).setAdjustViewBounds(true);
            f.addView(iv, new FrameLayout.LayoutParams(img ? FrameLayout.LayoutParams.WRAP_CONTENT
                    : FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT, Gravity.CENTER));
            frames[i] = f;
            add(plates, f, 1);
        }
        for (int i = 0; i < frames.length; i++) {
            final int idx = i;
            frames[i].setOnClickListener(v -> { for (int j = 0; j < frames.length; j++) frames[j].setSelected(j == idx); });
        }
        frames[0].setSelected(true);
        add(c, plates, 0).getLayoutParams().height = t.px(100);

        LinearLayout pm = row(t.px(12));
        add(pm, ctl.action("-", 48, () -> { dial.nudge(-1); ctl.knobStep(-1); }), 1);
        add(pm, ctl.action("+", 48, () -> { dial.nudge(1); ctl.knobStep(1); }), 1);
        add(c, pm, 0).getLayoutParams().height = t.px(84);
        return c;
    }

    // ---------------------------------------------------------------- COORDS
    private View coordsPage() {
        int g = t.px(18);
        LinearLayout page = row(g);
        LinearLayout left = add(page, panel(col(g)), 1.1f);
        add(left, tapeRow("MOVE CURSOR"), 0);
        add(left, wasdPad(false), 1);
        // Coordinates log (B on the real panel): scan arrows and ping results, live from the game link.
        String logHint = "PING ERRORS: 1 DISHES MOVING  2 NO SIGNAL\n3 INVALID OBJECT  4 SENSOR ERROR";
        TextView coordLog = add(left, hint(logHint), 0);
        onLive(st -> {
            if (!linked(st)) { coordLog.setText(logHint); return; }
            String log = GameLink.str(st, "coords.log");
            String[] lines = log == null ? new String[0] : log.trim().split("\n");
            StringBuilder b = new StringBuilder();
            for (int i = Math.max(0, lines.length - 2); i < lines.length; i++) b.append(lines[i].trim()).append('\n');
            double cd = GameLink.num(st, "coords.cooldown");
            b.append(Double.isNaN(cd) || cd <= 0 ? "SCAN READY" : "SCAN COOLDOWN " + fmt(cd, 1) + "s");
            coordLog.setText(b.toString().trim());
        });

        LinearLayout right = add(page, panel(col(t.px(14))), 1);
        add(right, tapeRow("COORDINATES PANEL"), 0);
        LinearLayout seat = row(g);
        add(seat, ctl.key("USE (E)", 26, XKeycode.KEY_E), 1);
        add(seat, ctl.key("LEAVE (ESC)", 26, XKeycode.KEY_ESC), 1);
        add(right, seat, 1);
        add(right, ctl.key("QUICK SCAN (SHIFT)", 26, XKeycode.KEY_SHIFT_L), 1);
        add(right, ctl.key("PING (ENTER)", 26, XKeycode.KEY_ENTER), 1);
        add(right, tapeRow("RADARS"), 0);
        LinearLayout radars = row(g);
        add(radars, ctl.key("1", 34, XKeycode.KEY_1), 1);
        add(radars, ctl.key("2", 34, XKeycode.KEY_2), 1);
        add(radars, ctl.key("3", 34, XKeycode.KEY_3), 1);
        add(radars, ctl.key("ALT", 26, XKeycode.KEY_ALT_L), 1.3f);
        add(right, radars, 1);
        LinearLayout zoom = row(g);
        add(zoom, ctl.key("ZOOM + (E)", 24, XKeycode.KEY_E), 1);
        add(zoom, ctl.key("ZOOM - (Q)", 24, XKeycode.KEY_Q), 1);
        add(right, zoom, 1);
        return page;
    }

    /** W/A/S/D cross. With qe=true it adds Q and E in the top corners. */
    private View wasdPad(boolean qe) {
        int g = t.px(14);
        LinearLayout pad = col(g);
        LinearLayout r1 = add(pad, row(g), 1);
        if (qe) add(r1, ctl.key("Q", 40, XKeycode.KEY_Q), 1); else add(r1, new View(ctx), 1);
        add(r1, ctl.key("W", 44, XKeycode.KEY_W), 1);
        if (qe) add(r1, ctl.key("E", 40, XKeycode.KEY_E), 1); else add(r1, new View(ctx), 1);
        LinearLayout r2 = add(pad, row(g), 1);
        add(r2, ctl.key("A", 44, XKeycode.KEY_A), 1);
        add(r2, ctl.key("S", 44, XKeycode.KEY_S), 1);
        add(r2, ctl.key("D", 44, XKeycode.KEY_D), 1);
        return pad;
    }

    // ---------------------------------------------------------------- MAP
    private static final Object[][] SITES = {
            {"R", 121, 125}, {"T3", 192, 136}, {"S", 433, 125}, {"T", 750, 125}, {"CR3", 48, 205}, {"CR2", 769, 231},
            {"N", 245, 250}, {"O", 620, 250}, {"B", 368, 311}, {"C", 432, 311}, {"D", 495, 311}, {"M", 308, 372},
            {"E", 557, 374}, {"Y", 120, 434}, {"L", 306, 434}, {"A", 432, 434}, {"F", 556, 434}, {"U", 751, 441},
            {"K", 310, 493}, {"G", 560, 493}, {"J", 368, 562}, {"I", 432, 562}, {"H", 494, 562}, {"T1", 688, 557},
            {"T2", 98, 579}, {"Q", 244, 623}, {"P", 619, 623}, {"CR1", 498, 710}, {"X", 120, 743}, {"W", 436, 743},
            {"V", 750, 743}};
    private static final String[] NATO = {"alpha", "bravo", "charlie", "delta", "echo", "foxtrot", "golf", "hotel",
            "india", "juliett", "kilo", "lima", "mike", "november", "oscar", "papa", "quebec", "romeo", "sierra",
            "tango", "uniform", "victor", "whiskey", "xray", "yankee"};

    private static String kind(String id) {
        if (id.startsWith("CR")) return "cr";
        if (id.length() > 1 && id.charAt(0) == 'T') return "tr";
        return "sat";
    }

    private boolean[] mapLayers = {true, true, true};
    private String mapSel = "A";

    private View mapPage() {
        int g = t.px(22);
        LinearLayout page = row(g);
        final int mapSize = t.px(870);
        FrameLayout map = new FrameLayout(ctx);
        map.setBackground(t.screen());
        android.graphics.Bitmap topoBmp = t.art.image("map_topo");
        if (topoBmp != null) {
            ImageView topo = new ImageView(ctx);
            topo.setImageBitmap(topoBmp);
            topo.setScaleType(ImageView.ScaleType.FIT_XY);
            map.addView(topo, new FrameLayout.LayoutParams(mapSize, mapSize));
        }
        map.addView(new GridOverlay(ctx, t), new FrameLayout.LayoutParams(mapSize, mapSize));
        LiveMapOverlay rings = null, you = null;
        if (link != null) {
            rings = new LiveMapOverlay(ctx, t, false);
            you = new LiveMapOverlay(ctx, t, true);
            map.addView(rings, new FrameLayout.LayoutParams(mapSize, mapSize));
        }
        page.addView(map, new LinearLayout.LayoutParams(mapSize, mapSize));

        LinearLayout side = col(t.px(14));
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1);
        slp.leftMargin = g;
        page.addView(side, slp);

        LinearLayout info = panel(col(t.px(10)));
        TextView kindTape = t.tape("SATELLITE DISH");
        TextView selId = t.text("A", 44, VotvTheme.GREEN, true);
        TextView selInfo = t.text("", 24, VotvTheme.GREEN, true);
        selInfo.setBackground(t.screen());
        selInfo.setPadding(t.px(12), t.px(10), t.px(12), t.px(10));
        TextView selLive = t.text("", 22, VotvTheme.AMBER, true);
        TextView cal = t.button("CALIBRATE", 22);
        TextView calNote = t.text("Types the command into the console:\nstand at the terminal first.", 16, VotvTheme.DIM, false);

        TextView[] siteViews = new TextView[SITES.length];
        Runnable refresh = new Runnable() {
            @Override public void run() {
                for (int i = 0; i < SITES.length; i++) {
                    String id = (String) SITES[i][0];
                    String k = kind(id);
                    int layer = k.equals("sat") ? 0 : k.equals("tr") ? 1 : 2;
                    siteViews[i].setVisibility(mapLayers[layer] ? View.VISIBLE : View.GONE);
                    boolean on = id.equals(mapSel);
                    GradientDrawable d = new GradientDrawable();
                    d.setColor(on ? VotvTheme.AMBER : Color.argb(217, 6, 20, 12));
                    d.setCornerRadius(k.equals("cr") ? t.px(22) : k.equals("tr") ? 0 : t.px(4));
                    d.setStroke(t.px(2), on ? VotvTheme.AMBER : Color.parseColor("#1f6a40"));
                    siteViews[i].setBackground(d);
                    siteViews[i].setTextColor(on ? Color.parseColor("#1a1206")
                            : k.equals("sat") ? VotvTheme.GREEN : k.equals("tr") ? Color.parseColor("#ffd27a") : Color.parseColor("#9ad8ff"));
                }
                Object[] cur = find(mapSel);
                String k = kind(mapSel);
                kindTape.setText(k.equals("sat") ? "DISH" : k.equals("tr") ? "TRANSFORMER" : "CR SITE");
                selId.setText(mapSel);
                int x = (Integer) cur[1], y = (Integer) cur[2];
                String grid = "ABCDEFGH".charAt(Math.min(7, (int) (x / 108.75f))) + "" + (Math.min(7, (int) (y / 108.75f)) + 1);
                String s = "GRID " + grid + "\nNEAR T " + nearest(cur, "tr") + "\nNEAR " + nearest(cur, "cr");
                if (k.equals("sat")) s = nato(mapSel).toUpperCase(Locale.US) + "\n" + s;
                selInfo.setText(s);
                cal.setVisibility(k.equals("sat") ? View.VISIBLE : View.GONE);
                calNote.setVisibility(View.GONE);
                cal.setText("CALIBRATE\nsd.cal " + (k.equals("sat") ? nato(mapSel) : ""));
            }
        };
        for (int i = 0; i < SITES.length; i++) {
            String id = (String) SITES[i][0];
            TextView b = t.textExact(id, 32, VotvTheme.GREEN, t.mono);
            b.setGravity(Gravity.CENTER);
            b.setPadding(t.px(6), 0, t.px(6), 0);
            b.setMinWidth(t.px(44));
            int w = t.px(id.length() > 1 ? 80 : 50), h = t.px(50);
            FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(w, h);
            lp.leftMargin = t.px((Integer) SITES[i][1]) - w / 2;
            lp.topMargin = t.px((Integer) SITES[i][2]) - h / 2;
            b.setOnClickListener(v -> { mapSel = id; refresh.run(); });
            b.setContentDescription(id);
            siteViews[i] = b;
            map.addView(b, lp);
        }

        String[] layerNames = {"DISHES A-Y", "TRANSFORMERS", "CR SITES"};
        for (int i = 0; i < 3; i++) {
            final int idx = i;
            TextView lb = t.button(layerNames[i], 20);
            lb.setSelected(mapLayers[i]);
            lb.setOnClickListener(v -> { mapLayers[idx] = !mapLayers[idx]; v.setSelected(mapLayers[idx]); refresh.run(); });
            add(side, lb, 0).getLayoutParams().height = t.px(58);
        }
        add(info, row(0), 0).addView(kindTape);
        add(info, selId, 0);
        add(info, selInfo, 0);
        add(info, new View(ctx), 1);
        add(info, cal, 0).getLayoutParams().height = t.px(96);
        add(info, calNote, 0);
        cal.setOnClickListener(v -> {
            VotvControls.tick(v);
            ctl.input.typeText("sd.cal " + nato(mapSel));
            ctl.input.tapKey(XKeycode.KEY_ENTER);
        });
        add(side, info, 1);
        refresh.run();
        if (link != null) {
            map.addView(you, new FrameLayout.LayoutParams(mapSize, mapSize));
            add(info, selLive, 0);
            final LiveMapOverlay ringsF = rings, youF = you;
            onLive(st -> {
                MapFit fit = linked(st) ? MapFit.from(st.optJSONArray("dishes")) : null;
                ringsF.update(st, fit);
                youF.update(st, fit);
                if (!linked(st)) { selLive.setText("WAITING FOR GAME LINK"); return; }
                StringBuilder b = new StringBuilder();
                double c = MapFit.calibrationOf(st.optJSONArray("dishes"), mapSel);
                if (!Double.isNaN(c)) b.append("CALIBRATION ").append(pct(MapFit.calibration01(st.optJSONArray("dishes"), c) )).append('\n');
                float[] me = fit == null ? null : fit.player(st);
                b.append(me == null ? "YOU: --" : "YOU: GRID " + "ABCDEFGH".charAt(clamp((int) (me[0] / 108.75f))) + (clamp((int) (me[1] / 108.75f)) + 1));
                selLive.setText(b);
            });
        }
        return page;
    }

    private static int clamp(int i) { return Math.max(0, Math.min(7, i)); }

    /**
     * World-to-map transform fitted from the dishes the mod reports: each dish's world X/Y
     * against its letter's spot on the map (SITES). Least squares, 2D affine.
     */
    static final class MapFit {
        final double[] ax, ay;   // map = a0*x + a1*y + a2

        private MapFit(double[] ax, double[] ay) { this.ax = ax; this.ay = ay; }

        static String letterOf(JSONObject d) {
            String name = d.optString("name", "").toLowerCase(Locale.US);
            for (int i = 0; i < NATO.length; i++) if (!name.isEmpty() && name.contains(NATO[i])) return String.valueOf((char) ('A' + i));
            int idx = d.optInt("i", -1);
            return idx >= 0 && idx < 25 ? String.valueOf((char) ('A' + idx)) : null;
        }

        static double calibrationOf(JSONArray dishes, String letter) {
            if (dishes == null) return Double.NaN;
            for (int i = 0; i < dishes.length(); i++) {
                JSONObject d = dishes.optJSONObject(i);
                if (d != null && letter.equals(letterOf(d)) && d.has("cal")) return d.optDouble("cal", Double.NaN);
            }
            return Double.NaN;
        }

        /** Calibration as 0..1 whether the game stores 0..1 or 0..100. */
        static double calibration01(JSONArray dishes, double v) {
            double max = 0;
            if (dishes != null) for (int i = 0; i < dishes.length(); i++) {
                JSONObject d = dishes.optJSONObject(i);
                if (d != null) max = Math.max(max, d.optDouble("cal", 0));
            }
            return max > 1.5 ? v / 100.0 : v;
        }

        static MapFit from(JSONArray dishes) {
            if (dishes == null) return null;
            List<double[]> pts = new ArrayList<>();
            for (int i = 0; i < dishes.length(); i++) {
                JSONObject d = dishes.optJSONObject(i);
                if (d == null || !d.has("x") || !d.has("y")) continue;
                String l = letterOf(d);
                if (l == null) continue;
                Object[] site = null;
                for (Object[] st : SITES) if (st[0].equals(l)) site = st;
                if (site == null) continue;
                pts.add(new double[]{d.optDouble("x"), d.optDouble("y"), (Integer) site[1], (Integer) site[2]});
            }
            if (pts.size() < 4) return null;
            double[] ax = solve(pts, 2), ay = solve(pts, 3);
            if (ax == null || ay == null) return null;
            // Reject a bad fit (wrong letters): the dishes must land near their spots.
            double err = 0;
            for (double[] p : pts) {
                double ex = ax[0] * p[0] + ax[1] * p[1] + ax[2] - p[2];
                double ey = ay[0] * p[0] + ay[1] * p[1] + ay[2] - p[3];
                err += ex * ex + ey * ey;
            }
            if (Math.sqrt(err / pts.size()) > 45) return null;
            return new MapFit(ax, ay);
        }

        /** Least squares for target column col: [x y 1] a = t. Returns null if degenerate. */
        private static double[] solve(List<double[]> pts, int col) {
            double[][] m = new double[3][4];
            for (double[] p : pts) {
                double[] r = {p[0], p[1], 1};
                for (int i = 0; i < 3; i++) {
                    for (int j = 0; j < 3; j++) m[i][j] += r[i] * r[j];
                    m[i][3] += r[i] * p[col];
                }
            }
            for (int c = 0; c < 3; c++) {
                int piv = c;
                for (int r = c + 1; r < 3; r++) if (Math.abs(m[r][c]) > Math.abs(m[piv][c])) piv = r;
                if (Math.abs(m[piv][c]) < 1e-9) return null;
                double[] tmp = m[c]; m[c] = m[piv]; m[piv] = tmp;
                for (int r = 0; r < 3; r++) {
                    if (r == c) continue;
                    double f = m[r][c] / m[c][c];
                    for (int k = c; k < 4; k++) m[r][k] -= f * m[c][k];
                }
            }
            return new double[]{m[0][3] / m[0][0], m[1][3] / m[1][1], m[2][3] / m[2][2]};
        }

        float[] map(double x, double y) {
            return new float[]{(float) (ax[0] * x + ax[1] * y + ax[2]), (float) (ay[0] * x + ay[1] * y + ay[2])};
        }

        /** Player position on the map plus a unit heading vector, or null. */
        float[] player(JSONObject s) {
            double x = GameLink.num(s, "player.x"), y = GameLink.num(s, "player.y");
            if (Double.isNaN(x) || Double.isNaN(y)) return null;
            float[] p = map(x, y);
            double yaw = Math.toRadians(GameLink.num(s, "player.yaw"));
            if (Double.isNaN(yaw)) return new float[]{p[0], p[1], 0, 0};
            double dx = Math.cos(yaw), dy = Math.sin(yaw);
            double hx = ax[0] * dx + ax[1] * dy, hy = ay[0] * dx + ay[1] * dy;
            double len = Math.hypot(hx, hy);
            return new float[]{p[0], p[1], (float) (hx / len), (float) (hy / len)};
        }
    }

    /** Dish calibration rings (under the labels) or the player's arrow (on top), from the game link. */
    private static class LiveMapOverlay extends View {
        private final VotvTheme t;
        private final boolean player;
        private final android.graphics.Paint p = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        private final android.graphics.Path arrow = new android.graphics.Path();
        private JSONObject s;
        private MapFit fit;

        LiveMapOverlay(Context c, VotvTheme t, boolean player) {
            super(c);
            this.t = t;
            this.player = player;
            setWillNotDraw(false);
        }

        void update(JSONObject s, MapFit fit) {
            this.s = linked(s) ? s : null;
            this.fit = fit;
            invalidate();
        }

        @Override protected void onDraw(android.graphics.Canvas c) {
            if (s == null) return;
            float k = t.px(1000) / 1000f;
            if (!player) {
                JSONArray dishes = s.optJSONArray("dishes");
                if (dishes == null) return;
                p.setStyle(android.graphics.Paint.Style.STROKE);
                p.setStrokeWidth(t.px(4));
                for (int i = 0; i < dishes.length(); i++) {
                    JSONObject d = dishes.optJSONObject(i);
                    if (d == null || !d.has("cal")) continue;
                    String l = MapFit.letterOf(d);
                    Object[] site = l == null ? null : find(l);
                    if (site == null || !site[0].equals(l)) continue;
                    double cal = MapFit.calibration01(dishes, d.optDouble("cal"));
                    p.setColor(cal >= 0.95 ? VotvTheme.GREEN : cal >= 0.5 ? VotvTheme.AMBER : VotvTheme.RED);
                    c.drawCircle((Integer) site[1] * k, (Integer) site[2] * k, t.px(31), p);
                }
                return;
            }
            float[] me = fit == null ? null : fit.player(s);
            if (me == null) return;
            float x = me[0] * k, y = me[1] * k, r = t.px(18);
            float hx = me[2], hy = me[3];
            if (hx == 0 && hy == 0) hy = -1;
            arrow.reset();
            arrow.moveTo(x + hx * r * 1.4f, y + hy * r * 1.4f);
            arrow.lineTo(x - hx * r + hy * r * 0.8f, y - hy * r - hx * r * 0.8f);
            arrow.lineTo(x - hx * r * 0.4f, y - hy * r * 0.4f);
            arrow.lineTo(x - hx * r - hy * r * 0.8f, y - hy * r + hx * r * 0.8f);
            arrow.close();
            p.setStyle(android.graphics.Paint.Style.FILL);
            p.setColor(VotvTheme.AMBER);
            p.setShadowLayer(t.px(8), 0, 0, Color.parseColor("#ff5a00"));
            c.drawPath(arrow, p);
            p.clearShadowLayer();
        }
    }

    private static Object[] find(String id) {
        for (Object[] s : SITES) if (s[0].equals(id)) return s;
        return SITES[0];
    }

    private static String nato(String id) {
        if (id.length() != 1) return "";
        int i = id.charAt(0) - 'A';
        return i >= 0 && i < NATO.length ? NATO[i] : "";
    }

    private static String nearest(Object[] from, String k) {
        String best = "-";
        double bd = Double.MAX_VALUE;
        for (Object[] s : SITES) {
            if (!kind((String) s[0]).equals(k)) continue;
            double d = Math.hypot((Integer) s[1] - (Integer) from[1], (Integer) s[2] - (Integer) from[2]);
            if (d < bd) { bd = d; best = (String) s[0]; }
        }
        return best;
    }

    // ---------------------------------------------------------------- BASE
    private static final String[][] MACROS = {
            {"CALIBRATE ALL", "sd.calall"}, {"TRANSFORMERS", "tr.check"}, {"PING SERVERS", "sv.ping"},
            {"HELP", "help"}};
    private static final String[] JOBS = {"Dish signals for Bao", "Drive box out", "Zip drive hashcodes",
            "Data tapes", "Drone sack"};

    private View basePage() {
        int g = t.px(18);
        LinearLayout page = row(g);

        LinearLayout left = add(page, col(g), 1);
        LinearLayout macros = add(left, panel(col(t.px(12))), 1);
        add(macros, tapeRow("CONSOLE MACROS"), 0);
        for (String[] m : MACROS) add(macros, ctl.macro(m[0] + "   " + m[1], 22, m[1]), 1);
        add(macros, t.text("Stand at the console first. Typed + Enter.", 16, VotvTheme.DIM, false), 0);

        LinearLayout jobs = add(left, panel(col(t.px(8))), 1);
        add(jobs, tapeRow("DAILY JOBS"), 0);
        int done = prefs.getInt(PREF_JOBS, 0);
        TextView[] jobViews = new TextView[JOBS.length];
        for (int i = 0; i < JOBS.length; i++) {
            final int bit = 1 << i;
            TextView j = t.text("", 24, VotvTheme.TEXT, false);
            j.setGravity(Gravity.CENTER_VERTICAL);
            jobViews[i] = j;
            final String name = JOBS[i];
            Runnable draw = () -> {
                boolean on = (prefs.getInt(PREF_JOBS, 0) & bit) != 0;
                j.setText((on ? "[X] " : "[ ] ") + name);
                j.setTextColor(on ? VotvTheme.GREEN : VotvTheme.TEXT);
            };
            j.setOnClickListener(v -> {
                VotvControls.tick(v);
                prefs.edit().putInt(PREF_JOBS, prefs.getInt(PREF_JOBS, 0) ^ bit).apply();
                draw.run();
            });
            draw.run();
            j.setTag(draw);
            add(jobs, j, 1);
        }
        add(jobs, ctl.action("NEW DAY", 22, () -> {
            prefs.edit().putInt(PREF_JOBS, 0).apply();
            for (TextView j : jobViews) ((Runnable) j.getTag()).run();
        }), 0).getLayoutParams().height = t.px(64);

        LinearLayout notes = add(page, panel(col(t.px(12))), 1);
        if (link != null) {
            add(notes, tapeRow("BASE STATUS"), 0);
            TextView base = add(notes, hint(""), 0);
            onLive(st -> base.setText(linked(st) ? baseStatus(st) : "WAITING FOR GAME LINK"));
        }
        add(notes, tapeRow("NOTEPAD"), 0);
        TextView pad = t.text(prefs.getString(PREF_NOTES, "Bao's dishes:\n"), 28, Color.parseColor("#1c1a14"), false);
        pad.setGravity(Gravity.TOP | Gravity.START);
        pad.setTypeface(t.note);
        pad.setPadding(t.px(16), t.px(12), t.px(16), t.px(12));
        pad.setBackgroundColor(Color.parseColor("#e9e2c4"));
        pad.setLineSpacing(t.px(6), 1f);
        add(notes, pad, 1);
        add(notes, ctl.action("WRITE", 22, () -> openNotesKeyboard(pad)), 0).getLayoutParams().height = t.px(64);
        return page;
    }

    private void openNotesKeyboard(TextView pad) {
        StringBuilder sb = new StringBuilder(prefs.getString(PREF_NOTES, "Bao's dishes:\n"));
        Runnable save = () -> prefs.edit().putString(PREF_NOTES, sb.toString()).apply();
        showOverlay(new VotvKeyboard(ctx, t, "NOTEPAD", new VotvKeyboard.Sink() {
            public void text(String s) { sb.append(s); save.run(); pad.setText(sb); }
            public void backspace() { if (sb.length() > 0) sb.setLength(sb.length() - 1); save.run(); pad.setText(sb); }
            public void enter() { sb.append('\n'); save.run(); pad.setText(sb); }
            public void close() { showTab(3); }
        }), pad);
    }

    /** Shows a keyboard over the bottom part of the page, keeping a preview view on top. */
    private void showOverlay(View keyboard, View preview) {
        LinearLayout l = col(t.px(14));
        if (preview != null) {
            ((ViewGroup) preview.getParent()).removeView(preview);
            add(l, preview, 1);
        }
        add(l, keyboard, 2);
        setPage(l);
    }

    // ---------------------------------------------------------------- KIT
    private View kitPage() {
        int g = t.px(14);
        LinearLayout page = col(g);

        LinearLayout hotbar = row(t.px(8));
        for (int i = 1; i <= 10; i++) {
            int n = i % 10;
            add(hotbar, ctl.key(String.valueOf(n), 30, XKeycode.valueOf("KEY_" + n)), 1);
        }
        add(hotbar, ctl.key("INV", 22, XKeycode.KEY_TAB), 1.4f);
        add(page, hotbar, 0).getLayoutParams().height = t.px(76);

        LinearLayout mid = add(page, row(g), 1);
        LinearLayout actions = add(mid, panel(col(t.px(8))), 1.15f);
        Object[][] grid = {
                {"FLASH F", XKeycode.KEY_F}, {"ZOOM X", XKeycode.KEY_X}, {"CROUCH", XKeycode.KEY_CTRL_L},
                {"JUMP", XKeycode.KEY_SPACE}, {"HOLD R", XKeycode.KEY_R}, {"USE E", XKeycode.KEY_E},
                {"ALT", XKeycode.KEY_ALT_L}, {"STORE", XKeycode.KEY_SHIFT_L}, {"UNDO Z", XKeycode.KEY_Z},
                {"RAGDOLL", XKeycode.KEY_C}, {"SAVE F5", XKeycode.KEY_F5}, {"BACKUP F6", XKeycode.KEY_F6}};
        for (int r = 0; r < 4; r++) {
            LinearLayout rr = add(actions, row(t.px(8)), 1);
            for (int c = 0; c < 3; c++) {
                Object[] a = grid[r * 3 + c];
                add(rr, ctl.key((String) a[0], 20, (XKeycode) a[1]), 1);
            }
        }
        LinearLayout extra = add(actions, row(t.px(8)), 1);
        add(extra, ctl.keyMouse("PLACE R+RMB", 18, XKeycode.KEY_R, Pointer.Button.BUTTON_RIGHT), 1);
        add(extra, ctl.mouse("FIX MMB", 20, Pointer.Button.BUTTON_MIDDLE), 1);
        add(extra, ctl.key("PAUSE", 20, XKeycode.KEY_ESC), 1);

        LinearLayout right = add(mid, col(t.px(8)), 1);
        TrackpadHotkeyPanel.TrackpadSurface pad = new TrackpadHotkeyPanel.TrackpadSurface(ctx, ctl.input,
                prefs.getFloat("cursor_speed", 1.0f));
        pad.setBackground(t.screen());
        add(right, pad, 1);
        LinearLayout clicks = add(right, row(t.px(8)), 0);
        clicks.getLayoutParams().height = t.px(70);
        add(clicks, ctl.mouse("LMB", 22, Pointer.Button.BUTTON_LEFT), 1);
        add(clicks, ctl.mouse("RMB", 22, Pointer.Button.BUTTON_RIGHT), 1);

        LinearLayout lower = add(page, row(g), 0);
        lower.getLayoutParams().height = t.px(230);
        LinearLayout panelPad = add(lower, panel(row(t.px(10))), 1.3f);
        add(panelPad, wasdPad(true), 1.6f);
        LinearLayout se = add(panelPad, col(t.px(10)), 1);
        add(se, ctl.key("SHIFT", 22, XKeycode.KEY_SHIFT_L), 1);
        add(se, ctl.key("ENTER", 22, XKeycode.KEY_ENTER), 1);
        LinearLayout modes = add(lower, col(t.px(10)), 1);
        add(modes, ctl.action("KEYBOARD", 24, () -> showOverlay(
                new VotvKeyboard(ctx, t, "TYPE INTO GAME", VotvKeyboard.gameSink(ctl.input, () -> showTab(4))), null)), 1);
        add(modes, ctl.action("ATV MODE", 24, () -> setPage(atvPage())), 1);
        return page;
    }

    // ---------------------------------------------------------------- ATV
    private View atvPage() {
        int g = t.px(18);
        LinearLayout page = row(g);
        LinearLayout drive = add(page, panel(col(g)), 1.2f);
        add(drive, tapeRow("DRIVE"), 0);
        add(drive, wasdPad(false), 1);
        LinearLayout right = add(page, panel(col(t.px(12))), 1);
        add(right, tapeRow("ATV"), 0);
        add(right, ctl.key("LIGHTS  (F)", 24, XKeycode.KEY_F), 1);
        add(right, ctl.key("HORN  (ALT)", 24, XKeycode.KEY_ALT_L), 1);
        add(right, ctl.key("TURBO  (hold SHIFT)", 24, XKeycode.KEY_SHIFT_L), 1);
        add(right, ctl.key("HANDBRAKE  (SPACE)", 24, XKeycode.KEY_SPACE), 1);
        add(right, ctl.key("MOUSE STEER  (CTRL)", 24, XKeycode.KEY_CTRL_L), 1);
        add(right, ctl.key("DISMOUNT  (ESC)", 24, XKeycode.KEY_ESC), 1);
        add(right, ctl.action("BACK TO KIT", 24, () -> showTab(4)), 1);
        return page;
    }

    // ---------------------------------------------------------------- GAME (session + credits)
    private boolean quitArmed;

    private View setupPage() {
        int g = t.px(18);
        LinearLayout page = panel(col(g));
        add(page, tapeRow("SESSION"), 0);
        boolean ready = t.art.isReady();
        TextView about = t.text(
                "Voices of the Void is made by MrDrNose / EternityDev.\n"
              + "Support the creator: " + VotvArt.CREATOR_URL.replace("https://", "")
              + (ready ? "" : "\nPlain look: no art read from your game files yet."),
                22, VotvTheme.TEXT, false);
        about.setLineSpacing(t.px(4), 1f);
        add(page, about, 0);
        TextView status = hint("Graphics settings live in the launcher.");
        add(page, status, 0);
        if (link != null) {
            add(page, tapeRow("GAME LINK"), 0);
            TextView ls = t.text("", 20, VotvTheme.GREEN, true);
            ls.setBackground(t.screen());
            ls.setPadding(t.px(14), t.px(10), t.px(14), t.px(10));
            ls.setGravity(Gravity.TOP | Gravity.START);
            add(page, ls, 1);
            onLive(st -> ls.setText(linkReport(st)));
            LinearLayout lb = row(g);
            add(page, lb, 0).getLayoutParams().height = t.px(84);
            add(lb, ctl.action("PING", 22, () -> link.send("ping")), 1);
            add(lb, ctl.action("SAVE GAME DATA DUMP", 22, () -> link.send("dump")), 2);
        } else {
            add(page, hint("Turn on Game link (beta) in the launcher's settings to see live game data here."), 0);
            add(page, new View(ctx), 1);
        }
        LinearLayout buttons = row(g);
        add(page, buttons, 0).getLayoutParams().height = t.px(110);
        if (!ready) {
            add(buttons, ctl.action("READ ART AGAIN", 24, () -> {
                status.setText("Looking for " + VotvArtCore.PAK_NAME + " ...");
                new Thread(() -> {
                    java.io.File pak = VotvGame.findPakForArt(ctx);
                    String msg = pak == null ? "Couldn't find " + VotvArtCore.PAK_NAME + "." : t.art.extractFrom(pak);
                    main.post(() -> {
                        status.setText(msg);
                        if (t.art.isReady()) main.postDelayed(this::build, 1200);
                    });
                }, "VotvArt").start();
            }), 1);
        }
        TextView[] quitLabel = new TextView[1];
        View quit = ctl.action("QUIT GAME", 26, () -> {
            if (quitAction == null) return;
            if (quitArmed) {
                quitArmed = false;
                status.setText("Saving and closing...");
                quitAction.run();
            } else {
                quitArmed = true;
                status.setText("Tap QUIT GAME again within 3 seconds to close the game. Save in-game first!");
                main.postDelayed(() -> {
                    if (quitArmed) {
                        quitArmed = false;
                        status.setText("Quit cancelled.");
                    }
                }, 3000);
            }
        });
        add(buttons, quit, 1);
        return page;
    }

    // ---------------------------------------------------------------- live state helpers
    private static boolean linked(JSONObject s) {
        return s != null && s.optBoolean("game", false);
    }

    static String fmt(double v, int decimals) {
        if (Double.isNaN(v)) return "--";
        return String.format(Locale.US, "%." + decimals + "f", v);
    }

    static String signed(double v) {
        if (Double.isNaN(v)) return "--";
        return String.format(Locale.US, "%+.2f", v);
    }

    /** Game values come as 0..1 or 0..100 depending on the variable; show both as a percent. */
    static String pct(double v) {
        if (Double.isNaN(v)) return "--";
        if (Math.abs(v) <= 1.0001) v *= 100;
        return Math.round(v) + "%";
    }

    private static String baseStatus(JSONObject s) {
        StringBuilder b = new StringBuilder();
        double day = GameLink.num(s, "clock.dayNum");
        if (Double.isNaN(day)) day = GameLink.num(s, "clock.day");
        double h = GameLink.num(s, "clock.hour"), m = GameLink.num(s, "clock.minute");
        b.append("DAY ").append(Double.isNaN(day) ? "--" : String.valueOf((int) day));
        if (!Double.isNaN(h) && !Double.isNaN(m)) b.append(String.format(Locale.US, "  %02d:%02d", (int) h, (int) m));
        if (Boolean.TRUE.equals(GameLink.bool(s, "clock.rain"))) b.append("  RAIN");
        double pts = GameLink.num(s, "save.points");
        b.append("\nPOINTS ").append(Double.isNaN(pts) ? "--" : String.valueOf((long) pts));
        double used = GameLink.num(s, "power.used"), total = GameLink.num(s, "power.total");
        b.append("\nPOWER ").append(fmt(used, 0)).append(" / ").append(fmt(total, 0));
        double broken = GameLink.num(s, "power.brokenServers");
        if (!Double.isNaN(broken) && broken > 0) b.append("\nSERVERS DOWN ").append((int) broken);
        return b.toString();
    }

    private String linkReport(JSONObject s) {
        if (s == null) return "NO SIGNAL FROM THE MOD YET.\nIt starts once the game has loaded. If this stays empty,\nthe mod loader may not run on this setup: try CPU translation Stable.\nLink folder: " + link.dir();
        StringBuilder b = new StringBuilder();
        b.append("MOD v").append(s.optInt("mod")).append("   TICK ").append(s.optLong("tick"))
                .append(linked(s) ? "   IN GAME" : "   MAIN MENU / LOADING").append('\n');
        String err = s.optString("error", "");
        if (!err.isEmpty()) b.append("ERROR ").append(err).append('\n');
        JSONArray log = s.optJSONArray("log");
        if (log != null) for (int i = Math.max(0, log.length() - 5); i < log.length(); i++) b.append("> ").append(log.optString(i)).append('\n');
        b.append("DUMP FILE: game folder > VotV/Binaries/Win64/ue4ss/Mods/ThorLink/link/dump.txt");
        return b.toString();
    }

    private static String downloadStatus(JSONObject s) {
        boolean dl = Boolean.TRUE.equals(GameLink.bool(s, "download.active"));
        boolean pr = Boolean.TRUE.equals(GameLink.bool(s, "process.active"));
        StringBuilder b = new StringBuilder();
        b.append(dl ? "DOWNLOADING " + pct(GameLink.num(s, "download.progress")) : "DOWNLOAD IDLE");
        double det = GameLink.num(s, "download.detect");
        if (!Double.isNaN(det)) b.append("   DETECT ").append(pct(det));
        b.append('\n').append(pr ? "PROCESSING " + pct(GameLink.num(s, "process.progress")) : "PROCESSOR IDLE");
        double pw = GameLink.num(s, "power.ratio");
        if (!Double.isNaN(pw)) b.append("   POWER ").append(pct(pw));
        return b.toString();
    }

    /** Map grid A-H / 1-8 drawn over the map (or alone in the plain look). */
    private static class GridOverlay extends View {
        private final VotvTheme t;
        private final android.graphics.Paint p = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);

        GridOverlay(Context c, VotvTheme t) { super(c); this.t = t; }

        @Override protected void onDraw(android.graphics.Canvas c) {
            float cell = getWidth() / 8f;
            p.setColor(Color.argb(40, 109, 255, 168));
            p.setStrokeWidth(Math.max(1, t.px(1)));
            for (int i = 1; i < 8; i++) {
                c.drawLine(i * cell, 0, i * cell, getHeight(), p);
                c.drawLine(0, i * cell, getWidth(), i * cell, p);
            }
            p.setColor(VotvTheme.GREEN_DIM);
            p.setTypeface(t.mono);
            p.setTextSize(t.px(20));
            for (int i = 0; i < 8; i++) {
                c.drawText(String.valueOf("ABCDEFGH".charAt(i)), i * cell + cell / 2 - t.px(5), t.px(20), p);
                c.drawText(String.valueOf(i + 1), t.px(4), i * cell + cell / 2 + t.px(6), p);
            }
        }
    }
}
