package com.winlator.cmod.thor;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import androidx.preference.PreferenceManager;
import android.view.InputDevice;
import android.view.KeyEvent;
import android.view.MotionEvent;

import com.winlator.cmod.xserver.Pointer;
import com.winlator.cmod.xserver.XKeycode;
import com.winlator.cmod.xserver.XServer;

import java.util.HashMap;

/**
 * Built-in controller support for Voices of the Void, which only reads keyboard and mouse.
 * Turns the Thor's controls (or any Android gamepad) into the game's default keys:
 *
 *   Left stick  W A S D            L3  Sprint (toggle, Left Shift; ends when you stop)
 *   Right stick look / mouse       R3  Zoom (X)
 *   RT  left mouse (grab, use)     LT  right mouse (rotate)
 *   A   Jump (Space)               B   Crouch (Left Ctrl)
 *   X   Interact (E)               Y   Flashlight (F)
 *   RB  Use equipment (Left Alt)   LB  Hand item (R): tap = to hotbar, hold = to inventory,
 *                                      hold + RT = throw, hold + LT = place (release LT to put down)
 *   D-pad up/down  scroll wheel    D-pad left  Offhand (C)   D-pad right  Highlight nearby (G)
 *   Select  Esc (pause)            Start  Inventory (Tab)
 *
 * In the inventory, items are dropped by dragging them off the inventory: hold RT on the item,
 * push the right stick past the inventory's edge and let go.
 *
 * Keys follow the game's DefaultInput.ini (a0.10): drop = R, offhand = C (T is ragdoll). Outputs are reference counted so a trigger
 * that reports both as a key and as an axis never sends a double press or an early release.
 */
public final class VotvGamepad {
    public static final String PREF_ENABLED = "votv_pad";
    public static final String PREF_LOOK = "votv_pad_look";
    public static final String PREF_INVERT = "votv_pad_invert";
    /** Show these buttons in the game's key prompts (needs UE4SS, see ThorLink). */
    public static final String PREF_PROMPTS = "votv_pad_prompts";

    /** A button, the game key it sends (Unreal key name) and how prompts name it. */
    static final class Control {
        final String label; final int keycode; final String key;
        Control(String label, int keycode, String key) { this.label = label; this.keycode = keycode; this.key = key; }
    }

    /** The button layout. Input and the in-game prompts both come from this table. */
    static final Control[] BUTTONS = {
            new Control("A", KeyEvent.KEYCODE_BUTTON_A, "SpaceBar"),
            new Control("B", KeyEvent.KEYCODE_BUTTON_B, "LeftControl"),
            new Control("X", KeyEvent.KEYCODE_BUTTON_X, "E"),
            new Control("Y", KeyEvent.KEYCODE_BUTTON_Y, "F"),
            new Control("LB", KeyEvent.KEYCODE_BUTTON_L1, "R"),
            new Control("RB", KeyEvent.KEYCODE_BUTTON_R1, "LeftAlt"),
            new Control("LT", KeyEvent.KEYCODE_BUTTON_L2, "RightMouseButton"),
            new Control("RT", KeyEvent.KEYCODE_BUTTON_R2, "LeftMouseButton"),
            new Control("R3", KeyEvent.KEYCODE_BUTTON_THUMBR, "X"),
            new Control("Select", KeyEvent.KEYCODE_BUTTON_SELECT, "Escape"),
            new Control("Start", KeyEvent.KEYCODE_BUTTON_START, "Tab"),
            new Control("D-pad Up", KeyEvent.KEYCODE_DPAD_UP, "MouseScrollUp"),
            new Control("D-pad Down", KeyEvent.KEYCODE_DPAD_DOWN, "MouseScrollDown"),
            new Control("D-pad Left", KeyEvent.KEYCODE_DPAD_LEFT, "C"),
            new Control("D-pad Right", KeyEvent.KEYCODE_DPAD_RIGHT, "G"),
    };

    /** Unreal key name -> button label, for the ThorButtons mod's buttons.txt. */
    public static java.util.LinkedHashMap<String, String> promptLabels() {
        java.util.LinkedHashMap<String, String> m = new java.util.LinkedHashMap<>();
        for (Control c : BUTTONS) m.put(c.key, c.label);
        m.put("LeftShift", "L3");
        for (String k : new String[]{"W", "A", "S", "D"}) m.put(k, "LS");
        return m;
    }

    /** True when the game should show controller buttons in its prompts. */
    public static boolean promptsEnabled(Context ctx) {
        SharedPreferences p = PreferenceManager.getDefaultSharedPreferences(ctx);
        return p.getInt(PREF_ENABLED, 1) == 1 && p.getInt(PREF_PROMPTS, 1) == 1;
    }

    /** Look speed in pixels per frame at full stick, for Slow / Normal / Fast. */
    private static final float[] LOOK_SPEED = {9f, 16f, 26f};

