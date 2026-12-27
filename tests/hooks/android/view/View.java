package android.view;
import android.view.accessibility.AccessibilityNodeInfo;
public final class View {
    public AccessibilityNodeInfo info = new AccessibilityNodeInfo();
    public int scans, lookups;
    public boolean shown = true, attached = true;
    public boolean isAttachedToWindow() { return attached; }
    public boolean isShown() { return shown; }
    public int getWidth() { return 480; }
    public int getHeight() { return 480; }
    public View getResources() { return this; }
    public int getIdentifier(String name, String type, String pkg) {
        lookups++;
        return name.hashCode();
    }
    public String getString(int id) { return Integer.toString(id); }
    public AccessibilityNodeInfo createAccessibilityNodeInfo() { scans++; return info; }
}
