package com.winlator.cmod.thor;

import android.annotation.SuppressLint;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.GridLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.preference.PreferenceManager;

import com.winlator.cmod.xserver.Pointer;
import com.winlator.cmod.xserver.XKeycode;
import com.winlator.cmod.xserver.XServer;

import java.util.ArrayList;
import java.util.List;

/**
 * First bottom-screen panel: a trackpad on the left, mouse buttons under it,
 * and a grid of hold-to-press hotkeys on the right.
 *
 * Hotkeys come from the preference "thor_bottom_panel_keys": a comma separated
 * list of LABEL=KEY_NAME pairs, where KEY_NAME is an XKeycode name such as KEY_E.
 */
public class TrackpadHotkeyPanel implements BottomPanel {
    public static final String PREF_KEYS = "thor_bottom_panel_keys";
    public static final String DEFAULT_KEYS =
            "Esc=KEY_ESC,Tab=KEY_TAB,E=KEY_E,Q=KEY_Q,F=KEY_F,R=KEY_R,G=KEY_G,"
          + "Space=KEY_SPACE,Shift=KEY_SHIFT_L,Ctrl=KEY_CTRL_L,1=KEY_1,2=KEY_2";

    private static final int BG = Color.rgb(12, 14, 18);
    private static final int PAD_BG = Color.rgb(28, 32, 40);
    private static final int KEY_BG = Color.rgb(40, 46, 58);
    private static final int KEY_DOWN = Color.rgb(90, 140, 220);

    static class Hotkey {
        final String label;
        final XKeycode key;
        Hotkey(String label, XKeycode key) { this.label = label; this.key = key; }
    }

    static List<Hotkey> parseKeys(String spec) {
        List<Hotkey> out = new ArrayList<>();
        if (spec == null) return out;
        for (String part : spec.split(",")) {
            String[] kv = part.trim().split("=", 2);
            if (kv.length != 2) continue;
            try {
                out.add(new Hotkey(kv[0].trim(), XKeycode.valueOf(kv[1].trim())));
            } catch (IllegalArgumentException ignored) {
                // Unknown key name: skip it rather than crash the game.
            }
        }
        return out;
    }

    @Override
    public View createView(Context context, XServer xServer) {
        InputBridge input = new InputBridge(xServer);
        SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(context);
        float sensitivity = prefs.getFloat("cursor_speed", 1.0f);
        List<Hotkey> keys = parseKeys(prefs.getString(PREF_KEYS, DEFAULT_KEYS));
        if (keys.isEmpty()) keys = parseKeys(DEFAULT_KEYS);

        int gap = dp(context, 6);
        LinearLayout root = new LinearLayout(context);
        root.setOrientation(LinearLayout.HORIZONTAL);
        root.setBackgroundColor(BG);
        root.setPadding(gap, gap, gap, gap);

        // Left: trackpad with mouse buttons under it.
        LinearLayout left = new LinearLayout(context);
        left.setOrientation(LinearLayout.VERTICAL);
        TrackpadSurface pad = new TrackpadSurface(context, input, sensitivity);
        pad.setBackground(rounded(PAD_BG, dp(context, 12)));
        left.addView(pad, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        LinearLayout mouseRow = new LinearLayout(context);
        mouseRow.setOrientation(LinearLayout.HORIZONTAL);
        mouseRow.addView(mouseButton(context, input, "L", Pointer.Button.BUTTON_LEFT), weighted(gap));
        mouseRow.addView(mouseButton(context, input, "M", Pointer.Button.BUTTON_MIDDLE), weighted(gap));
        mouseRow.addView(mouseButton(context, input, "R", Pointer.Button.BUTTON_RIGHT), weighted(gap));
        left.addView(mouseRow, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(context, 56)));

        root.addView(left, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 0.58f));

