package android.widget;

public class Toast {
    public static final int LENGTH_LONG = 1;
    public static int shown;
    public static Toast makeText(android.content.Context context, CharSequence text, int duration) {
        if (context == null || text.length() == 0) throw new AssertionError("no guidance");
        return new Toast();
    }
    public void show() { shown++; }
}