    private static final float STICK_ON = 0.45f, STICK_OFF = 0.30f;
    private static final float LOOK_DEADZONE = 0.12f;
    private static final float TRIGGER_ON = 0.35f, TRIGGER_OFF = 0.20f;
    private static final long FRAME_MS = 8, WHEEL_REPEAT_MS = 140;

    /** Something the game receives: a key, a mouse button or a wheel direction. */
    private static final class Out {
        final XKeycode key; final Pointer.Button mouse; final int wheel;
        int count;
        Out(XKeycode key, Pointer.Button mouse, int wheel) { this.key = key; this.mouse = mouse; this.wheel = wheel; }
    }
    private static Out key(XKeycode k) { return new Out(k, null, 0); }

    private final Out jump = key(XKeycode.KEY_SPACE), crouch = key(XKeycode.KEY_CTRL_L),
            use = key(XKeycode.KEY_E), flashlight = key(XKeycode.KEY_F), drop = key(XKeycode.KEY_R),
            equipment = key(XKeycode.KEY_ALT_L), offhand = key(XKeycode.KEY_C), highlight = key(XKeycode.KEY_G),
            pause = key(XKeycode.KEY_ESC), inventory = key(XKeycode.KEY_TAB), zoom = key(XKeycode.KEY_X),
            sprint = key(XKeycode.KEY_SHIFT_L),
            fwd = key(XKeycode.KEY_W), back = key(XKeycode.KEY_S), left = key(XKeycode.KEY_A), right = key(XKeycode.KEY_D),
            lmb = new Out(null, Pointer.Button.BUTTON_LEFT, 0), rmb = new Out(null, Pointer.Button.BUTTON_RIGHT, 0),
            wheelUp = new Out(null, null, 1), wheelDown = new Out(null, null, -1);

    private final HashMap<Integer, Out> buttons = new HashMap<>();
    /** Physical control -> pressed, so repeats and duplicate reports are ignored. */
    private final HashMap<String, Boolean> pressed = new HashMap<>();

    private final InputBridge input;
    private final SharedPreferences prefs;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private float lookX, lookY, fracX, fracY;
    private boolean sprintToggled;
    private boolean ticking;
    private long nextWheel;

    public VotvGamepad(Context ctx, XServer xServer) {
        input = new InputBridge(xServer);
        prefs = PreferenceManager.getDefaultSharedPreferences(ctx);
        HashMap<String, Out> byKey = new HashMap<>();
        Out[] all = allOuts();
        String[] names = {"SpaceBar", "LeftControl", "E", "F", "R", "LeftAlt", "C", "G", "Escape", "Tab", "X",
                "LeftShift", "W", "S", "A", "D", "LeftMouseButton", "RightMouseButton", "MouseScrollUp", "MouseScrollDown"};
        for (int i = 0; i < all.length; i++) byKey.put(names[i], all[i]);
        for (Control c : BUTTONS) buttons.put(c.keycode, byKey.get(c.key));
    }

    public static boolean isEnabled(Context ctx) {
        return PreferenceManager.getDefaultSharedPreferences(ctx).getInt(PREF_ENABLED, 1) == 1;
    }

    private static boolean fromGamepad(int source) {
        return (source & InputDevice.SOURCE_GAMEPAD) == InputDevice.SOURCE_GAMEPAD
                || (source & InputDevice.SOURCE_JOYSTICK) == InputDevice.SOURCE_JOYSTICK;
    }

    // ------------------------------------------------------------------ buttons
    public boolean onKeyEvent(KeyEvent e) {
        if (!fromGamepad(e.getSource())) return false;
        int code = e.getKeyCode();
        if (code == KeyEvent.KEYCODE_BUTTON_THUMBL) {
            if (e.getAction() == KeyEvent.ACTION_DOWN && e.getRepeatCount() == 0) {
                sprintToggled = !sprintToggled;
                set(sprint, "L3", sprintToggled);
            }
            return true;
        }
        Out out = buttons.get(code);
        if (out == null) return false;      // Back, Home, Mode keep their system/launcher meaning
        if (e.getAction() == KeyEvent.ACTION_DOWN) set(out, "k" + code, true);
        else if (e.getAction() == KeyEvent.ACTION_UP) set(out, "k" + code, false);
        return true;
    }

