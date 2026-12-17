package com.winlator.cmod.thor;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.view.View;


import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.shadows.ShadowLooper;

import java.io.File;
import java.io.FileOutputStream;
import java.lang.reflect.Field;
import java.lang.reflect.Method;

/**
 * Renders every bottom-panel page at the Thor's 1240x1080 to app/build/panel-shots/ for a visual check.
 * Optional: -Dvotv.pak=/path/to/VotV-WindowsNoEditor.pak renders with the game's art and fonts,
 * and -Dvotv.live=1 fills the readouts with sample game-link data.
 */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = 34, qualifiers = "w1240dp-h1080dp-land-mdpi")
public class PanelScreenshotTest {
    private static final int W = 1240, H = 1080;

    @Test
    public void renderPages() throws Exception {
        Context ctx = org.robolectric.RuntimeEnvironment.getApplication();
        String pak = System.getProperty("votv.pak");
        if (pak != null && new File(pak).isFile()) new VotvArt(ctx).extractFrom(new File(pak));
        File out = new File("build/panel-shots");
        out.mkdirs();

        boolean liveData = System.getProperty("votv.live") != null;
        if (liveData) {
            File game = new File(ctx.getFilesDir(), "fake-game");
            game.mkdirs();
            androidx.preference.PreferenceManager.getDefaultSharedPreferences(ctx).edit()
                    .putBoolean(ThorLink.PREF_ENABLED, true)
                    .putString(VotvGame.PREF_GAME_DIR, game.getAbsolutePath()).commit();
        }
        VotvPanel panel = new VotvPanel();
        View root = panel.createView(ctx, null);
        ShadowLooper.idleMainLooper();
        shot(root, new File(out, "standby.png"));
        Field sf = VotvPanel.class.getDeclaredField("standby");
        sf.setAccessible(true);
        Method ready = VotvStandby.class.getDeclaredMethod("ready");
        ready.setAccessible(true);
        ready.invoke(sf.get(panel));
        Method showTab = VotvPanel.class.getDeclaredMethod("showTab", int.class);
        showTab.setAccessible(true);
        String[] names = {"0-stolas", "1-player", "2-map", "3-base", "4-kit", "5-game"};
        for (int i = 0; i < names.length; i++) {
            showTab.invoke(panel, i);
            ShadowLooper.idleMainLooper();
            if (liveData) injectLive(panel, null);
            shot(root, new File(out, names[i] + ".png"));
        }
        if (liveData) {
            // PLAYER tab at its worst: sanity breaking, bleeding, burning, underwater
            showTab.invoke(panel, 1);
            ShadowLooper.idleMainLooper();
            JSONObject bad = new JSONObject("{\"game\":true,\"vitals\":{\"health\":19,\"maxHealth\":100,\"food\":9,\"sleep\":7,"
                    + "\"sanity\":0.12,\"sanityOn\":true,\"sanityTier\":2,\"radiation\":2.4,\"air\":35,\"underwater\":true,"
                    + "\"burning\":true,\"exhausted\":true,\"effects\":[{\"name\":\"bloodLoss\",\"time\":30},{\"name\":\"lsd\",\"time\":200}]}}");
            Field lf = VotvPanel.class.getDeclaredField("linkListener");
            lf.setAccessible(true);
            ((GameLink.Listener) lf.get(panel)).onState(bad);
            shot(root, new File(out, "1-player-critical.png"));
        }
        // PortaSTOLAS: each console page, as it comes up when the player walks up to that console
        showTab.invoke(panel, 0);
        Field st = VotvPanel.class.getDeclaredField("stolas");
        st.setAccessible(true);
        for (String id : PortaStolas.IDS) {
            if (liveData) injectLive(panel, id);
            else ((PortaStolas) st.get(panel)).showConsole(id);
            ShadowLooper.idleMainLooper();
            shot(root, new File(out, "stolas-" + id + ".png"));
        }
        Method atv = VotvPanel.class.getDeclaredMethod("atvPage");
        atv.setAccessible(true);
        Method setPage = VotvPanel.class.getDeclaredMethod("setPage", View.class);
        setPage.setAccessible(true);
        setPage.invoke(panel, atv.invoke(panel));
        shot(root, new File(out, "6-atv.png"));
        panel.onDetach();
    }

    private static void injectLive(VotvPanel panel, String console) throws Exception {
        JSONObject s = new JSONObject("{\"mod\":2,\"tick\":42,\"ack\":3,\"game\":true,"
                + "\"console\":{" + (console == null ? "" : "\"at\":\"" + console + "\",\"dist\":120") + "},"
                + "\"coords\":{\"cooldown\":0,\"log2\":\"<c>Initializing quick scan...</>\\nPinging... Status: [FINE]\"},"
                + "\"playback\":{\"active\":true,\"volume\":7,\"index\":2,\"text\":\"Signal 12: radio burst, sector C\"},"
                + "\"log\":[\"1 pong\",\"2 dump.txt written (812 lines)\"],"
                + "\"download\":{\"active\":true,\"progress\":0.42,\"fr\":1.5,\"po\":-3,\"frOffset\":0.1,\"poOffset\":-0.25,\"frFilter\":true,\"detect\":0.8,\"frSpeed\":100,\"poSpeed\":-5,\"polarityDir\":2},"
                + "\"process\":{\"active\":true,\"progress\":0.62,\"level\":2},\"power\":{\"total\":100,\"used\":41,\"ratio\":0.41,\"brokenServers\":1},"
                + "\"save\":{\"points\":1234},\"clock\":{\"hour\":21,\"minute\":7,\"dayNum\":3,\"rain\":true},"
                + "\"player\":{\"x\":0,\"y\":0,\"yaw\":45},\"dishes\":[{\"i\":0,\"cal\":1,\"name\":\"alpha\"},{\"i\":1,\"cal\":0.7,\"name\":\"bravo\"},{\"i\":4,\"cal\":0.2,\"name\":\"echo\"}],"
                + "\"vitals\":{\"health\":72,\"maxHealth\":100,\"food\":18,\"sleep\":55,\"sanity\":0.64,\"sanityOn\":true,"
                + "\"sanityTier\":1,\"coffee\":40,\"radiation\":0,\"air\":100,\"burning\":false,\"exhausted\":false,"
                + "\"underwater\":false,\"dead\":false,\"ragdoll\":false,"
                + "\"effects\":[{\"name\":\"foodPoison\",\"time\":95,\"max\":0,\"strength\":1},{\"name\":\"nausea\",\"time\":40,\"max\":0,\"strength\":0.5},{\"name\":\"poo\",\"time\":60,\"max\":0,\"strength\":1}]}}");
        Field f = VotvPanel.class.getDeclaredField("linkListener");
        f.setAccessible(true);
        ((GameLink.Listener) f.get(panel)).onState(s);
    }

    private static void shot(View root, File f) throws Exception {
        ShadowLooper.idleMainLooper();
        root.measure(View.MeasureSpec.makeMeasureSpec(W, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(H, View.MeasureSpec.EXACTLY));
        root.layout(0, 0, W, H);
        Bitmap b = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888);
        root.draw(new Canvas(b));
        try (FileOutputStream o = new FileOutputStream(f)) {
            b.compress(Bitmap.CompressFormat.PNG, 100, o);
        }
    }
}
