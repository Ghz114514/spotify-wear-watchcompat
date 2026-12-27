package com.google.wear.input;

import android.view.HapticFeedbackConstants;

// Same three platform values as v5. The app controls when haptics are performed.
public final class WearHapticFeedbackConstants {
    private WearHapticFeedbackConstants() {}
    public static int getScrollTick() { return HapticFeedbackConstants.CLOCK_TICK; }
    public static int getScrollItemFocus() { return HapticFeedbackConstants.CLOCK_TICK; }
    public static int getScrollLimit() { return HapticFeedbackConstants.LONG_PRESS; }
}
