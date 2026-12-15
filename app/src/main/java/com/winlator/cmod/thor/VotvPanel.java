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

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * Voices of the Void bottom-screen panel (phase 1: input only, no game mod).
 * Pages: DOWNLOAD, COORDS, MAP, BASE, KIT, plus ATV (opened from KIT).
 * Design: /second-screen/DESIGN.md in the project files.
 */
public class VotvPanel implements BottomPanel {
    private static final String[] TABS = {"DOWNLOAD", "COORDS", "MAP", "BASE", "KIT", "SETUP"};
    private static final int SETUP_TAB = 5;
    private static final String PREF_SKIP_ART = "thor_votv_skip_art";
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

    @Override
    public View createView(Context context, XServer xServer) {
        ctx = context;
        prefs = PreferenceManager.getDefaultSharedPreferences(context);
        bridge = new InputBridge(xServer);
        host = new FrameLayout(ctx);
        build();
        return host;
    }

    /** (Re)builds the whole panel, e.g. after the game's art has been loaded. */
    private void build() {
        if (clockTick != null) main.removeCallbacks(clockTick);
        if (ctl != null) ctl.release();
        t = new VotvTheme(ctx);
        ctl = new VotvControls(t, bridge);
        host.removeAllViews();

        LinearLayout root = new LinearLayout(ctx);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(VotvTheme.BG);

        LinearLayout nav = new LinearLayout(ctx);
        nav.setBackgroundColor(VotvTheme.NAV);
        for (int i = 0; i < TABS.length; i++) {
            final int idx = i;
            TextView tab = t.text(TABS[i], 22, VotvTheme.TEXT, false);
            tab.setGravity(Gravity.CENTER);
            tab.setOnClickListener(v -> showTab(idx));
            tabViews[i] = tab;
            nav.addView(tab, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1));
        }
        nav.addView(nixieClock(), new LinearLayout.LayoutParams(t.px(268), ViewGroup.LayoutParams.MATCH_PARENT));
        root.addView(nav, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, t.px(88)));

        content = new FrameLayout(ctx);
        content.setPadding(t.px(22), t.px(22), t.px(22), t.px(22));
        root.addView(content, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));

        boolean firstRun = !t.art.isReady() && !prefs.getBoolean(PREF_SKIP_ART, false);
        showTab(firstRun ? SETUP_TAB : Math.max(0, Math.min(TABS.length - 1, prefs.getInt(PREF_TAB, 0))));
        host.addView(root);
    }

    @Override
    public void onDetach() {
        if (clockTick != null) main.removeCallbacks(clockTick);
        if (ctl != null) ctl.release();
    }

    private void showTab(int idx) {
        if (idx != SETUP_TAB) prefs.edit().putInt(PREF_TAB, idx).apply();
        for (int i = 0; i < tabViews.length; i++) {
            boolean on = i == idx;
            tabViews[i].setTextColor(on ? VotvTheme.AMBER : VotvTheme.TEXT);
            tabViews[i].setBackground(on ? tabOn() : null);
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
        c.setBackgroundColor(Color.parseColor("#0b0806"));
        TextView[] tubes = new TextView[4];
        for (int i = 0; i < 4; i++) {
            tubes[i] = t.text("0", 46, VotvTheme.NIXIE, true);
            tubes[i].setTypeface(t.nixie);
            tubes[i].setShadowLayer(t.px(10), 0, 0, Color.parseColor("#ff5a00"));
            tubes[i].setGravity(Gravity.CENTER);
            GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                    new int[]{Color.parseColor("#2a140a"), Color.parseColor("#120905")});
            g.setCornerRadii(new float[]{t.px(22), t.px(22), t.px(22), t.px(22), t.px(6), t.px(6), t.px(6), t.px(6)});
            g.setStroke(t.px(1), Color.parseColor("#6b5a46"));
            tubes[i].setBackground(g);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(t.px(44), t.px(66));
            lp.setMargins(t.px(3), 0, t.px(3), 0);
            if (i == 2) {
                TextView colon = t.text(":", 40, Color.parseColor("#ff9a4a"), true);
                c.addView(colon);
            }
            c.addView(tubes[i], lp);
        }
        c.setContentDescription("Clock");
        SimpleDateFormat f = new SimpleDateFormat("HHmm", Locale.US);
        clockTick = new Runnable() {
            @Override public void run() {
                String s = f.format(new Date());
                for (int i = 0; i < 4; i++) tubes[i].setText(String.valueOf(s.charAt(i)));
                main.postDelayed(this, 15000);
            }
        };
        clockTick.run();
        return c;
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
        inner.setPadding(t.px(22), t.px(22), t.px(22), t.px(22));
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
                new String[]{"plate_1", "plate_10", "plate_100"}), 1);
        add(knobs, knobColumn("POLARITY", "plate_pol",
                new String[]{"plate_1", "plate_5", "plate_15"}), 1);

        LinearLayout bottom = row(g);
        add(page, bottom, 0).getLayoutParams().height = t.px(120);
        add(bottom, hint("AIM AT THE KNOB YOU PICKED, THEN TURN.\nEACH CLICK = E + ONE WHEEL TICK."), 3);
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

    private View knobColumn(String name, String plateRes, String[] stepRes) {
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
            int pad = t.px(6);
            f.setPadding(pad, pad, pad, pad);
            f.addView(iv);
            frames[i] = f;
            add(plates, f, 1);
        }
        for (int i = 0; i < frames.length; i++) {
            final int idx = i;
            frames[i].setOnClickListener(v -> { for (int j = 0; j < frames.length; j++) frames[j].setSelected(j == idx); });
        }
        frames[0].setSelected(true);
        add(c, plates, 0).getLayoutParams().height = t.px(90);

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
        LinearLayout left = add(page, panel(col(g)), 1.2f);
        add(left, tapeRow("MOVE CURSOR"), 0);
        add(left, wasdPad(false), 1);

        LinearLayout right = add(page, panel(col(g)), 1);
        add(right, tapeRow("COORDINATES PANEL"), 0);
        add(right, ctl.key("SCAN  (SHIFT)", 26, XKeycode.KEY_SHIFT_L), 1);
        add(right, ctl.key("PING  (ENTER)", 26, XKeycode.KEY_ENTER), 1);
        add(right, ctl.key("SWITCH TARGET  (ALT)", 26, XKeycode.KEY_ALT_L), 1);
        LinearLayout radars = row(g);
        add(radars, ctl.key("1", 36, XKeycode.KEY_1), 1);
        add(radars, ctl.key("2", 36, XKeycode.KEY_2), 1);
        add(radars, ctl.key("3", 36, XKeycode.KEY_3), 1);
        add(right, tapeRow("BRING RADAR"), 0);
        add(right, radars, 1);
        add(right, tapeRow("FOREST RADAR ZOOM"), 0);
        LinearLayout zoom = row(g);
        add(zoom, ctl.key("ZOOM IN (E)", 24, XKeycode.KEY_E), 1);
        add(zoom, ctl.key("ZOOM OUT (Q)", 24, XKeycode.KEY_Q), 1);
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
        page.addView(map, new LinearLayout.LayoutParams(mapSize, mapSize));

        LinearLayout side = col(t.px(14));
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1);
        slp.leftMargin = g;
        page.addView(side, slp);

        LinearLayout info = panel(col(t.px(10)));
        TextView kindTape = t.tape("SATELLITE DISH");
        TextView selId = t.text("A", 64, VotvTheme.GREEN, true);
        TextView selInfo = t.text("", 24, VotvTheme.GREEN, true);
        selInfo.setBackground(t.screen());
        selInfo.setPadding(t.px(12), t.px(10), t.px(12), t.px(10));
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
                kindTape.setText(k.equals("sat") ? "SATELLITE DISH" : k.equals("tr") ? "TRANSFORMER" : "CR SITE");
                selId.setText(mapSel);
                int x = (Integer) cur[1], y = (Integer) cur[2];
                String grid = "ABCDEFGH".charAt(Math.min(7, (int) (x / 108.75f))) + "" + (Math.min(7, (int) (y / 108.75f)) + 1);
                String s = "GRID " + grid + "\nNEAREST T: " + nearest(cur, "tr") + "\nNEAREST CR: " + nearest(cur, "cr");
                if (k.equals("sat")) s = "DISH " + nato(mapSel).toUpperCase(Locale.US) + "\n" + s;
                selInfo.setText(s);
                cal.setVisibility(k.equals("sat") ? View.VISIBLE : View.GONE);
                calNote.setVisibility(k.equals("sat") ? View.VISIBLE : View.GONE);
                cal.setText("CALIBRATE  sd.cal " + (k.equals("sat") ? nato(mapSel) : ""));
            }
        };
        for (int i = 0; i < SITES.length; i++) {
            String id = (String) SITES[i][0];
            TextView b = t.text(id, 28, VotvTheme.GREEN, true);
            b.setGravity(Gravity.CENTER);
            b.setPadding(t.px(6), 0, t.px(6), 0);
            b.setMinWidth(t.px(44));
            int w = t.px(id.length() > 1 ? 64 : 44), h = t.px(44);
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
        add(info, cal, 0).getLayoutParams().height = t.px(64);
        add(info, calNote, 0);
        cal.setOnClickListener(v -> {
            VotvControls.tick(v);
            ctl.input.typeText("sd.cal " + nato(mapSel));
            ctl.input.tapKey(XKeycode.KEY_ENTER);
        });
        add(side, info, 1);
        refresh.run();
        return page;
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

    // ---------------------------------------------------------------- SETUP (game files)
    private View setupPage() {
        int g = t.px(18);
        LinearLayout page = panel(col(g));
        add(page, tapeRow("YOUR GAME FILES"), 0);
        boolean ready = t.art.isReady();
        TextView about = t.text(
                "This panel borrows its knob plates, map and fonts from your own copy of Voices of the Void.\n"
              + "Nothing from the game ships with this app.\n\n"
              + "Voices of the Void is made by MrDrNose / EternityDev. Get it, and support the creator, at:\n"
              + VotvArt.CREATOR_URL + "\n\n"
              + "Then put the game somewhere this app can see it (for example your Download folder or a Winlator drive) and tap FIND MY GAME FILES.",
                24, VotvTheme.TEXT, false);
        about.setLineSpacing(t.px(4), 1f);
        add(page, about, 0);
        TextView status = hint(ready ? "Game art loaded." : "Not set up yet. Using the plain look.");
        add(page, status, 0);
        add(page, new View(ctx), 1);
        LinearLayout buttons = row(g);
        add(page, buttons, 0).getLayoutParams().height = t.px(96);
        add(buttons, ctl.action("GET THE GAME", 24, () -> {
            try {
                android.content.Intent i = new android.content.Intent(android.content.Intent.ACTION_VIEW,
                        android.net.Uri.parse(VotvArt.CREATOR_URL));
                i.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK);
                ctx.startActivity(i);
            } catch (Exception e) {
                status.setText("Open " + VotvArt.CREATOR_URL + " in your browser.");
            }
        }), 1);
        add(buttons, ctl.action(ready ? "READ AGAIN" : "FIND MY GAME FILES", 24, () -> {
            status.setText("Looking for " + VotvArtCore.PAK_NAME + " ...");
            new Thread(() -> {
                java.io.File pak = VotvArt.findPak(ctx);
                String msg;
                if (pak == null) {
                    msg = "Couldn't find " + VotvArtCore.PAK_NAME + ". Make sure the game is unpacked in shared storage and the app has file access.";
                } else {
                    main.post(() -> status.setText("Reading " + pak.getAbsolutePath()));
                    msg = t.art.extractFrom(pak);
                }
                final String m = msg;
                main.post(() -> {
                    status.setText(m);
                    if (t.art.isReady()) main.postDelayed(this::build, 1200);
                });
            }, "VotvArt").start();
        }), 1);
        add(buttons, ctl.action(ready ? "FORGET ART" : "PLAIN LOOK", 24, () -> {
            if (t.art.isReady()) {
                t.art.forget();
                build();
            } else {
                prefs.edit().putBoolean(PREF_SKIP_ART, true).apply();
                showTab(0);
            }
        }), 1);
        return page;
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
