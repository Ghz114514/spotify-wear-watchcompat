package android.view;
public final class MotionEvent {
    public static final int ACTION_SCROLL = 8, AXIS_SCROLL = 26;
    public int action = ACTION_SCROLL, source = InputDevice.SOURCE_ROTARY_ENCODER;
    public final long time;
    public final float axis;
    public MotionEvent(long t, float a) { time = t; axis = a; }
    public int getActionMasked() { return action; }
    public boolean isFromSource(int s) { return (source & s) == s; }
    public float getAxisValue(int a) { return a == AXIS_SCROLL ? axis : 0; }
    public long getEventTime() { return time; }
}