        // Right: hotkey grid.
        GridLayout grid = new GridLayout(context);
        int cols = 3;
        grid.setColumnCount(cols);
        grid.setRowCount((keys.size() + cols - 1) / cols);
        for (int i = 0; i < keys.size(); i++) {
            Hotkey hk = keys.get(i);
            GridLayout.LayoutParams lp = new GridLayout.LayoutParams(
                    GridLayout.spec(i / cols, 1f), GridLayout.spec(i % cols, 1f));
            lp.width = 0;
            lp.height = 0;
            lp.setMargins(gap / 2, gap / 2, gap / 2, gap / 2);
            grid.addView(keyButton(context, input, hk), lp);
        }
        LinearLayout.LayoutParams gridLp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 0.42f);
        gridLp.leftMargin = gap;
        root.addView(grid, gridLp);
        return root;
    }

    private static LinearLayout.LayoutParams weighted(int gap) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f);
        lp.setMargins(gap / 2, gap, gap / 2, 0);
        return lp;
    }

    @SuppressLint("ClickableViewAccessibility")
    private static View mouseButton(Context ctx, InputBridge input, String label, Pointer.Button button) {
        TextView v = label(ctx, label);
        v.setOnTouchListener((view, e) -> {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    input.button(button, true);
                    view.setBackground(rounded(KEY_DOWN, dp(ctx, 10)));
                    return true;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    input.button(button, false);
                    view.setBackground(rounded(KEY_BG, dp(ctx, 10)));
                    return true;
            }
            return true;
        });
        return v;
    }

    @SuppressLint("ClickableViewAccessibility")
    private static View keyButton(Context ctx, InputBridge input, Hotkey hk) {
        TextView v = label(ctx, hk.label);
        v.setOnTouchListener((view, e) -> {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    input.key(hk.key, true);
                    view.setBackground(rounded(KEY_DOWN, dp(ctx, 10)));
                    view.performHapticFeedback(android.view.HapticFeedbackConstants.KEYBOARD_TAP);
                    return true;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    input.key(hk.key, false);
                    view.setBackground(rounded(KEY_BG, dp(ctx, 10)));
                    return true;
            }
            return true;
        });
        return v;
    }

    private static TextView label(Context ctx, String text) {
        TextView v = new TextView(ctx);
        v.setText(text);
        v.setTextColor(Color.WHITE);
        v.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18);
        v.setGravity(Gravity.CENTER);
        v.setBackground(rounded(KEY_BG, dp(ctx, 10)));
        return v;
    }

    static GradientDrawable rounded(int color, float radius) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(radius);
        return d;
    }

    static int dp(Context ctx, float v) {
        return (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, ctx.getResources().getDisplayMetrics());
    }

    /**
     * One finger drag moves the mouse, a quick tap left clicks, a two finger tap
     * right clicks, and a two finger vertical drag scrolls.
     */
    public static class TrackpadSurface extends FrameLayout {
        private static final long TAP_MS = 180;
        private static final float SCROLL_STEP_PX = 40f;

        private final InputBridge input;
        private final float sensitivity;
        private float lastX, lastY, accX, accY, scrollAcc, moved;
        private long downTime;
        private int maxPointers;

        public TrackpadSurface(Context ctx, InputBridge input, float sensitivity) {
            super(ctx);
            this.input = input;
            this.sensitivity = sensitivity;
            setClickable(true);
        }

        @SuppressLint("ClickableViewAccessibility")
        @Override
        public boolean onTouchEvent(MotionEvent e) {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    lastX = e.getX(); lastY = e.getY();
                    accX = accY = scrollAcc = moved = 0;
                    downTime = e.getEventTime();
                    maxPointers = 1;
                    return true;
                case MotionEvent.ACTION_POINTER_DOWN:
                    maxPointers = Math.max(maxPointers, e.getPointerCount());
                    lastX = avgX(e); lastY = avgY(e);
                    return true;
                case MotionEvent.ACTION_MOVE: {
                    float x = avgX(e), y = avgY(e);
                    float dx = x - lastX, dy = y - lastY;
                    lastX = x; lastY = y;
                    moved += Math.abs(dx) + Math.abs(dy);
                    if (e.getPointerCount() >= 2) {
                        scrollAcc += dy;
                        int notches = (int) (scrollAcc / SCROLL_STEP_PX);
                        if (notches != 0) {
                            input.wheel(notches);
                            scrollAcc -= notches * SCROLL_STEP_PX;
                        }
                    } else {
                        accX += dx * sensitivity;
                        accY += dy * sensitivity;
                        int ix = (int) accX, iy = (int) accY;
                        accX -= ix; accY -= iy;
                        input.moveBy(ix, iy);
                    }
                    return true;
                }
                case MotionEvent.ACTION_POINTER_UP: {
                    // Keep tracking from the remaining finger without a jump.
                    int up = e.getActionIndex();
                    float sx = 0, sy = 0; int n = 0;
                    for (int i = 0; i < e.getPointerCount(); i++) {
                        if (i == up) continue;
                        sx += e.getX(i); sy += e.getY(i); n++;
                    }
                    if (n > 0) { lastX = sx / n; lastY = sy / n; }
                    return true;
                }
                case MotionEvent.ACTION_UP: {
                    boolean quick = e.getEventTime() - downTime < TAP_MS * (maxPointers > 1 ? 2 : 1);
                    if (quick && moved < 24) {
                        input.click(maxPointers > 1 ? Pointer.Button.BUTTON_RIGHT : Pointer.Button.BUTTON_LEFT);
                    }
                    return true;
                }
                case MotionEvent.ACTION_CANCEL:
                    return true;
            }
            return super.onTouchEvent(e);
        }

        private static float avgX(MotionEvent e) {
            float s = 0; for (int i = 0; i < e.getPointerCount(); i++) s += e.getX(i); return s / e.getPointerCount();
        }

        private static float avgY(MotionEvent e) {
            float s = 0; for (int i = 0; i < e.getPointerCount(); i++) s += e.getY(i); return s / e.getPointerCount();
        }
    }
}
