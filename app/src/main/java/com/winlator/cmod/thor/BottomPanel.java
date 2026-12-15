package com.winlator.cmod.thor;

import android.content.Context;
import android.view.View;

import com.winlator.cmod.xserver.XServer;

/**
 * A panel shown on the AYN Thor's bottom screen (or any secondary display).
 * Implement this to add a new panel layout; BottomScreenController hosts it.
 * The bottom screen is 1240x1080 (about 8:7), so lay panels out for that shape.
 */
public interface BottomPanel {
    View createView(Context context, XServer xServer);

    /** Called when the panel is removed, e.g. the game closes or the display goes away. */
    default void onDetach() {}

    /**
     * The bottom screen was switched off, or the game went to the background. A panel should
     * stop polling and animating while hidden so the Thor's cores and battery go to the game.
     */
    default void setVisible(boolean visible) {}

    /** Gives the panel a way to close the game (and return to the launcher). */
    default void setQuitAction(Runnable quit) {}
}
