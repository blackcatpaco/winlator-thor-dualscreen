package com.winlator.cmod.thor;

import android.annotation.SuppressLint;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.winlator.cmod.xserver.XKeycode;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * PortaSTOLAS: the bottom-screen twin of the computer desk. One page per desk console (Coordinates,
 * Downloading, Playback, Processing), styled as a wood-grain home computer.
 *
 * With the game link on, the ThorLink mod reports which console the player stands at (state "console.at")
 * and the matching page comes up on its own. Download knobs then go straight into the desk's filter code
 * ("knob" command), and buttons are pressed by turning the view onto them for a moment ("aim"), tapping E
 * and turning back ("unaim"). Without the link every control falls back to plain input: E for buttons,
 * E + wheel for knobs, with the player aiming by hand.
 */
final class PortaStolas {
    static final String[] IDS = {"coords", "download", "playback", "processing"};
    private static final String[] TITLES = {"COORDINATES", "DOWNLOADING", "PLAYBACK", "PROCESSING"};
    private static final String[] KEYS = {"COORD", "DOWNL", "PLAYB", "PROC"};
    static final String PREF_AUTO = "votv_stolas_auto";
    private static final String PREF_PAGE = "votv_stolas_page";

    /** How long the view stays on a button before E is tapped, and before it turns back. */
    private static final long AIM_SETTLE_MS = 360, AIM_HOLD_MS = 260, SCROLL_IDLE_MS = 900;

    interface Art { View make(String name, String fallback, float fallbackSize); }

    private interface Live { void on(JSONObject s); }

    private final Context ctx;
    private final VotvTheme t;
    private final StolasLook look;
    private final VotvControls ctl;
    private final GameLink link;
    private final SharedPreferences prefs;
    private final Art art;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final List<Live> live = new ArrayList<>();
    private final List<StolasJoystick> sticks = new ArrayList<>();
    private JSONObject state;

    private FrameLayout body;
    private TextView status;
    private final TextView[] consoleKeys = new TextView[IDS.length];
    private final View[] consoleLamps = new View[IDS.length];
    private TextView autoKey;
    private int page = -1;
    private String detected;

    PortaStolas(Context ctx, VotvTheme t, VotvControls ctl, GameLink link, SharedPreferences prefs, Art art) {
        this.ctx = ctx;
        this.t = t;
        this.look = new StolasLook(t);
        this.ctl = ctl;
        this.link = link;
        this.prefs = prefs;
        this.art = art;
    }

    boolean autoSwitch() { return link != null && prefs.getBoolean(PREF_AUTO, true); }

    /** The console the mod says the player is at, or null. */
    static String consoleAt(JSONObject s) {
        if (s == null || !s.optBoolean("game", false)) return null;
        String at = GameLink.str(s, "console.at");
        for (String id : IDS) if (id.equals(at)) return id;
        return null;
    }

    // ------------------------------------------------------------------ frame

