package android.os;

import java.util.ArrayDeque;

public class Handler {
    private static final ArrayDeque<Runnable> queue = new ArrayDeque<>();
    public Handler(Looper looper) {
        if (looper != Looper.getMainLooper()) throw new AssertionError("wrong looper");
    }
    public boolean post(Runnable task) { return queue.add(task); }
    public static void drain() { while (!queue.isEmpty()) queue.remove().run(); }
}
