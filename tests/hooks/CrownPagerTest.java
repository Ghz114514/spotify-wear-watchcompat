package dev.ghzzz.watchcompat;

import android.app.Activity;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;
import android.view.accessibility.AccessibilityNodeInfo;
import static android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction.*;
import de.robv.android.xposed.XposedBridge;

/** Run the actual Xposed callback against small, mutable player and list trees. */
public final class CrownPagerTest {
    private final Activity app = new Activity();
    private boolean enabled = true;
    private final CrownPager hook = new CrownPager(Activity.class, (key, fallback) -> enabled);
    private AccessibilityNodeInfo pager, list;

    private static void check(boolean value, String message) {
        if (!value) throw new AssertionError(message);
        System.out.println("PASS " + message);
    }

    private void createPage() {
        app.root.info = new AccessibilityNodeInfo();
        pager = app.root.info.child();
        pager.scroll = true;
        pager.actions.add(ACTION_PAGE_UP);
        pager.actions.add(ACTION_PAGE_DOWN);
    }
    private void home(boolean top) {
        createPage();
        list = pager.child();
        list.scroll = true;
        list.actions.add(ACTION_SCROLL_DOWN);
        if (!top) list.actions.add(ACTION_SCROLL_UP);
        for (String name : new String[]{"home_button_label_search", "home_button_label_library"}) {
            AccessibilityNodeInfo item = list.child();
            item.description = Integer.toString(name.hashCode());
            item.y = 80;
        }
    }
    private void player(boolean immersive) {
        createPage();
        pager.child().click = true;
        if (immersive) {
            for (int i = 0; i < 2; i++) {
                AccessibilityNodeInfo label = pager.child();
                label.type = "android.widget.TextView";
                label.y = 350;
            }
        } else {
            for (int x : new int[]{80, 400, 120, 360}) {
                AccessibilityNodeInfo button = pager.child();
                button.click = true;
                button.x = x;
            }
        }
    }
    private void tick(float axis, boolean consumed) {
        dispatch(new MotionEvent(SystemClock.now += 20, axis), consumed);
    }
    private void dispatch(MotionEvent e, boolean consumed) {
        int before = app.originalCalls;
        boolean result = (Boolean) XposedBridge.invoke(app, e);
        if (result != consumed || app.originalCalls != before + (consumed ? 0 : 1)
                || (!consumed && app.lastEvent != e) || app.root.info.querying)
            throw new AssertionError("Unexpected input ownership or query left enabled");
    }
    private void run() throws Exception {
        XposedBridge.hookMethod(Activity.class.getMethod("dispatchGenericMotionEvent", MotionEvent.class), hook);
        home(false);
        enabled = false;
        tick(-1, false);
        enabled = true;
        MotionEvent other = new MotionEvent(SystemClock.now, 1);
        other.source = 0;
        dispatch(other, false);
        tick(0, false);
        tick(Float.NaN, false);
        check(app.root.scans == 0, "disabled, non-rotary, zero and invalid input skip tree inspection");

        for (int i = 0; i < 48; ++i) tick(-0.25f, false);
        check(app.root.scans == 1 && app.root.lookups == 6 && list.refreshes == 0
                && pager.performed.isEmpty(), "48 native down events, one tree scan, no synthetic scroll");
        for (int i = 0; i < 48; ++i) tick(0.25f, false);
        check(app.root.scans == 1 && list.refreshes == 48 && app.originalCalls == 100
                && pager.performed.isEmpty(), "reverse in same turn, 48 single-node probes, all events unchanged");
        list.actions.remove(ACTION_SCROLL_UP);
        tick(0.25f, true);
        check(app.root.scans == 2 && pager.performed.isEmpty(), "confirm Home top before accumulating a partial turn");
        tick(0.25f, true);
        for (int i = 0; i < 15; ++i) tick(1, true);
        check(pager.performed.size() == 1 && pager.performed.get(0) == ACTION_PAGE_UP.getId()
                && app.root.scans == 3, "Home returns once, no repeated action during settling");
        SystemClock.now += 430;
        player(false);
        tick(1, true);
        check(pager.performed.size() == 1 && pager.performed.get(0) == ACTION_PAGE_UP.getId(),
                "ordinary player to immersive");
        SystemClock.now += 430;
        player(true);
        tick(-1, true);
        check(pager.performed.size() == 1 && pager.performed.get(0) == ACTION_PAGE_DOWN.getId(),
                "immersive to ordinary player");
        SystemClock.now += 430;
        player(false);
        tick(-1, true);
        check(pager.performed.size() == 1 && pager.performed.get(0) == ACTION_PAGE_DOWN.getId(),
                "ordinary player to Home");

        hook.reset();
        home(true);
        tick(-1, false);
        list.children.remove(0);
        tick(1, false);
        tick(1, false);
        check(pager.performed.isEmpty(), "a different list at its top cannot leave via Home");
        SystemClock.now += 230;
        home(false);
        tick(-1, false);
        list.live = false;
        home(true);
        tick(1, true);
        check(pager.performed.size() == 1, "stale node forces fresh classification on the same tick");
        hook.reset();
        home(false);
        tick(1, false);
        app.root = new View();
        player(false);
        tick(-1, true);
        check(pager.performed.size() == 1, "new window cannot reuse old list");

        hook.reset();
        createPage();
        pager.child().click = true;
        for (int i = 0; i < 8; i++) tick(1, false);
        check(pager.performed.isEmpty(), "volume controls stay native");
        player(false);
        hook.reset();
        tick(0.3f, true);
        hook.reset();
        tick(0.3f, true);
        check(pager.performed.isEmpty(), "navigation clears cached list and partial turns");
        app.focus = false;
        tick(1, false);
        app.focus = true;
        tick(0.3f, true);
        check(pager.performed.isEmpty(), "window focus loss clears pending turn");
        home(false);
        tick(-1, false);
        enabled = false;
        player(false);
        tick(-1, false);
        enabled = true;
        tick(-1, true);
        check(pager.performed.size() == 1, "switch off and back on restores immediate paging");
        hook.reset();
        home(false);
        tick(-1, false);
        SystemClock.now += 230;
        player(false);
        tick(-1, true);
        check(pager.performed.size() == 1, "pause between turns expires native decision");
    }
    public static void main(String[] args) throws Exception { new CrownPagerTest().run(); }
}
