import android.os.SystemClock;
import android.view.InputDevice;
import android.view.InputEvent;
import android.view.MotionEvent;
import java.io.BufferedReader;
import java.io.FileReader;
import java.lang.reflect.Method;

/** Short-lived adb shell test. No APK, input service, background loop or global setting. */
public final class RotaryTrain {
    private static String sample(int pid) throws Exception {
        try (BufferedReader r = new BufferedReader(new FileReader("/proc/"+pid+"/task/"+pid+"/schedstat"))) {
            return SystemClock.uptimeMillis()+" "+r.readLine();
        }
    }
    public static void main(String[] args) throws Exception {
        int uid = Integer.parseInt(args[0]), pid = Integer.parseInt(args[1]);
        int count = Integer.parseInt(args[2]), interval = Integer.parseInt(args[3]);
        float axis = Float.parseFloat(args[4]);
        if (uid < 10000 || pid < 1 || count < 1 || count > 100 || interval < 10 || interval > 100
                || Math.abs(axis) > 2 || !Float.isFinite(axis)) throw new IllegalArgumentException();
        try (BufferedReader r = new BufferedReader(new FileReader("/proc/"+pid+"/cmdline"))) {
            if (!"com.spotify.music".equals(r.readLine().split("\u0000",2)[0])) throw new IllegalArgumentException();
        }
        Class<?> api = Class.forName("android.hardware.input.InputManagerGlobal");
        Object client = api.getMethod("getInstance").invoke(null);
        Method send = api.getMethod("injectInputEvent",InputEvent.class,int.class,int.class);
        int device = 0;
        for (int id : InputDevice.getDeviceIds()) {
            InputDevice d = InputDevice.getDevice(id);
            if (d != null && d.supportsSource(InputDevice.SOURCE_ROTARY_ENCODER)) { device=id; break; }
        }
        MotionEvent.PointerCoords coords = new MotionEvent.PointerCoords();
        coords.setAxisValue(MotionEvent.AXIS_SCROLL,axis);
        MotionEvent.PointerProperties props = new MotionEvent.PointerProperties();
        props.id=0;
        MotionEvent.PointerCoords[] c = {coords};
        MotionEvent.PointerProperties[] p = {props};
        System.out.println("DEVICE " + device);
        SystemClock.sleep(200);
        System.out.println("BEGIN " + sample(pid));
        long start = SystemClock.uptimeMillis(), late = 0, wait = 0;
        for (int i=0; i<count; ++i) {
            long due = start + i*interval;
            long delay = due-SystemClock.uptimeMillis();
            if (delay>0) SystemClock.sleep(delay);
            long t = SystemClock.uptimeMillis();
            late = Math.max(late,t-due);
            MotionEvent e = MotionEvent.obtain(t,t,MotionEvent.ACTION_SCROLL,1,p,c,0,0,1,1,device,0,
                    InputDevice.SOURCE_ROTARY_ENCODER,0);
            // WAIT_FOR_RESULT on each tick. WAIT_FOR_FINISHED on the last dispatch
            // measures how long the receiver takes to drain the input queue.
            try {
                if (!(Boolean)send.invoke(client,e,i==count-1?2:1,uid)) throw new IllegalStateException("unexpected target");
            } finally { e.recycle(); }
            if (i==count-1) wait = SystemClock.uptimeMillis()-t;
        }
        System.out.println("DRAIN " + sample(pid));
        System.out.println("TRAIN count="+count+" interval="+interval+" axis="+axis+" maxLate="+late+" wait="+wait);
        SystemClock.sleep(640);
        System.out.println("END " + sample(pid));
    }
}