    // ------------------------------------------------------------------ sticks, triggers, hat
    public boolean onMotionEvent(MotionEvent e) {
        if (!fromGamepad(e.getSource()) || e.getAction() != MotionEvent.ACTION_MOVE) return false;
        float lx = e.getAxisValue(MotionEvent.AXIS_X), ly = e.getAxisValue(MotionEvent.AXIS_Y);
        stickKey(fwd, "LU", -ly);
        stickKey(back, "LD", ly);
        stickKey(left, "LL", -lx);
        stickKey(right, "LR", lx);
        // Sprint toggle ends when the stick comes back to rest, like most console shooters.
        if (sprintToggled && Math.hypot(lx, ly) < 0.2) { sprintToggled = false; set(sprint, "L3", false); }

        lookX = e.getAxisValue(MotionEvent.AXIS_Z);
        lookY = e.getAxisValue(MotionEvent.AXIS_RZ);
        if (Math.hypot(lookX, lookY) > LOOK_DEADZONE) startTicking();

        float lt = Math.max(e.getAxisValue(MotionEvent.AXIS_LTRIGGER), e.getAxisValue(MotionEvent.AXIS_BRAKE));
        float rt = Math.max(e.getAxisValue(MotionEvent.AXIS_RTRIGGER), e.getAxisValue(MotionEvent.AXIS_GAS));
        trigger(buttons.get(KeyEvent.KEYCODE_BUTTON_L2), "LT", lt);
        trigger(buttons.get(KeyEvent.KEYCODE_BUTTON_R2), "RT", rt);

        float hx = e.getAxisValue(MotionEvent.AXIS_HAT_X), hy = e.getAxisValue(MotionEvent.AXIS_HAT_Y);
        set(buttons.get(KeyEvent.KEYCODE_DPAD_UP), "HU", hy < -0.5f);
        set(buttons.get(KeyEvent.KEYCODE_DPAD_DOWN), "HD", hy > 0.5f);
        set(buttons.get(KeyEvent.KEYCODE_DPAD_LEFT), "HL", hx < -0.5f);
        set(buttons.get(KeyEvent.KEYCODE_DPAD_RIGHT), "HR", hx > 0.5f);
        return true;
    }

    private void stickKey(Out out, String id, float v) {
        boolean was = Boolean.TRUE.equals(pressed.get(id));
        set(out, id, was ? v > STICK_OFF : v > STICK_ON);
    }

    private void trigger(Out out, String id, float v) {
        boolean was = Boolean.TRUE.equals(pressed.get(id));
        set(out, id, was ? v > TRIGGER_OFF : v > TRIGGER_ON);
    }

    // ------------------------------------------------------------------ output
    private void set(Out out, String id, boolean down) {
        boolean was = Boolean.TRUE.equals(pressed.get(id));
        if (was == down) return;
        pressed.put(id, down);
        out.count += down ? 1 : -1;
        if (down && out.count == 1) emit(out, true);
        else if (!down && out.count == 0) emit(out, false);
        if (out.wheel != 0 && down) startTicking();
    }

    private void emit(Out out, boolean down) {
        if (out.key != null) input.key(out.key, down);
        else if (out.mouse != null) input.button(out.mouse, down);
        else if (down) { input.wheel(out.wheel); nextWheel = System.currentTimeMillis() + WHEEL_REPEAT_MS * 2; }
    }

    private void startTicking() {
        if (ticking) return;
        ticking = true;
        handler.postDelayed(tick, FRAME_MS);
    }

    private final Runnable tick = new Runnable() {
        @Override public void run() {
            boolean busy = false;
            float m = (float) Math.hypot(lookX, lookY);
            if (m > LOOK_DEADZONE) {
                busy = true;
                // Response curve: fine aim near the centre, fast turns at the edge.
                float n = Math.min(1f, (m - LOOK_DEADZONE) / (1f - LOOK_DEADZONE));
                float speed = LOOK_SPEED[Math.max(0, Math.min(2, prefs.getInt(PREF_LOOK, 1)))] * n * n * (FRAME_MS / 16f);
                float invert = prefs.getInt(PREF_INVERT, 0) == 1 ? -1f : 1f;
                fracX += lookX / m * speed;
                fracY += lookY / m * speed * invert;
                int dx = (int) fracX, dy = (int) fracY;
                fracX -= dx; fracY -= dy;
                input.moveBy(dx, dy);
            }
            if (wheelUp.count > 0 || wheelDown.count > 0) {
                busy = true;
                long now = System.currentTimeMillis();
                if (now >= nextWheel) {
                    input.wheel(wheelUp.count > 0 ? 1 : -1);
                    nextWheel = now + WHEEL_REPEAT_MS;
                }
            }
            if (busy) handler.postDelayed(this, FRAME_MS);
            else ticking = false;
        }
    };

    /** Releases everything, e.g. when the game loses focus. */
    public void releaseAll() {
        for (Out o : allOuts()) {
            if (o.count > 0) { o.count = 0; emit(o, false); }
        }
        pressed.clear();
        sprintToggled = false;
        lookX = lookY = 0;
    }

    private Out[] allOuts() {
        return new Out[]{jump, crouch, use, flashlight, drop, equipment, offhand, highlight, pause, inventory, zoom,
                sprint, fwd, back, left, right, lmb, rmb, wheelUp, wheelDown};
    }
}
