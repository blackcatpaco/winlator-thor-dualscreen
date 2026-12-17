package com.winlator.cmod.thor;

import android.Manifest;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.provider.DocumentsContract;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;

import com.winlator.cmod.contents.AdrenotoolsManager;

import java.io.File;
import java.util.List;

/**
 * The app's front door: a launcher for Voices of the Void only. It asks for the player's own
 * copy of the game, prepares Winlator underneath, offers performance settings, and starts the game.
 */
public class VotvLauncherActivity extends AppCompatActivity {
    private static final int REQ_FOLDER = 41, REQ_DRIVER = 42, REQ_STORAGE = 43, REQ_ALL_FILES = 44;

    private VotvGame game;
    private VotvTheme t;
    private FrameLayout stage;
    private TextView status;
    private boolean launching;
    private boolean busy;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        com.winlator.cmod.ui.toast.ForegroundActivityTracker.install(getApplication());
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        game = new VotvGame(this);
        t = new VotvTheme(this);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.HORIZONTAL);
        // Same machinery as the bottom screen: tread-plate chassis, bolted plates, CRT readouts.
        root.setBackground(t.chassis());
        root.setPadding(t.px(VotvTheme.SAFE_INSET + 6), t.px(VotvTheme.SAFE_INSET), t.px(VotvTheme.SAFE_INSET + 6), t.px(VotvTheme.SAFE_INSET));

        LinearLayout brand = new LinearLayout(this);
        brand.setOrientation(LinearLayout.VERTICAL);
        brand.setBackground(t.panel());
        brand.setPadding(t.px(30), t.px(30), t.px(30), t.px(30));
        TextView title = t.text("VOICES\nOF THE\nVOID", 92, VotvTheme.GREEN, true);
        title.setLineSpacing(0, 0.9f);
        // "DS" badge on the VOID line, in amber like the panel's lit readouts
        FrameLayout titleScreen = new FrameLayout(this);
        titleScreen.setBackground(t.screen());
        titleScreen.setPadding(t.px(26), t.px(18), t.px(26), t.px(22));
        titleScreen.addView(title);
        TextView ds = t.text("DS", 92, VotvTheme.AMBER, true);
        ds.setShadowLayer(t.px(12), 0, 0, VotvTheme.AMBER);
        titleScreen.addView(ds, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM | Gravity.END));
        brand.addView(titleScreen, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        View stripe = new View(this);
        stripe.setBackground(t.hazard());
        LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, t.px(14));
        hlp.topMargin = t.px(20);
        brand.addView(stripe, hlp);
        brand.addView(new View(this), new LinearLayout.LayoutParams(1, 0, 1));
        TextView credit = t.text("Voices of the Void is made by MrDrNose / EternityDev.\nThis launcher contains no game files.", 20, VotvTheme.DIM, false);
        brand.addView(credit);
        TextView support = button("SUPPORT MRDRNOSE", 22, v -> open(PATREON_URL));
        LinearLayout.LayoutParams sup = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, t.px(76));
        sup.topMargin = t.px(16);
        brand.addView(support, sup);
        root.addView(brand, new LinearLayout.LayoutParams(t.px(580), ViewGroup.LayoutParams.MATCH_PARENT));

        stage = new FrameLayout(this);
        LinearLayout.LayoutParams stlp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1);
        stlp.leftMargin = t.px(26);
        root.addView(stage, stlp);
        setContentView(root);
        hideSystemBars();
    }

    @Override
    protected void onResume() {
        super.onResume();
        hideSystemBars();
        if (!busy) route();
    }

    private void hideSystemBars() {
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_FULLSCREEN
                | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                | View.SYSTEM_UI_FLAG_LAYOUT_STABLE);
    }

    /** Picks the screen for the current state. */
    private void route() {
        if (!hasFileAccess() || !game.hasGame()) showFindGame();
        else if (!game.systemReady() || game.container() == null) showPrepare();
        else showHome();
    }

    // ---------------------------------------------------------------- screens
    private LinearLayout screen(String tape) {
        stage.removeAllViews();
        LinearLayout p = new LinearLayout(this);
        p.setOrientation(LinearLayout.VERTICAL);
        p.setBackground(t.panel());
        p.setPadding(t.px(36), t.px(32), t.px(36), t.px(32));
        LinearLayout tr = new LinearLayout(this);
        tr.setGravity(Gravity.CENTER_VERTICAL);
        tr.addView(t.tape(tape));
        View stripe = new View(this);
        stripe.setBackground(t.hazard());
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(0, t.px(12), 1);
        slp.leftMargin = t.px(18);
        tr.addView(stripe, slp);
        p.addView(tr);
        stage.addView(p, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        return p;
    }

    private void showFindGame() {
        LinearLayout p = screen("YOUR GAME FILES");
        TextView body = t.text(
                "This app plays your own copy of Voices of the Void.\n\n"
              + "1. Get the game from the creator's page (it's free, and you can support them there).\n"
              + "2. Unzip it anywhere on this device, for example your Download folder.\n"
              + "3. Tap FIND MY GAME, or CHOOSE FOLDER to point at it yourself.",
                30, VotvTheme.TEXT, false);
        body.setLineSpacing(t.px(6), 1f);
        gap(p, 24);
        p.addView(body);
        gap(p, 24);
        status = hint(hasFileAccess() ? "Waiting for your game files." : "First, allow file access so the app can see your game.");
        p.addView(status);
        p.addView(new View(this), new LinearLayout.LayoutParams(1, 0, 1));
        LinearLayout row = row();
        if (!hasFileAccess()) add(row, button("ALLOW FILE ACCESS", 26, v -> requestFileAccess()));
        add(row, button("GET THE GAME", 26, v -> openCreator()));
        add(row, button("FIND MY GAME", 26, v -> findGame()));
        add(row, button("CHOOSE FOLDER", 26, v -> chooseFolder()));
        p.addView(row, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, t.px(100)));
    }

    private void showPrepare() {
        LinearLayout p = screen("GETTING READY");
        gap(p, 24);
        p.addView(t.text("Found " + game.versionLabel() + ".\nSetting up the Windows layer the game runs on. This happens once and takes a few minutes.", 30, VotvTheme.TEXT, false));
        gap(p, 24);
        status = hint("Starting...");
        p.addView(status);
        p.addView(new View(this), new LinearLayout.LayoutParams(1, 0, 1));
        busy = true;
        game.prepare(this, new VotvGame.Progress() {
            @Override public void step(String what, int percent) { status.setText(what + "  " + percent + "%"); }
            @Override public void done(boolean ok, String error) {
                if (!ok) {
                    busy = false;
                    status.setText(error);
                    LinearLayout row = row();
                    add(row, button("TRY AGAIN", 26, v -> showPrepare()));
                    p.addView(row, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, t.px(100)));
                    return;
                }
                status.setText("Reading the panel art from your game...");
                new Thread(() -> {
                    VotvArt art = new VotvArt(VotvLauncherActivity.this);
                    if (!art.isReady()) art.extractFrom(game.pak());
                    runOnUiThread(() -> { busy = false; showHome(); });
                }, "VotvArt").start();
            }
        });
    }

    private void showHome() {
        LinearLayout p = screen("READY");
        gap(p, 18);
        LinearLayout readout = new LinearLayout(this);
        readout.setOrientation(LinearLayout.VERTICAL);
        readout.setBackground(t.screen());
        readout.setPadding(t.px(24), t.px(16), t.px(24), t.px(18));
        readout.addView(t.text(game.versionLabel(), 44, VotvTheme.GREEN, true));
        readout.addView(t.text(game.gameDir().getAbsolutePath(), 20, VotvTheme.DIM, true));
        gap(readout, 10);
        readout.addView(t.text(summary(), 24, VotvTheme.AMBER, true));
        p.addView(readout);
        LinearLayout banner = new LinearLayout(this);
        banner.setOrientation(LinearLayout.VERTICAL);
        crashBanner(banner);
        p.addView(banner);
        p.addView(new View(this), new LinearLayout.LayoutParams(1, 0, 1));
        TextView play = button("PLAY", 72, v -> play());
        play.setTextColor(VotvTheme.AMBER);
        play.setSelected(true);   // lit lamp strip, like a latched key on the bottom screen
        p.addView(play, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, t.px(220)));
        gap(p, 18);
        LinearLayout row = row();
        add(row, button("SETTINGS", 26, v -> showSettings()));
        add(row, button("SAVE CRASH REPORT", 26, v -> saveReport()));
        add(row, button("CHANGE GAME FILES", 26, v -> {
            game.prefs.edit().remove(VotvGame.PREF_GAME_DIR).apply();
            new VotvArt(this).forget();
            showFindGame();
        }));
        p.addView(row, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, t.px(90)));
    }

    private String summary() {
        return VotvGame.RES[game.get(VotvGame.S_RES, 1)] + "  ·  "
                + VotvGame.API[game.get(VotvGame.S_API, 0)]
                + "  ·  "
                + "CPU " + VotvGame.CPU[game.get(VotvGame.S_CPU, 1)] + "  ·  "
                + (game.get(VotvGame.S_FPS, 0) == 0 ? "no frame cap" : VotvGame.FPS[game.get(VotvGame.S_FPS, 0)] + " fps cap") + "  ·  "
                + "driver: " + game.driverName(game.prefs.getString(VotvGame.S_DRIVER, ""))
                + (ThorLink.isEnabled(this) ? "  ·  game link on" : "");
    }

    private void showSettings() {
        LinearLayout p = screen("PERFORMANCE");
        ScrollView sv = new ScrollView(this);
        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        sv.addView(list);
        gap(p, 12);
        p.addView(sv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));

        cycle(list, "Resolution", "Lower is faster. The Thor's top screen is 1920x1080.", VotvGame.S_RES, VotvGame.RES, 1);
        dx11Rows.clear();
        dx11Rows.add(cycle(list, "Frame cap", "A cap keeps the device cooler and frame pacing even. DirectX 11 only.", VotvGame.S_FPS, VotvGame.FPS, 0));
        cycle(list, "Graphics API", "DirectX 11 is the safe choice. Vulkan can be faster, test it.", VotvGame.S_API, VotvGame.API, 0);
        cycle(list, "Display path", "How frames reach the screen. Try DisplayX or DisplayX+ if the frame rate is stuck low. Standard is the safe choice.", VotvGame.S_DISPLAY, VotvGame.DISPLAY, 0);
        cycle(list, "Performance monitor", "Corner readout of GPU load and the game's busiest threads. Shows what limits the frame rate.", VotvPerfMonitor.PREF, VotvGame.ONOFF, 0);
        cycle(list, "Performance pack", "Cheaper fog, translucency and upscaling that keep the game's look. Turn off to compare.", VotvGame.S_PERFPACK, VotvGame.ONOFF, 1);
        cycle(list, "Frame generation", "Shows two frames for every one the game draws (30 looks like 60). Small input delay and some smearing on fast motion. Uses the Standard display path.", VotvGame.S_FRAMEGEN, VotvGame.ONOFF, 0);
        cycle(list, "Controller", "Plays with the Thor's buttons and sticks. Layout is listed in the README.", VotvGamepad.PREF_ENABLED, VotvGame.ONOFF, 1);
        cycle(list, "Button prompts", "In-game hints name the Thor's buttons (Use - X) instead of keys. Adds UE4SS to your game folder.", VotvGamepad.PREF_PROMPTS, VotvGame.ONOFF, 1);
        cycle(list, "Look speed", "How fast the right stick turns the camera.", VotvGamepad.PREF_LOOK, VotvGame.LOOK, 1);
        cycle(list, "Invert look", "Pushing the right stick up looks down.", VotvGamepad.PREF_INVERT, VotvGame.ONOFF, 0);
        cycle(list, "Audio", "PulseAudio is the stable choice. Direct has lower latency but crashed VotV on the Thor.", VotvGame.S_AUDIO, VotvGame.AUDIO, 0);
        cycle(list, "Auto-fix crashes", "After a crash, the next PLAY tries a safer setting.", VotvGame.S_AUTOFIX, VotvGame.ONOFF, 1);
        cycle(list, "Diagnostic log", "Records Wine and graphics errors for crash reports. Costs some speed: turn on only to chase a crash.", VotvGame.S_DIAG, VotvGame.ONOFF, 0);
        cycle(list, "CPU translation", "Fast gives more FPS, Stable fixes crashes.", VotvGame.S_CPU, VotvGame.CPU, 1);
        dx11Rows.add(cycle(list, "Performance overlay", "Shows FPS on the top screen. DirectX 11 only.", VotvGame.S_HUD, VotvGame.HUD, 0));
        updateDx11Rows();
        driverRow(list);
        LinearLayout panelRow = settingRow(list, "Bottom screen panel", "Knobs, map and controls on the Thor's second screen.");
        TextView pv = button(game.prefs.getBoolean(BottomScreenController.PREF_ENABLED, true) ? "On" : "Off", 26, null);
        pv.setOnClickListener(v -> {
            boolean on = !game.prefs.getBoolean(BottomScreenController.PREF_ENABLED, true);
            game.prefs.edit().putBoolean(BottomScreenController.PREF_ENABLED, on).apply();
            pv.setText(on ? "On" : "Off");
        });
        panelRow.addView(pv, new LinearLayout.LayoutParams(t.px(320), ViewGroup.LayoutParams.MATCH_PARENT));
        LinearLayout linkRow = settingRow(list, "Game link (beta)",
                "Lets the panel read the game live (clock, download, dishes, map) through a small mod. Adds UE4SS to your game folder; Off removes it.");
        TextView lv = button(ThorLink.isEnabled(this) ? "On" : "Off", 26, null);
        lv.setOnClickListener(v -> {
            boolean on = !ThorLink.isEnabled(this);
            ThorLink.setEnabled(this, on);
            lv.setText(on ? "On" : "Off");
        });
        linkRow.addView(lv, new LinearLayout.LayoutParams(t.px(320), ViewGroup.LayoutParams.MATCH_PARENT));

        gap(p, 12);
        LinearLayout row = row();
        add(row, button("DONE", 28, v -> showHome()));
        p.addView(row, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, t.px(90)));
    }

    private LinearLayout settingRow(LinearLayout list, String name, String help) {
        LinearLayout r = new LinearLayout(this);
        r.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout labels = new LinearLayout(this);
        labels.setOrientation(LinearLayout.VERTICAL);
        labels.addView(t.text(name, 30, VotvTheme.TEXT, false));
        labels.addView(t.text(help, 20, VotvTheme.DIM, false));
        r.addView(labels, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        r.setPadding(t.px(18), t.px(8), t.px(8), t.px(8));
        r.setBackground(t.inset());
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, t.px(104));
        lp.bottomMargin = t.px(10);
        list.addView(r, lp);
        return r;
    }

    /** Settings rows that only do something with DirectX 11; greyed out for Vulkan and DirectX 12. */
    private final List<LinearLayout> dx11Rows = new java.util.ArrayList<>();

    private void updateDx11Rows() {
        boolean dx11 = game.get(VotvGame.S_API, 0) == 0;
        for (LinearLayout r : dx11Rows) {
            r.setAlpha(dx11 ? 1f : 0.35f);
            for (int i = 0; i < r.getChildCount(); i++) r.getChildAt(i).setEnabled(dx11);
        }
    }

    private LinearLayout cycle(LinearLayout list, String name, String help, String key, String[] values, int def) {
        LinearLayout r = settingRow(list, name, help);
        TextView b = button(values[Math.min(values.length - 1, game.get(key, def))], 26, null);
        b.setOnClickListener(v -> {
            int n = (game.get(key, def) + 1) % values.length;
            game.set(key, n);
            b.setText(values[n]);
            if (key.equals(VotvGame.S_API)) updateDx11Rows();
        });
        r.addView(b, new LinearLayout.LayoutParams(t.px(320), ViewGroup.LayoutParams.MATCH_PARENT));
        return r;
    }

    private void driverRow(LinearLayout list) {
        LinearLayout r = settingRow(list, "GPU driver", "Use an imported Turnip driver (.zip) for better speed.");
        TextView b = button(game.driverName(game.prefs.getString(VotvGame.S_DRIVER, "")), 22, null);
        b.setOnClickListener(v -> {
            List<String> ds = game.drivers();
            int i = ds.indexOf(game.prefs.getString(VotvGame.S_DRIVER, ""));
            String next = ds.get((i + 1) % ds.size());
            game.prefs.edit().putString(VotvGame.S_DRIVER, next).apply();
            b.setText(game.driverName(next));
        });
        r.addView(b, new LinearLayout.LayoutParams(t.px(320), ViewGroup.LayoutParams.MATCH_PARENT));
        TextView imp = button("IMPORT", 22, v -> {
            Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            i.addCategory(Intent.CATEGORY_OPENABLE);
            i.setType("*/*");
            startActivityForResult(i, REQ_DRIVER);
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(t.px(160), ViewGroup.LayoutParams.MATCH_PARENT);
        lp.leftMargin = t.px(10);
        r.addView(imp, lp);
    }

    // ---------------------------------------------------------------- actions
    private void crashBanner(LinearLayout p) {
        com.winlator.cmod.container.Container c = game.container();
        long last = game.prefs.getLong(VotvGame.PREF_LAST_LAUNCH, 0);
        if (c == null) return;
        if (!VotvReport.crashedSince(c, last)) {
            if (last != 0) game.prefs.edit().putInt(VotvGame.PREF_FIX_STEP, 0).apply();
            return;
        }
        // Apply the next fallback step once per crash.
        String fix = game.prefs.getString(VotvGame.PREF_CRASH_SEEN + "_fix", null);
        if (game.prefs.getLong(VotvGame.PREF_CRASH_SEEN, 0) != last) {
            fix = ThorLink.offAfterCrash(this);
            if (fix == null && game.get(VotvGame.S_AUTOFIX, 1) == 1) {
                String module = VotvReport.crashModule(last);
                if (VotvReport.isAudioModule(module)) fix = game.applyAudioFix();
                // An audio crash says nothing about graphics or CPU: don't burn ladder steps on it.
                else fix = game.applyNextFix();
            }
            game.prefs.edit().putLong(VotvGame.PREF_CRASH_SEEN, last)
                    .putString(VotvGame.PREF_CRASH_SEEN + "_fix", fix).apply();
        }
        gap(p, 18);
        String fatal = VotvReport.fatalLine(c);
        StringBuilder msg = new StringBuilder("THE GAME CRASHED LAST TIME.");
        if (fatal != null) msg.append("\n").append(fatal);
        if (fix != null) msg.append("\nAuto-fix changed: ").append(fix).append(". Tap PLAY to try again.");
        msg.append("\nSAVE CRASH REPORT puts a zip in Download/VotV-Thor to send.");
        p.addView(t.text(msg.toString(), 22, VotvTheme.RED, false));
    }

    private void saveReport() {
        com.winlator.cmod.container.Container c = game.container();
        if (c == null) { Toast.makeText(this, "The game hasn't been set up yet.", Toast.LENGTH_LONG).show(); return; }
        new Thread(() -> {
            String msg;
            try {
                msg = "Saved " + VotvReport.save(game, c).getAbsolutePath();
            } catch (Exception e) {
                msg = "Couldn't save the report: " + e.getMessage();
            }
            final String m = msg;
            runOnUiThread(() -> Toast.makeText(this, m, Toast.LENGTH_LONG).show());
        }, "VotvReport").start();
    }

    private void play() {
        if (launching) return;
        launching = true;
        game.prefs.edit().putLong(VotvGame.PREF_LAST_LAUNCH, System.currentTimeMillis()).apply();
        if (ThorLink.isEnabled(this)) Toast.makeText(this, "Setting up the game link...", Toast.LENGTH_SHORT).show();
        // ThorLink.sync also installs or removes the button-prompt mod.
        new Thread(() -> {
            // Install or remove the panel link mod so the game folder matches the setting.
            String linkError = ThorLink.sync(this);
            runOnUiThread(() -> {
                launching = false;
                if (linkError != null) Toast.makeText(this, linkError + " Starting without it.", Toast.LENGTH_LONG).show();
                try {
                    startActivity(game.launchIntent(this));
                } catch (Exception e) {
                    Toast.makeText(this, "Couldn't start the game: " + e.getMessage(), Toast.LENGTH_LONG).show();
                }
            });
        }, "ThorLinkSync").start();
    }

    /** The creator's Patreon, for the support button. The game itself comes from itch.io. */
    static final String PATREON_URL = "https://www.patreon.com/cw/eternitydev";

    private void openCreator() { open(VotvArt.CREATOR_URL); }

    private void open(String url) {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
        } catch (Exception e) {
            Toast.makeText(this, url, Toast.LENGTH_LONG).show();
        }
    }

    private void findGame() {
        if (!hasFileAccess()) { requestFileAccess(); return; }
        status.setText("Looking for Voices of the Void...");
        new Thread(() -> {
            File dir = VotvGame.findGame();
            runOnUiThread(() -> accept(dir, "Couldn't find the game. Unzip it on this device, then try again or use CHOOSE FOLDER."));
        }, "VotvFind").start();
    }

    private void accept(File dir, String failMessage) {
        if (dir == null) { status.setText(failMessage); return; }
        game.setGameDir(dir);
        new VotvArt(this).forget();
        route();
    }

    private void chooseFolder() {
        if (!hasFileAccess()) { requestFileAccess(); return; }
        try {
            startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE), REQ_FOLDER);
        } catch (Exception e) {
            status.setText("This device has no folder picker. Use FIND MY GAME.");
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_FOLDER && resultCode == RESULT_OK && data != null && data.getData() != null) {
            File picked = treeUriToFile(data.getData());
            File dir = VotvGame.resolveGameDir(picked);
            accept(dir, "That folder doesn't contain Voices of the Void (looking for "
                    + VotvGame.SHIPPING_EXE + ").");
        } else if (requestCode == REQ_DRIVER && resultCode == RESULT_OK && data != null && data.getData() != null) {
            new Thread(() -> {
                String id = null;
                try { id = new AdrenotoolsManager(this).installDriver(data.getData()); } catch (Exception ignored) {}
                final String installed = id;
                runOnUiThread(() -> {
                    if (installed == null || installed.isEmpty()) {
                        Toast.makeText(this, "That file isn't a driver package.", Toast.LENGTH_LONG).show();
                    } else {
                        game.prefs.edit().putString(VotvGame.S_DRIVER, installed).apply();
                        Toast.makeText(this, "Driver installed: " + game.driverName(installed), Toast.LENGTH_LONG).show();
                    }
                    showSettings();
                });
            }, "VotvDriver").start();
        }
    }

    /** Converts a document-tree URI like primary:Download/votv to a real path. */
    private static File treeUriToFile(Uri uri) {
        try {
            String id = DocumentsContract.getTreeDocumentId(uri);
            int c = id.indexOf(':');
            String vol = c >= 0 ? id.substring(0, c) : id;
            String rel = c >= 0 ? id.substring(c + 1) : "";
            File base = vol.equalsIgnoreCase("primary") ? Environment.getExternalStorageDirectory() : new File("/storage/" + vol);
            return rel.isEmpty() ? base : new File(base, rel);
        } catch (Exception e) {
            return null;
        }
    }

    private boolean hasFileAccess() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) return Environment.isExternalStorageManager();
        return ContextCompat.checkSelfPermission(this, Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED;
    }

    private void requestFileAccess() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            try {
                startActivityForResult(new Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                        Uri.parse("package:" + getPackageName())), REQ_ALL_FILES);
            } catch (Exception e) {
                startActivityForResult(new Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION), REQ_ALL_FILES);
            }
        } else {
            ActivityCompat.requestPermissions(this, new String[]{Manifest.permission.READ_EXTERNAL_STORAGE,
                    Manifest.permission.WRITE_EXTERNAL_STORAGE}, REQ_STORAGE);
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        route();
    }

    // ---------------------------------------------------------------- helpers
    private TextView button(String label, float size, View.OnClickListener l) {
        TextView b = t.button(label, size);
        if (l != null) b.setOnClickListener(l);
        return b;
    }

    private TextView hint(String s) {
        TextView h = t.text(s, 24, VotvTheme.GREEN, true);
        h.setBackground(t.screen());
        h.setPadding(t.px(16), t.px(12), t.px(16), t.px(12));
        return h;
    }

    private LinearLayout row() {
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.HORIZONTAL);
        return r;
    }

    private void add(LinearLayout row, View v) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1);
        if (row.getChildCount() > 0) lp.leftMargin = t.px(16);
        row.addView(v, lp);
    }

    private void gap(ViewGroup p, int h) {
        p.addView(new View(this), new LinearLayout.LayoutParams(1, t.px(h)));
    }
}
