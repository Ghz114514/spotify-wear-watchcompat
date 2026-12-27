package android.view.accessibility;

import android.graphics.Rect;
import android.view.View;
import java.util.ArrayList;
import java.util.List;

public final class AccessibilityNodeInfo {
    public static final class AccessibilityAction {
        private final int id;
        private AccessibilityAction(int value) { id = value; }
        public int getId() { return id; }
        public static final AccessibilityAction ACTION_PAGE_DOWN = new AccessibilityAction(1),
                ACTION_PAGE_UP = new AccessibilityAction(2), ACTION_SCROLL_DOWN = new AccessibilityAction(3),
                ACTION_SCROLL_UP = new AccessibilityAction(4), ACTION_SCROLL_FORWARD = new AccessibilityAction(5),
                ACTION_SCROLL_BACKWARD = new AccessibilityAction(6);
    }
    public final List<AccessibilityNodeInfo> children = new ArrayList<>();
    public final List<AccessibilityAction> actions = new ArrayList<>();
    public final List<Integer> performed = new ArrayList<>();
    public boolean scroll, click, live = true, querying;
    public int x = 240, y = 240, w = 480, h = 480, refreshes, childReads;
    public String description, type = "android.view.View";
    public AccessibilityNodeInfo child() {
        AccessibilityNodeInfo node = new AccessibilityNodeInfo();
        children.add(node);
        return node;
    }
    public boolean refresh() { refreshes++; return live; }
    public void setQueryFromAppProcessEnabled(View root, boolean enable) { querying = enable; }
    public void getBoundsInScreen(Rect out) { out.x = x; out.y = y; out.w = w; out.h = h; }
    public boolean isScrollable() { return scroll; }
    public boolean isClickable() { return click; }
    public String getClassName() { return type; }
    public String getContentDescription() { return description; }
    public int getChildCount() { return children.size(); }
    public AccessibilityNodeInfo getChild(int i, int flags) { childReads++; return children.get(i); }
    public List<AccessibilityAction> getActionList() { return actions; }
    public boolean performAction(int id) { performed.add(id); return true; }
}