    View build() {
        LinearLayout root = col(t.px(14));
        root.addView(header(), new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, t.px(118)));
        body = new FrameLayout(ctx);
        body.setBackground(look.wood(t.px(18)));
        body.setPadding(t.px(22), t.px(20), t.px(22), t.px(22));
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1);
        blp.topMargin = t.px(12);
        root.addView(body, blp);
        int start = Math.max(0, Math.min(IDS.length - 1, prefs.getInt(PREF_PAGE, 1)));
        String now = consoleAt(state);
        showPage(now != null ? indexOf(now) : start);
        return root;
    }

    private View header() {
        LinearLayout h = row(t.px(10));
        h.setGravity(Gravity.CENTER_VERTICAL);
        h.setBackground(look.cream(t.px(14)));
        h.setPadding(t.px(20), t.px(10), t.px(16), t.px(12));

        // badge: name over the stripes, like the maker's plate on the desk
        LinearLayout badge = col(t.px(4));
        badge.setGravity(Gravity.CENTER_VERTICAL);
        TextView name = t.textExact("PortaSTOLAS", 40, 0xff3a2414, t.ui);
        name.setLetterSpacing(0.02f);
        badge.addView(name);
        View stripes = new View(ctx);
        stripes.setBackground(look.stripes());
        badge.addView(stripes, new LinearLayout.LayoutParams(t.px(250), t.px(16)));
        status = t.textExact("", 15, 0xff5a4630, t.mono);
        badge.addView(status);
        add(h, badge, 0).setMinimumWidth(t.px(270));

        for (int i = 0; i < IDS.length; i++) {
            final int idx = i;
            FrameLayout f = new FrameLayout(ctx);
            TextView k = look.keyView(KEYS[i], 25, StolasLook.Key.BROWN);
            k.setOnClickListener(v -> { v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP); showPage(idx); });
            k.setContentDescription(TITLES[i] + " panel");
            f.addView(k, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            View lampV = new View(ctx);
            lampV.setBackground(look.lamp(StolasLook.LAMP_GREEN, false));
            FrameLayout.LayoutParams llp = new FrameLayout.LayoutParams(t.px(26), t.px(26), Gravity.TOP | Gravity.START);
            llp.leftMargin = t.px(10);
            llp.topMargin = t.px(8);
            f.addView(lampV, llp);
            consoleKeys[i] = k;
            consoleLamps[i] = lampV;
            add(h, f, 1);
        }
        autoKey = look.keyView("AUTO", 22, StolasLook.Key.CREAM);
        autoKey.setContentDescription("Switch panels on their own when you walk up to a console");
        autoKey.setOnClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
            prefs.edit().putBoolean(PREF_AUTO, !prefs.getBoolean(PREF_AUTO, true)).apply();
            updateHeader();
        });
        add(h, autoKey, 0).getLayoutParams().width = t.px(118);
        updateHeader();
        return h;
    }

    private static int indexOf(String id) {
        for (int i = 0; i < IDS.length; i++) if (IDS[i].equals(id)) return i;
        return 1;
    }

    /** Brings up the page for a console id (from the mod). */
    void showConsole(String id) {
        int i = indexOf(id);
        if (i != page) showPage(i);
    }

    private void showPage(int idx) {
        if (body == null) return;
        release();
        live.clear();
        sticks.clear();
        page = idx;
        prefs.edit().putInt(PREF_PAGE, idx).apply();
        View v;
        switch (idx) {
            case 0: v = coordsPage(); break;
            case 2: v = playbackPage(); break;
            case 3: v = processingPage(); break;
            default: v = downloadPage(); break;
        }
        body.removeAllViews();
        body.addView(v, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        updateHeader();
        if (state != null) for (Live l : live) l.on(state);
    }

    void onState(JSONObject s) {
        state = s;
        String at = consoleAt(s);
        if (at == null ? detected != null : !at.equals(detected)) {
            detected = at;
            updateHeader();
        }
        for (Live l : new ArrayList<>(live)) l.on(s);
    }

    private void updateHeader() {
        for (int i = 0; i < IDS.length; i++) {
            if (consoleKeys[i] == null) continue;
            consoleKeys[i].setSelected(i == page);
            consoleLamps[i].setBackground(look.lamp(StolasLook.LAMP_GREEN, IDS[i].equals(detected)));
        }
        if (autoKey != null) {
            autoKey.setSelected(autoSwitch());
            autoKey.setVisibility(link != null ? View.VISIBLE : View.GONE);
        }
        if (status != null) {
            String s;
            if (link == null) s = "NO GAME LINK: AIM, THEN USE";
            else if (state == null || !state.optBoolean("game", false)) s = "WAITING FOR GAME LINK";
            else if (detected != null) s = "AT " + TITLES[indexOf(detected)] + " PANEL";
            else s = "WALK UP TO A CONSOLE";
            status.setText(s);
        }
    }

    void release() {
        main.removeCallbacksAndMessages(null);
        if (aimed != null && link != null) link.send("unaim");
        aimed = null;
        for (StolasJoystick j : sticks) j.release();
        ctl.release();
    }

    // ------------------------------------------------------------------ desk actions

    /** True when the mod is up and the player stands at a console, so aiming and direct knobs work. */
    private boolean direct() {
        return link != null && detected != null;
    }

    private String aimed;
    private final Runnable unaimNow = this::unaim;

    private void unaim() {
        if (aimed != null && link != null) link.send("unaim");
        aimed = null;
    }

    /** One press of a desk button: aim at it, tap E, look back. Plain E without the link. */
    private void press(String component) {
        if (!direct() || (detected.equals("coords") && seated())) {
            ctl.input.tapKey(XKeycode.KEY_E);
            return;
        }
        main.removeCallbacks(unaimNow);
        link.send("aim", component);
        aimed = component;
        main.postDelayed(() -> {
            ctl.input.tapKey(XKeycode.KEY_E);
            main.postDelayed(unaimNow, AIM_HOLD_MS);
        }, AIM_SETTLE_MS);
    }

    /** One step of a scroll button (hold E + wheel). Keeps the view on it while you keep turning. */
    private void scroll(String component, int dir) {
        if (!direct()) { ctl.knobStep(dir); return; }
        main.removeCallbacks(unaimNow);
        if (!component.equals(aimed)) {
            link.send("aim", component);
            aimed = component;
            main.postDelayed(() -> ctl.knobStep(dir), AIM_SETTLE_MS);
        } else {
            ctl.knobStep(dir);
        }
        main.postDelayed(unaimNow, SCROLL_IDLE_MS);
    }

    /** One click of a Download knob: straight into the desk with the link, E + wheel without. */
    private void knob(String id, int dir) {
        if (link != null && state != null && state.optBoolean("game", false)) link.send("knob", id, dir > 0 ? "1" : "-1");
        else ctl.knobStep(dir);
    }

    private boolean seated() {
        return Boolean.TRUE.equals(GameLink.bool(state, "console.seated"))
                || Boolean.TRUE.equals(GameLink.bool(state, "coords.controlling"));
    }

    // ------------------------------------------------------------------ COORDINATES

    private View coordsPage() {
        int g = t.px(18);
        LinearLayout page = row(g);
        LinearLayout left = add(page, col(t.px(8)), 1.1f);
        add(left, look.caption("CURSOR", 22), 0);
        StolasJoystick stick = new StolasJoystick(ctx, t);
        sticks.add(stick);
        stick.setListener(new StolasJoystick.Listener() {
            private boolean u, d, l, r;
            @Override public void onDirection(boolean up, boolean down, boolean left, boolean right) {
                if (u != up) ctl.input.key(XKeycode.KEY_W, up);
                if (d != down) ctl.input.key(XKeycode.KEY_S, down);
                if (l != left) ctl.input.key(XKeycode.KEY_A, left);
                if (r != right) ctl.input.key(XKeycode.KEY_D, right);
                u = up; d = down; l = left; r = right;
            }
            @Override public void onFire(boolean down) { ctl.input.key(XKeycode.KEY_ENTER, down); }
        });
        add(left, stick, 1);

        LinearLayout right = add(page, col(t.px(14)), 1);
        String hint = "PUSH THE STICK TO STEER THE CURSOR.\nRED BUTTON PINGS. SCAN SHOWS SIGNALS.";
        TextView log = add(right, look.led(hint, 21), 0);
        log.setMinLines(4);
        live.add(s -> {
            if (s == null || !s.optBoolean("game", false)) { log.setText(hint); return; }
            String text = GameLink.str(s, "coords.log2");
            if (text == null || text.trim().isEmpty()) text = GameLink.str(s, "coords.log");
            String[] lines = text == null ? new String[0] : stripTags(text).trim().split("\n");
            StringBuilder b = new StringBuilder();
            for (int i = Math.max(0, lines.length - 3); i < lines.length; i++) b.append(lines[i].trim()).append('\n');
            double cd = GameLink.num(s, "coords.cooldown");
            b.append(Double.isNaN(cd) || cd <= 0 ? "SCAN READY" : "SCAN COOLDOWN " + VotvPanel.fmt(cd, 1) + "s");
            log.setText(b.toString().trim());
        });

        LinearLayout seat = add(right, row(g), 1);
        TextView enter = add(seat, look.keyView("SIT AT\nCONSOLE", 22, StolasLook.Key.CREAM), 1);
        enter.setOnClickListener(v -> press("button_coords"));
        enter.setContentDescription("Use the coordinates console (E)");
        add(seat, keyHold("STAND UP\n(ESC)", 22, StolasLook.Key.CREAM, XKeycode.KEY_ESC), 1);

        LinearLayout domes = add(right, row(g), 1.5f);
        add(domes, dome("QUICK SCAN", XKeycode.KEY_SHIFT_L), 1);
        add(domes, dome("PING", XKeycode.KEY_ENTER), 1);

        LinearLayout dishes = add(right, row(t.px(12)), 1);
        add(dishes, keyHold("1", 30, StolasLook.Key.BROWN, XKeycode.KEY_1), 1);
        add(dishes, keyHold("2", 30, StolasLook.Key.BROWN, XKeycode.KEY_2), 1);
        add(dishes, keyHold("3", 30, StolasLook.Key.BROWN, XKeycode.KEY_3), 1);
        add(dishes, keyHold("ALT", 24, StolasLook.Key.BROWN, XKeycode.KEY_ALT_L), 1.3f);
        LinearLayout zoom = add(right, row(g), 1);
        add(zoom, keyHold("ZOOM +", 22, StolasLook.Key.BROWN, XKeycode.KEY_E), 1);
        add(zoom, keyHold("ZOOM -", 22, StolasLook.Key.BROWN, XKeycode.KEY_Q), 1);
        return page;
    }

    // ------------------------------------------------------------------ DOWNLOADING

    private View downloadPage() {
        int g = t.px(16);
        LinearLayout page = col(g);
        add(page, knobBank("FREQUENCY", "fr", new String[]{"FF1", "FF10", "FF100"},
                new String[]{"plate_1", "plate_10", "plate_100"}, new String[]{"x1", "x10", "x100"},
                "button_downl_FF_toggle", false), 1);
        add(page, knobBank("POLARITY", "po", new String[]{"PF1", "PF5", "PF15"},
                new String[]{"plate_1", "plate_5", "plate_15"}, new String[]{"x1", "x5", "x15"},
                "button_downl_PF_toggle", true), 1);

        LinearLayout bottom = row(g);
        add(page, bottom, 0).getLayoutParams().height = t.px(124);
        String idle = "FIND IT ON x100 / x15, FINE TUNE DOWN TO x1.\nDETECTOR AND DOWNLOAD MUST REACH 100%.";
        TextView st = add(bottom, look.led(idle, 20), 2.6f);
        live.add(s -> {
            if (s == null || !s.optBoolean("game", false)) { st.setText(idle); return; }
            boolean dl = Boolean.TRUE.equals(GameLink.bool(s, "download.active"));
            st.setText((dl ? "DOWNLOAD " + VotvPanel.pct(GameLink.num(s, "download.progress")) : "NO SIGNAL")
                    + "   DETECTOR " + VotvPanel.pct(GameLink.num(s, "download.detect")));
        });
        TextView save = add(bottom, look.keyView("SAVE", 26, StolasLook.Key.CREAM), 1);
        save.setOnClickListener(v -> press("button_downl_saveSig1"));
        save.setContentDescription("Save signal");
        TextView del = add(bottom, look.keyView("DELETE", 24, StolasLook.Key.RED), 1);
        armed(del, "SURE?", () -> press("button_downl_delSig"));
        return page;
    }

    private View knobBank(String title, String key, String[] ids, String[] plates, String[] steps,
                          String toggleComp, boolean withDirection) {
        int g = t.px(14);
        LinearLayout bank = row(g);
        LinearLayout knobs = add(bank, row(g), 3);
        for (int i = 0; i < ids.length; i++) {
            final String id = ids[i];
            LinearLayout cell = col(t.px(4));
            cell.setGravity(Gravity.CENTER_HORIZONTAL);
            View plate = art.make(plates[i], steps[i], 24);
            add(cell, plate, 0).getLayoutParams().height = t.px(50);
            VotvDial dial = new VotvDial(ctx, t);
            dial.setContentDescription(title + " " + steps[i] + " knob");
            dial.setOnStep(dir -> knob(id, dir));
            add(cell, dial, 1);
            add(knobs, cell, 1);
        }
        LinearLayout side = add(bank, col(t.px(12)), 1.45f);
        TextView name = add(side, look.caption(title, 22), 0);
        name.setGravity(Gravity.START);
        TextView readout = add(side, look.led(link != null ? "FILTER --\nSIGNAL --" : "HOLD E +\nWHEEL", 20), 1);
        live.add(s -> {
            if (s == null || !s.optBoolean("game", false)) return;
            double spd = GameLink.num(s, "download." + key + "Speed");
            double off = GameLink.num(s, "download." + key + "Offset");
            double sig = GameLink.num(s, "download." + key);
            readout.setText(String.format(Locale.US, "TURN %s\nFILTER %s\nSIGNAL %s",
                    Double.isNaN(spd) ? "--" : String.format(Locale.US, "%+.0f", spd),
                    VotvPanel.signed(off), VotvPanel.fmt(sig, 1)));
        });
        LinearLayout keys = add(side, row(g), 0);
        keys.getLayoutParams().height = t.px(92);
        TextView filter = add(keys, look.keyView("FILTER", 20, StolasLook.Key.BROWN), 1);
        filter.setOnClickListener(v -> press(toggleComp));
        live.add(s -> filter.setSelected(Boolean.TRUE.equals(GameLink.bool(s, "download." + key + "Filter"))));
        if (withDirection) {
            String[] dirs = {"L", "LIN", "R"};
            TextView dirKey = add(keys, look.keyView("DIR " + dirs[1], 20, StolasLook.Key.BROWN), 1);
            dirKey.setContentDescription("Polarity direction");
            dirKey.setOnClickListener(v -> press("button_downl_pdir_toggle"));
            live.add(s -> {
                double d = GameLink.num(s, "download.polarityDir");
                if (!Double.isNaN(d)) dirKey.setText("DIR " + dirs[Math.max(0, Math.min(2, (int) d))]);
            });
        }
        return bank;
    }

    // ------------------------------------------------------------------ PLAYBACK

    private View playbackPage() {
        int g = t.px(18);
        LinearLayout page = col(g);
        LinearLayout top = add(page, row(g), 1);
        add(top, dialCell("SIGNAL LIST", "button_play_scroll"), 1);
        add(top, dialCell("VOLUME", "button_play_vol"), 1);

        LinearLayout right = add(top, col(t.px(14)), 1.25f);
        String idle = "PICK A SIGNAL, THEN PLAY.\nSAVE KEEPS IT ON THE COMPUTER.";
        TextView screen = add(right, look.led(idle, 20), 1);
        live.add(s -> {
            if (s == null || !s.optBoolean("game", false)) { screen.setText(idle); return; }
            double vol = GameLink.num(s, "playback.volume"), idx = GameLink.num(s, "playback.index");
            String text = GameLink.str(s, "playback.text");
            StringBuilder b = new StringBuilder();
            b.append("SLOT ").append(Double.isNaN(idx) ? "--" : String.valueOf((int) idx + 1))
                    .append("   VOL ").append(Double.isNaN(vol) ? "--" : String.valueOf((int) vol));
            if (text != null && !text.trim().isEmpty()) {
                String one = stripTags(text).replace('\n', ' ').trim();
                b.append('\n').append(one.length() > 60 ? one.substring(0, 60) + "..." : one);
            }
            screen.setText(b.toString());
        });
        TextView play = add(right, look.keyView("PLAY / STOP", 28, StolasLook.Key.GREEN), 1);
        play.setOnClickListener(v -> press("button_play_right"));
        LinearLayout r2 = add(right, row(g), 1);
        TextView spec = add(r2, look.keyView("SPECTRO", 20, StolasLook.Key.BROWN), 1);
        spec.setOnClickListener(v -> press("button_play_vis"));
        spec.setContentDescription("Toggle spectrogram");
        TextView save = add(r2, look.keyView("SAVE", 22, StolasLook.Key.CREAM), 1);
        save.setOnClickListener(v -> press("button_play_saveSig"));
        save.setContentDescription("Save signal");

        LinearLayout bottom = row(g);
        add(page, bottom, 0).getLayoutParams().height = t.px(150);
        TextView imp = add(bottom, look.keyView("IMPORT /\nEXPORT", 20, StolasLook.Key.CREAM), 1);
        imp.setOnClickListener(v -> press("button_play_left"));
        add(bottom, miniDial("RANGE LOW", "button_play_remapMin"), 1);
        add(bottom, miniDial("RANGE HIGH", "button_play_remapMax"), 1);
        return page;
    }

    private View dialCell(String title, String component) {
        LinearLayout c = col(t.px(8));
        add(c, look.caption(title, 22), 0);
        VotvDial dial = new VotvDial(ctx, t);
        dial.setContentDescription(title + " knob");
        dial.setOnStep(dir -> scroll(component, dir));
        add(c, dial, 1);
        return c;
    }

    private View miniDial(String title, String component) {
        LinearLayout c = row(t.px(6));
        c.setGravity(Gravity.CENTER_VERTICAL);
        TextView cap = add(c, look.caption(title.replace(' ', '\n'), 18), 0);
        cap.setMinWidth(t.px(90));
        VotvDial dial = new VotvDial(ctx, t);
        dial.setContentDescription(title + " knob");
        dial.setOnStep(dir -> scroll(component, dir));
        add(c, dial, 1);
        return c;
    }

    // ------------------------------------------------------------------ PROCESSING

    private View processingPage() {
        int g = t.px(18);
        LinearLayout page = col(g);
        String idle = "SLOT A DRIVE, UPLOAD ITS DATA, THEN START.\nEACH LEVEL WAITS FOR ANOTHER START.";
        TextView screen = add(page, look.led(idle, 26), 0.6f);
        live.add(s -> {
            if (s == null || !s.optBoolean("game", false)) { screen.setText(idle); return; }
            boolean on = Boolean.TRUE.equals(GameLink.bool(s, "process.active"));
            double prog = GameLink.num(s, "process.progress");
            StringBuilder b = new StringBuilder(on ? "PROCESSING" : "PROCESSOR IDLE");
            if (Boolean.TRUE.equals(GameLink.bool(s, "process.decoding"))) b.append("  DECODING");
            b.append('\n').append(bar(prog, 24)).append(' ').append(VotvPanel.pct(prog));
            double lvl = GameLink.num(s, "process.level");
            if (!Double.isNaN(lvl)) b.append("\nMAX LEVEL ").append((int) lvl);
            screen.setText(b.toString());
        });

        LinearLayout controls = add(page, row(g), 1);
        TextView upload = add(controls, look.keyView("UPLOAD\nDATA", 32, StolasLook.Key.GREEN), 1.3f);
        upload.setOnClickListener(v -> press("button_comp_upload"));
        upload.setContentDescription("Upload drive data (begin processing)");
        LinearLayout ss = add(controls, col(g), 1);
        TextView start = add(ss, look.keyView("START", 26, StolasLook.Key.CREAM), 1);
        start.setOnClickListener(v -> press("button_comp_start"));
        TextView stop = add(ss, look.keyView("STOP", 26, StolasLook.Key.RED), 1);
        stop.setOnClickListener(v -> press("button_comp_stop"));

        LinearLayout lvlCol = add(controls, col(t.px(10)), 1);
        add(lvlCol, look.caption("COMPUTING", 20), 0);
        LinearLayout lamps = add(lvlCol, row(t.px(10)), 0);
        lamps.setGravity(Gravity.CENTER);
        lamps.getLayoutParams().height = t.px(46);
        int[] colors = {StolasLook.LAMP_RED, StolasLook.LAMP_YELLOW, StolasLook.LAMP_GREEN};
        View[] lv = new View[3];
        for (int i = 0; i < 3; i++) {
            lv[i] = new View(ctx);
            lv[i].setBackground(look.lamp(colors[i], false));
            lamps.addView(lv[i], new LinearLayout.LayoutParams(t.px(40), t.px(40)));
            if (i > 0) ((LinearLayout.LayoutParams) lv[i].getLayoutParams()).leftMargin = t.px(14);
        }
        live.add(s -> {
            double lvl = GameLink.num(s, "process.level");
            for (int i = 0; i < 3; i++) lv[i].setBackground(look.lamp(colors[i], !Double.isNaN(lvl) && lvl >= i + 1));
        });
        TextView level = add(lvlCol, look.keyView("MAX LEVEL", 22, StolasLook.Key.BROWN), 1);
        level.setOnClickListener(v -> press("button_comp_maxLevel"));
        level.setContentDescription("Change max computing level");
        return page;
    }

    // ------------------------------------------------------------------ parts

    private TextView keyHold(String label, float size, StolasLook.Key kind, XKeycode key) {
        TextView b = look.keyView(label, size, kind);
        holdTouch(b, () -> ctl.input.key(key, true), () -> ctl.input.key(key, false));
        return b;
    }

    @SuppressLint("ClickableViewAccessibility")
    private void holdTouch(View b, Runnable down, Runnable up) {
        b.setOnTouchListener((v, e) -> {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    v.setPressed(true);
                    v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
                    down.run();
                    return true;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    v.setPressed(false);
                    up.run();
                    return true;
            }
            return true;
        });
    }

    /** First tap arms the key (it asks), a second tap within three seconds fires it. */
    private void armed(TextView b, String ask, Runnable fire) {
        CharSequence label = b.getText();
        b.setOnClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
            if (ask.contentEquals(b.getText())) {
                b.setText(label);
                fire.run();
            } else {
                b.setText(ask);
                main.postDelayed(() -> b.setText(label), 3000);
            }
        });
    }

    /** Red dome push button with an engraved caption under it; held while touched. */
    private View dome(String caption, XKeycode key) {
        LinearLayout c = col(t.px(6));
        c.setGravity(Gravity.CENTER_HORIZONTAL);
        Dome d = new Dome(ctx);
        d.setContentDescription(caption);
        holdTouch(d, () -> { d.down = true; d.invalidate(); ctl.input.key(key, true); },
                () -> { d.down = false; d.invalidate(); ctl.input.key(key, false); });
        add(c, d, 1);
        add(c, look.caption(caption, 20), 0);
        return c;
    }

    private final class Dome extends View {
        boolean down;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);

        Dome(Context c) { super(c); setClickable(true); }

        @Override protected void onDraw(Canvas c) {
            float cx = getWidth() / 2f, cy = getHeight() / 2f;
            float r = Math.min(cx, cy) * 0.82f;
            float press = down ? t.px(3) : 0;
            p.setStyle(Paint.Style.FILL);
            p.setShader(null);
            // chrome bezel
            p.setColor(0xaa000000);
            c.drawCircle(cx + t.px(2), cy + t.px(6), r * 1.18f, p);
            p.setShader(new RadialGradient(cx - r * 0.4f, cy - r * 0.5f, r * 1.6f, 0xffe6e2da, 0xff3d3a36, Shader.TileMode.CLAMP));
            c.drawCircle(cx, cy, r * 1.18f, p);
            p.setShader(null);
            p.setColor(0xff120606);
            c.drawCircle(cx, cy, r * 1.04f, p);
            // red dome
            p.setShader(new RadialGradient(cx - r * 0.35f, cy - r * 0.4f + press, r * 1.35f,
                    new int[]{down ? 0xffff9a80 : 0xffff6a50, 0xffcc2418, 0xff5e0a06}, new float[]{0f, 0.55f, 1f},
                    Shader.TileMode.CLAMP));
            c.drawCircle(cx, cy + press, r, p);
            p.setShader(null);
            p.setColor(0x70ffffff);
            c.drawOval(cx - r * 0.55f, cy - r * 0.72f + press, cx - r * 0.02f, cy - r * 0.38f + press, p);
            if (down) {
                p.setColor(0x38ff3a20);
                c.drawCircle(cx, cy, r * 1.35f, p);
            }
        }
    }

    private static String bar(double v, int cells) {
        if (Double.isNaN(v)) v = 0;
        if (Math.abs(v) > 1.0001) v /= 100;
        int n = (int) Math.round(Math.max(0, Math.min(1, v)) * cells);
        StringBuilder b = new StringBuilder("[");
        for (int i = 0; i < cells; i++) b.append(i < n ? '#' : '.');
        return b.append(']').toString();
    }

    /** The desk's logs use rich-text tags like <r>...</>; the LED shows plain text. */
    static String stripTags(String s) {
        return s.replaceAll("<[^<>]{0,12}>", "");
    }

    // ------------------------------------------------------------------ layout helpers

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
}
