package dev.ghzzz.watchcompat;

import android.app.Activity;
import android.content.SharedPreferences;
import android.graphics.Rect;
import android.os.SystemClock;
import android.view.InputDevice;
import android.view.MotionEvent;
import android.view.View;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction;
import de.robv.android.xposed.XC_MethodHook;
import java.lang.ref.WeakReference;
import java.util.List;

/** Only use the current Spotify window, synchronously, on a real rotary scroll. */
final class CrownPager extends XC_MethodHook {
    private final Class<?> main;
    private final SharedPreferences prefs;
    private final CrownGesture gesture = new CrownGesture();
    private WeakReference<View> nativeRoot;
    private AccessibilityNodeInfo nestedList;
    private long lastNativeEvent;
    private boolean reported, loggedHome;
    CrownPager(Class<?> main, SharedPreferences prefs) {
        this.main = main;
        this.prefs = prefs;
    }

    void reset() {
        nativeRoot = null;
        nestedList = null;
        gesture.reset();
    }

    // A cached result may only pass input through. Never turn a page from a
    // cached node. Re-read the full hierarchy for every possible Home exit.
    private boolean stillNative(View root, float axis, long time) {
        if (nativeRoot == null || nativeRoot.get() != root || time < lastNativeEvent
                || time - lastNativeEvent > CrownGesture.TURN_GAP_MS) return false;
        lastNativeEvent = time;
        if (axis < 0 || nestedList == null) return true;
        return nestedList.refresh() && nestedList.isScrollable() && Page.canGoBack(nestedList);
    }

    @Override protected void beforeHookedMethod(MethodHookParam p) {
        if (!main.isInstance(p.thisObject) || !(p.args[0] instanceof MotionEvent)) return;
        MotionEvent event = (MotionEvent) p.args[0];
        if (event.getActionMasked() != MotionEvent.ACTION_SCROLL
                || !event.isFromSource(InputDevice.SOURCE_ROTARY_ENCODER)) return;
        if (!prefs.getBoolean(CrownMenu.PREF, false)) { reset(); return; }
        float axis = event.getAxisValue(MotionEvent.AXIS_SCROLL);
        if (!Float.isFinite(axis) || axis == 0) return;
        Activity activity = (Activity) p.thisObject;
        if (!activity.hasWindowFocus() || activity.isFinishing() || activity.isDestroyed()) { reset(); return; }
        long now = SystemClock.uptimeMillis();
        if (gesture.busy(now)) { p.setResult(true); return; }
        try {
            View root = activity.findViewById(android.R.id.content);
            if (root == null || !root.isAttachedToWindow() || !root.isShown()
                    || root.getWidth() <= 0 || root.getHeight() <= 0) { reset(); return; }
            long time = event.getEventTime();
            if (stillNative(root, axis, time)) return;
            nativeRoot = null;
            nestedList = null;
            Page page = new Page(root, axis);
            boolean home = page.returnHome(axis);
            if (!page.player() && !home) {
                gesture.reset();
                if (page.pager != null) {
                    nativeRoot = new WeakReference<>(root);
                    lastNativeEvent = time;
                    // A verified non-Home top stays native until the next turn.
                    if (page.list != null && (axis < 0 || page.canGoBack))
                        nestedList = page.list;
                }
                return;
            }
            if (home && !loggedHome) {
                Entry.log("crown-home=top");
                loggedHome = true;
            }
            p.setResult(true);
            int step = gesture.turn(axis, now);
            if (step == 0) return;
            if (!home && page.immersive() && step < 0) return;
            if (!page.scroll(step > 0)) {
                if (!reported) Entry.log("crown-page=missing-action " + page.summary());
                reported = true;
                return;
            }
        } catch (RuntimeException | LinkageError failure) {
            reset();
            if (!reported) Entry.problem("crown-page", failure);
            reported = true;
        }
    }

    private static final class Page {
        final int width, height;
        final Rect bounds = new Rect();
        final String devices, queue, play, pause, search, library;
        final boolean towardsPlayer;
        int nodes, scrolls, clicks, texts;
        boolean center, left, right, deviceButton, queueButton, playerButton, bottomText;
        boolean searchButton, libraryButton, canGoBack, canGoForward, skipList;
        AccessibilityNodeInfo pager, list;

