package com.winlator.cmod.thor;

import android.annotation.SuppressLint;
import android.os.Handler;
import android.os.Looper;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.widget.TextView;

import com.winlator.cmod.xserver.Pointer;
import com.winlator.cmod.xserver.XKeycode;

/** Builds buttons that drive the game through InputBridge. */
final class VotvControls {
    final VotvTheme theme;
    final InputBridge input;
    private final Handler main = new Handler(Looper.getMainLooper());

    VotvControls(VotvTheme theme, InputBridge input) {
        this.theme = theme;
        this.input = input;
    }

    interface Press { void down(); void up(); }

    @SuppressLint("ClickableViewAccessibility")
    TextView hold(String label, float size, Press press) {
        TextView b = theme.button(label, size);
        b.setOnTouchListener((v, e) -> {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    v.setPressed(true);
                    v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
                    press.down();
                    return true;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    v.setPressed(false);
                    press.up();
                    return true;
            }
            return true;
        });
        return b;
    }

    /** Key held for as long as the button is held. */
    TextView key(String label, float size, XKeycode... keys) {
        return hold(label, size, new Press() {
            public void down() { for (XKeycode k : keys) input.key(k, true); }
            public void up() { for (int i = keys.length - 1; i >= 0; i--) input.key(keys[i], false); }
        });
    }

    TextView mouse(String label, float size, Pointer.Button button) {
        return hold(label, size, new Press() {
            public void down() { input.button(button, true); }
            public void up() { input.button(button, false); }
        });
    }

    /** Key held plus a mouse button, e.g. place mode R + RMB. */
    TextView keyMouse(String label, float size, XKeycode key, Pointer.Button button) {
        return hold(label, size, new Press() {
            public void down() { input.key(key, true); input.button(button, true); }
            public void up() { input.button(button, false); input.key(key, false); }
        });
    }

    /** Types a console command and presses Enter. */
    TextView macro(String label, float size, String command) {
        TextView b = theme.button(label, size);
        b.setOnClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
            input.typeText(command);
            input.tapKey(XKeycode.KEY_ENTER);
        });
        return b;
    }

    TextView action(String label, float size, Runnable r) {
        TextView b = theme.button(label, size);
        b.setOnClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
            r.run();
        });
        return b;
    }

    // ---- knob turning: hold E and roll the wheel, release E after a pause ----
    private boolean eHeld;
    private final Runnable releaseE = this::releaseENow;

    private void releaseENow() {
        if (eHeld) { input.key(XKeycode.KEY_E, false); eHeld = false; }
    }

    /** One knob step: +1 rolls the wheel up, -1 down, with E held. */
    void knobStep(int dir) {
        if (!eHeld) { input.key(XKeycode.KEY_E, true); eHeld = true; }
        input.wheel(dir > 0 ? 1 : -1);
        main.removeCallbacks(releaseE);
        main.postDelayed(releaseE, 300);
    }

    void release() {
        main.removeCallbacks(releaseE);
        releaseE.run();
    }

    static void tick(View v) {
        v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
    }
}
