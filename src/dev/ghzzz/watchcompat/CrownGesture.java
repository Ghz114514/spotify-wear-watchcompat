package dev.ghzzz.watchcompat;

/** One page per deliberate turn. Discard trailing ticks while the pager settles. */
final class CrownGesture {
    static final int TURN_GAP_MS = 220;
    private long readyAt, last;
    private float sum;
    // A list inside the player pager owns every tick except a backwards turn
    // at the very top of Home. A forward turn must still scroll its contents.
    static boolean returnToPlayer(float axis, boolean nested, boolean search, boolean library,
                                  boolean canGoBack, boolean canGoForward) {
        return axis > 0 && nested && search && library && !canGoBack && canGoForward;
    }
    boolean busy(long now) { return now < readyAt; }
    void reset() {
        last = readyAt = 0;
        sum = 0;
    }
    int turn(float axis, long now) {
        if (busy(now) || !Float.isFinite(axis) || axis == 0) return 0;
        if (now - last > TURN_GAP_MS || axis*sum < 0) sum = 0;
        last = now;
        sum += axis;
        if (Math.abs(sum) < 0.45f) return 0;
        sum = 0;
        readyAt = now + 420;
        return axis < 0 ? 1 : -1;
    }
}