        Page(View root, float axis) {
            width = root.getWidth();
            height = root.getHeight();
            towardsPlayer = axis > 0;
            devices = label(root, "content_description_devices_button");
            queue = label(root, "content_description_queue_button");
            play = label(root, "content_description_button_play");
            pause = label(root, "content_description_button_pause");
            search = label(root, "home_button_label_search");
            library = label(root, "home_button_label_library");
            AccessibilityNodeInfo info = root.createAccessibilityNodeInfo();
            info.setQueryFromAppProcessEnabled(root, true);
            try { inspect(info, 0); }
            finally { info.setQueryFromAppProcessEnabled(root, false); }
        }

        private String label(View v, String name) {
            int id = v.getResources().getIdentifier(name,"string",Entry.PACKAGE);
            return id == 0 ? "" : v.getResources().getString(id);
        }

        private boolean matches(CharSequence value, String label) {
            return value != null && !label.isEmpty() && label.contentEquals(value);
        }

        static boolean canGoBack(AccessibilityNodeInfo node) {
            List<AccessibilityAction> actions = node.getActionList();
            return actions.contains(AccessibilityAction.ACTION_SCROLL_BACKWARD)
                    || actions.contains(AccessibilityAction.ACTION_SCROLL_UP);
        }

        private void inspect(AccessibilityNodeInfo node, int depth) {
            if (depth > 24 || nodes++ >= 84) return;
            node.getBoundsInScreen(bounds);
            if (node.isScrollable()) {
                scrolls++;
                if (bounds.width() >= width*8/10 && bounds.height() >= height*8/10) {
                    if (pager == null) pager = node;
                    else {
                        list = node;
                        List<AccessibilityAction> actions = node.getActionList();
                        canGoBack = canGoBack(node);
                        canGoForward = actions.contains(AccessibilityAction.ACTION_SCROLL_FORWARD)
                                || actions.contains(AccessibilityAction.ACTION_SCROLL_DOWN);
                        if (!towardsPlayer || canGoBack || !canGoForward) {
                            skipList = true;
                            return;
                        }
                    }
                }
            }
            int x = bounds.centerX()*100 / width, y = bounds.centerY()*100 / height;
            if (node.isClickable()) {
                clicks++;
                if (y > 39 && y < 61) {
                    if (x > 38 && x < 62) center = true;
                    else if (x <= 32) left = true;
                    else if (x >= 68) right = true;
                }
            }
            CharSequence description = node.getContentDescription();
            if (list != null && y < 40) {
                searchButton |= matches(description, search);
                libraryButton |= matches(description, library);
            }
            deviceButton |= matches(description, devices);
            queueButton |= matches(description, queue);
            playerButton |= matches(description, play) || matches(description, pause);
            if ("android.widget.TextView".contentEquals(String.valueOf(node.getClassName()))) {
                texts++;
                if (y > 60) bottomText = true;
            }
            for (int i=0; i<node.getChildCount() && nodes<84 && !skipList; i++) {
                AccessibilityNodeInfo child = node.getChild(i,0);
                if (child != null) inspect(child,depth+1);
            }
        }

        boolean returnHome(float axis) {
            return CrownGesture.returnToPlayer(axis, scrolls == 2 && pager != null && list != null,
                    searchButton, libraryButton, canGoBack, canGoForward);
        }

        String summary() {
            return "nodes=" + nodes + " scrolls=" + scrolls + " clicks=" + clicks
                    + " center=" + center + " media=" + playerButton + " text=" + texts
                    + " actions=" + (pager == null ? 0 : pager.getActionList().size());
        }

        boolean immersive() {
            return center && clicks == 1 && bottomText && (playerButton || texts >= 2);
        }
        boolean player() {
            return pager != null && scrolls == 1 && (immersive() ||
                    (center && ((deviceButton && queueButton) || (left && right && clicks >= 5))));
        }
        boolean scroll(boolean forward) {
            List<AccessibilityAction> actions = pager.getActionList();
            AccessibilityAction page = forward ? AccessibilityAction.ACTION_PAGE_DOWN : AccessibilityAction.ACTION_PAGE_UP;
            AccessibilityAction direction = forward ? AccessibilityAction.ACTION_SCROLL_DOWN : AccessibilityAction.ACTION_SCROLL_UP;
            AccessibilityAction step = forward ? AccessibilityAction.ACTION_SCROLL_FORWARD : AccessibilityAction.ACTION_SCROLL_BACKWARD;
            for (AccessibilityAction a : new AccessibilityAction[]{page,direction,step}) {
                if (actions.contains(a) && pager.performAction(a.getId())) return true;
            }
            return false;
        }
    }
}
