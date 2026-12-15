package com.winlator.cmod.thor;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.view.View;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.shadows.ShadowLooper;

import java.io.File;
import java.io.FileOutputStream;
import java.lang.reflect.Method;

/**
 * Renders the launcher's screens at the Thor's top-screen size (1920x1080) to app/build/panel-shots/
 * for a visual check next to the bottom panel. -Dvotv.pak=... renders with the game's fonts.
 */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = 34, qualifiers = "w1920dp-h1080dp-land-mdpi")
public class LauncherScreenshotTest {
    private static final int W = 1920, H = 1080;

    @Test
    public void renderScreens() throws Exception {
        android.content.Context ctx = org.robolectric.RuntimeEnvironment.getApplication();
        String pak = System.getProperty("votv.pak");
        if (pak != null && new File(pak).isFile()) new VotvArt(ctx).extractFrom(new File(pak));
        File out = new File("build/panel-shots");
        out.mkdirs();

        org.robolectric.shadows.ShadowEnvironment.addExternalDir(new File(ctx.getFilesDir(), "sdcard").getAbsolutePath());
        ActivityController<VotvLauncherActivity> c = Robolectric.buildActivity(VotvLauncherActivity.class).setup();
        VotvLauncherActivity a = c.get();
        View root = a.getWindow().getDecorView().findViewById(android.R.id.content);
        ShadowLooper.idleMainLooper();
        shot(root, new File(out, "launcher-1-find.png"));

        File game = new File(ctx.getFilesDir(), "a0.10.0_2/WindowsNoEditor");
        game.mkdirs();
        androidx.preference.PreferenceManager.getDefaultSharedPreferences(ctx).edit()
                .putString(VotvGame.PREF_GAME_DIR, game.getAbsolutePath()).commit();
        for (String[] s : new String[][]{{"showHome", "launcher-2-home"}, {"showSettings", "launcher-3-settings"}}) {
            Method m = VotvLauncherActivity.class.getDeclaredMethod(s[0]);
            m.setAccessible(true);
            m.invoke(a);
            ShadowLooper.idleMainLooper();
            shot(root, new File(out, s[1] + ".png"));
        }
        // Settings with Vulkan picked: the DirectX 11-only rows grey out.
        androidx.preference.PreferenceManager.getDefaultSharedPreferences(ctx).edit().putInt(VotvGame.S_API, 2).commit();
        Method m = VotvLauncherActivity.class.getDeclaredMethod("showSettings");
        m.setAccessible(true);
        m.invoke(a);
        ShadowLooper.idleMainLooper();
        shot(root, new File(out, "launcher-4-settings-vulkan.png"));
    }

    private static void shot(View root, File f) throws Exception {
        root.measure(View.MeasureSpec.makeMeasureSpec(W, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(H, View.MeasureSpec.EXACTLY));
        root.layout(0, 0, W, H);
        Bitmap b = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888);
        root.draw(new Canvas(b));
        try (FileOutputStream o = new FileOutputStream(f)) { b.compress(Bitmap.CompressFormat.PNG, 100, o); }
    }
}
