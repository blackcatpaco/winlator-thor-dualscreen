package com.winlator.cmod.thor;

import android.content.Context;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.winlator.cmod.xserver.XKeycode;

/**
 * On-screen keyboard. Wine gets no Android keyboard, so this is how you type in the
 * game's console and email, and in the panel's own notepad.
 */
class VotvKeyboard extends LinearLayout {
    interface Sink {
        void text(String s);
        void backspace();
        void enter();
        void close();
    }

    private static final String[] ROWS = {"1234567890-=", "qwertyuiop[]", "asdfghjkl;'", "zxcvbnm,./"};
    private final VotvTheme theme;
    private final Sink sink;
    private boolean shift;
    private final java.util.List<TextView> letterKeys = new java.util.ArrayList<>();

    /** A sink that types straight into the game. */
    static Sink gameSink(InputBridge input, Runnable close) {
        return new Sink() {
            public void text(String s) { input.typeText(s); }
            public void backspace() { input.tapKey(XKeycode.KEY_BKSP); }
            public void enter() { input.tapKey(XKeycode.KEY_ENTER); }
            public void close() { close.run(); }
        };
    }

    VotvKeyboard(Context ctx, VotvTheme theme, String title, Sink sink) {
        super(ctx);
        this.theme = theme;
        this.sink = sink;
        setOrientation(VERTICAL);
        setBackground(theme.panel());
        int g = theme.px(8);
        setPadding(theme.px(20), theme.px(18), theme.px(20), theme.px(20));

        LinearLayout head = new LinearLayout(ctx);
        head.addView(theme.tape(title));
        addView(head, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));

        for (int r = 0; r < ROWS.length; r++) {
            LinearLayout row = new LinearLayout(ctx);
            row.setPadding(theme.px(r * 22), 0, theme.px(r * 22), 0);
            for (char c : ROWS[r].toCharArray()) {
                TextView k = theme.button(String.valueOf(c), 34);
                k.setTag(c);
                k.setOnClickListener(v -> {
                    char ch = (char) v.getTag();
                    if (shift) ch = shifted(ch);
                    sink.text(String.valueOf(ch));
                    if (shift) setShift(false);
                });
                letterKeys.add(k);
                row.addView(k, cell(1, g));
            }
            addView(row, new LayoutParams(LayoutParams.MATCH_PARENT, 0, 1));
        }
        LinearLayout bottom = new LinearLayout(ctx);
        TextView sh = theme.button("SHIFT", 24);
        sh.setOnClickListener(v -> setShift(!shift));
        bottom.addView(sh, cell(1.4f, g));
        TextView sp = theme.button("SPACE", 24);
        sp.setOnClickListener(v -> sink.text(" "));
        bottom.addView(sp, cell(4, g));
        TextView bk = theme.button("BKSP", 24);
        bk.setOnClickListener(v -> sink.backspace());
        bottom.addView(bk, cell(1.4f, g));
        TextView en = theme.button("ENTER", 24);
        en.setOnClickListener(v -> sink.enter());
        bottom.addView(en, cell(1.6f, g));
        TextView cl = theme.button("CLOSE", 24);
        cl.setOnClickListener(v -> sink.close());
        bottom.addView(cl, cell(1.4f, g));
        addView(bottom, new LayoutParams(LayoutParams.MATCH_PARENT, 0, 1));
    }

    private LayoutParams cell(float w, int g) {
        LayoutParams lp = new LayoutParams(0, LayoutParams.MATCH_PARENT, w);
        lp.setMargins(g / 2, g / 2, g / 2, g / 2);
        return lp;
    }

    private void setShift(boolean on) {
        shift = on;
        for (TextView k : letterKeys) {
            char c = (char) k.getTag();
            k.setText(String.valueOf(on ? shifted(c) : c));
        }
    }

    private static char shifted(char c) {
        if (c >= 'a' && c <= 'z') return Character.toUpperCase(c);
        String from = "1234567890-=[];',./", to = "!@#$%^&*()_+{}:\"<>?";
        int i = from.indexOf(c);
        return i >= 0 ? to.charAt(i) : c;
    }
}
