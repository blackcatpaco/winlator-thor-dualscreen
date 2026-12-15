package com.winlator.cmod.thor;

import android.app.Activity;
import android.app.Presentation;
import android.content.Context;
import android.content.SharedPreferences;
import android.hardware.display.DisplayManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.Display;
import android.view.View;
import android.view.WindowManager;

import androidx.preference.PreferenceManager;

import com.winlator.cmod.xserver.XServer;

/**
 * Shows a BottomPanel on the device's secondary display (the AYN Thor's bottom
 * screen) while a game is running. The game itself stays on the main display.
 * Does nothing on single-screen devices.
 */
public class BottomScreenController implements DisplayManager.DisplayListener {
    private static final String TAG = "ThorBottomScreen";
    public static final String PREF_ENABLED = "thor_bottom_panel_enabled";

    private final Activity activity;
    private final XServer xServer;
    private final BottomPanel panel;
    private final DisplayManager displayManager;
    private PanelPresentation presentation;

    public BottomScreenController(Activity activity, XServer xServer, BottomPanel panel) {
        this.activity = activity;
        this.xServer = xServer;
        this.panel = panel;
        this.displayManager = (DisplayManager) activity.getSystemService(Context.DISPLAY_SERVICE);
        if (activity instanceof com.winlator.cmod.XServerDisplayActivity) {
            com.winlator.cmod.XServerDisplayActivity xs = (com.winlator.cmod.XServerDisplayActivity) activity;
            panel.setQuitAction(xs::quitGame);
        }
    }

    public static boolean isEnabled(Context context) {
        SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(context);
        return prefs.getBoolean(PREF_ENABLED, true);
    }

    public static final String PREF_LAYOUT = "thor_bottom_panel_layout";

    /** "votv" (default) = Voices of the Void panel, "trackpad" = generic trackpad + hotkeys. */
    public static BottomPanel createPanel(Context context) {
        SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(context);
        if ("trackpad".equals(prefs.getString(PREF_LAYOUT, "votv"))) return new TrackpadHotkeyPanel();
        return new VotvPanel();
    }

    /** Pauses the panel's work while the game is in the background. */
    private final android.app.Application.ActivityLifecycleCallbacks lifecycle =
            new android.app.Application.ActivityLifecycleCallbacks() {
        @Override public void onActivityResumed(Activity a) { if (a == activity) updateVisible(); }
        @Override public void onActivityPaused(Activity a) { if (a == activity) panel.setVisible(false); }
        @Override public void onActivityCreated(Activity a, Bundle b) {}
        @Override public void onActivityStarted(Activity a) {}
        @Override public void onActivityStopped(Activity a) {}
        @Override public void onActivitySaveInstanceState(Activity a, Bundle b) {}
        @Override public void onActivityDestroyed(Activity a) {}
    };

    /** Visible only while the bottom screen is on and the game is in front. */
    private void updateVisible() {
        if (presentation == null) return;
        boolean on = presentation.getDisplay().getState() != Display.STATE_OFF;
        panel.setVisible(on && !activity.isFinishing());
    }

    public void start() {
        if (displayManager == null) return;
        activity.getApplication().registerActivityLifecycleCallbacks(lifecycle);
        displayManager.registerDisplayListener(this, new Handler(Looper.getMainLooper()));
        showOnSecondaryDisplay();
    }

    public void stop() {
        activity.getApplication().unregisterActivityLifecycleCallbacks(lifecycle);
        if (displayManager != null) displayManager.unregisterDisplayListener(this);
        dismiss();
    }

    private Display findSecondaryDisplay() {
        Display[] displays = displayManager.getDisplays(DisplayManager.DISPLAY_CATEGORY_PRESENTATION);
        int ownDisplay = activity.getWindowManager().getDefaultDisplay().getDisplayId();
        for (Display d : displays) {
            if (d.getDisplayId() != ownDisplay && d.isValid()) return d;
        }
        for (Display d : displayManager.getDisplays()) {
            if (d.getDisplayId() != ownDisplay && d.getDisplayId() != Display.DEFAULT_DISPLAY && d.isValid()) return d;
        }
        return null;
    }

    private void showOnSecondaryDisplay() {
        if (presentation != null || activity.isFinishing()) return;
        Display display = findSecondaryDisplay();
        if (display == null) {
            Log.i(TAG, "No secondary display found");
            return;
        }
        try {
            presentation = new PanelPresentation(activity, display, xServer, panel);
            presentation.setOnDismissListener(d -> presentation = null);
            presentation.show();
            Log.i(TAG, "Bottom panel shown on display " + display.getDisplayId() + " (" + display.getName() + ")");
        } catch (WindowManager.InvalidDisplayException e) {
            Log.w(TAG, "Could not show bottom panel", e);
            presentation = null;
        }
    }

    private void dismiss() {
        if (presentation != null) {
            panel.onDetach();
            presentation.dismiss();
            presentation = null;
        }
    }

    @Override public void onDisplayAdded(int displayId) { showOnSecondaryDisplay(); }

    @Override public void onDisplayRemoved(int displayId) {
        if (presentation != null && presentation.getDisplay().getDisplayId() == displayId) dismiss();
    }

    @Override public void onDisplayChanged(int displayId) {
        // The Thor can switch its bottom screen off on its own; stop the panel's work while it's dark.
        if (presentation != null && presentation.getDisplay().getDisplayId() == displayId) updateVisible();
    }

    static class PanelPresentation extends Presentation {
        private final XServer xServer;
        private final BottomPanel panel;

        PanelPresentation(Context outer, Display display, XServer xServer, BottomPanel panel) {
            super(outer, display);
            this.xServer = xServer;
            this.panel = panel;
        }

        @Override
        protected void onCreate(Bundle savedInstanceState) {
            super.onCreate(savedInstanceState);
            // Never take key focus: gamepad and keyboard input must keep going to the game window.
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                    | WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
            View content = panel.createView(getContext(), xServer);
            setContentView(content);
            content.setSystemUiVisibility(View.SYSTEM_UI_FLAG_FULLSCREEN
                    | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                    | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                    | View.SYSTEM_UI_FLAG_LAYOUT_STABLE);
        }
    }
}
