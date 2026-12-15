package com.winlator.cmod.thor;

import com.winlator.cmod.winhandler.MouseEventFlags;
import com.winlator.cmod.winhandler.WinHandler;
import com.winlator.cmod.xserver.Pointer;
import com.winlator.cmod.xserver.XKeycode;
import com.winlator.cmod.xserver.XServer;

/** Sends mouse and keyboard input to the game the same way the main touchpad does. */
public class InputBridge {
    private final XServer xServer;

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
