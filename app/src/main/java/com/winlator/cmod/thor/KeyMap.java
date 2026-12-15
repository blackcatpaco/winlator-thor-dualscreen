package com.winlator.cmod.thor;

import com.winlator.cmod.xserver.XKeycode;

/** Maps characters to US-layout keys: returns {XKeycode, Boolean shift} or null. */
final class KeyMap {
    private KeyMap() {}

    private static final String UNSHIFTED = "`-=[]\\;',./";
    private static final String SHIFTED   = "~_+{}|:\"<>?";
    private static final XKeycode[] SYMBOL_KEYS = {
            XKeycode.KEY_GRAVE, XKeycode.KEY_MINUS, XKeycode.KEY_EQUAL, XKeycode.KEY_BRACKET_LEFT,
            XKeycode.KEY_BRACKET_RIGHT, XKeycode.KEY_BACKSLASH, XKeycode.KEY_SEMICOLON,
            XKeycode.KEY_APOSTROPHE, XKeycode.KEY_COMMA, XKeycode.KEY_PERIOD, XKeycode.KEY_SLASH };
    private static final String SHIFTED_DIGITS = ")!@#$%^&*(";

    static Object[] forChar(char c) {
        if (c >= 'a' && c <= 'z') return new Object[]{XKeycode.valueOf("KEY_" + Character.toUpperCase(c)), false};
        if (c >= 'A' && c <= 'Z') return new Object[]{XKeycode.valueOf("KEY_" + c), true};
        if (c >= '0' && c <= '9') return new Object[]{XKeycode.valueOf("KEY_" + c), false};
        if (c == ' ') return new Object[]{XKeycode.KEY_SPACE, false};
        if (c == '\n') return new Object[]{XKeycode.KEY_ENTER, false};
        int i = UNSHIFTED.indexOf(c);
        if (i >= 0) return new Object[]{SYMBOL_KEYS[i], false};
        i = SHIFTED.indexOf(c);
        if (i >= 0) return new Object[]{SYMBOL_KEYS[i], true};
        i = SHIFTED_DIGITS.indexOf(c);
        if (i >= 0) return new Object[]{XKeycode.valueOf("KEY_" + i), true};
        return null;
    }
}
