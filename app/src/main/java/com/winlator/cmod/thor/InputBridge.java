package com.winlator.cmod.thor;

import com.winlator.cmod.winhandler.MouseEventFlags;
import com.winlator.cmod.winhandler.WinHandler;
import com.winlator.cmod.xserver.Pointer;
import com.winlator.cmod.xserver.XKeycode;
import com.winlator.cmod.xserver.XServer;

/**
 * Sends mouse and keyboard input to the game the same way the main touchpad does.
 * Held keys and mouse buttons are reference counted across every bridge (bottom panel and
 * gamepad share one X server), so one source letting go of E doesn't release it for the other.
 */
public class InputBridge {
    private final XServer xServer;
    /** How many bridges currently hold each key or button. */
    private static final java.util.Map<Object, Integer> holders = new java.util.HashMap<>();
    /** What this bridge holds. A set, so a repeated press or release from one source is harmless. */
    private final java.util.Set<Object> mine = new java.util.HashSet<>();

    /** True when this press/release should reach the X server: first holder down, last holder up. */
    private boolean edge(Object id, boolean down) {
        synchronized (holders) {
            int n = holders.containsKey(id) ? holders.get(id) : 0;
            if (down) {
                if (!mine.add(id)) return true;          // same source pressing again: resend, as before
                holders.put(id, n + 1);
                return n == 0;
            }
            if (!mine.remove(id)) return n == 0;        // not ours: only pass through if nobody holds it
            if (n <= 1) { holders.remove(id); return true; }
            holders.put(id, n - 1);
            return false;
        }
    }

    public InputBridge(XServer xServer) {
        this.xServer = xServer;
    }

    private WinHandler relativeHandler() {
        if (xServer.isRelativeMouseMovement()) return xServer.getWinHandler();
        return null;
    }

    public void moveBy(int dx, int dy) {
        if (dx == 0 && dy == 0) return;
        WinHandler wh = relativeHandler();
        if (wh != null) wh.mouseEvent(MouseEventFlags.MOVE, dx, dy, 0);
        else xServer.injectPointerMoveDelta(dx, dy);
    }

    public void button(Pointer.Button button, boolean down) {
        if (!edge(button, down)) return;
        WinHandler wh = relativeHandler();
        if (wh != null) {
            int flag;
            switch (button) {
                case BUTTON_RIGHT: flag = down ? MouseEventFlags.RIGHTDOWN : MouseEventFlags.RIGHTUP; break;
                case BUTTON_MIDDLE: flag = down ? MouseEventFlags.MIDDLEDOWN : MouseEventFlags.MIDDLEUP; break;
                default: flag = down ? MouseEventFlags.LEFTDOWN : MouseEventFlags.LEFTUP; break;
            }
            wh.mouseEvent(flag, 0, 0, 0);
            return;
        }
        if (down) xServer.injectPointerButtonPress(button);
        else xServer.injectPointerButtonRelease(button);
    }

    public void click(Pointer.Button button) {
        button(button, true);
        button(button, false);
    }

    /** Positive = scroll up. */
    public void wheel(int notches) {
        if (notches == 0) return;
        WinHandler wh = relativeHandler();
        if (wh != null) {
            wh.mouseEvent(MouseEventFlags.WHEEL, 0, 0, notches * 120);
            return;
        }
        Pointer.Button b = notches > 0 ? Pointer.Button.BUTTON_SCROLL_UP : Pointer.Button.BUTTON_SCROLL_DOWN;
        for (int i = 0; i < Math.abs(notches); i++) {
            xServer.injectPointerButtonPress(b);
            xServer.injectPointerButtonRelease(b);
        }
    }

    public void key(XKeycode key, boolean down) {
        if (!edge(key, down)) return;
        if (down) xServer.injectKeyPress(key);
        else xServer.injectKeyRelease(key);
    }

    public void tapKey(XKeycode key) {
        key(key, true);
        key(key, false);
    }

    /** Types text as key presses. Covers letters, digits, space and common US-layout symbols. */
    public void typeText(String text) {
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            Object[] k = KeyMap.forChar(c);
            if (k == null) continue;
            boolean shift = (Boolean) k[1];
            if (shift) key(XKeycode.KEY_SHIFT_L, true);
            tapKey((XKeycode) k[0]);
            if (shift) key(XKeycode.KEY_SHIFT_L, false);
        }
    }
}
