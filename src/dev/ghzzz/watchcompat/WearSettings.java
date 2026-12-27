package dev.ghzzz.watchcompat;

import android.content.ContentResolver;
import android.provider.Settings;
import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;
import java.util.concurrent.atomic.AtomicBoolean;

/** Keep the caller's own fallback when Android 15 denies an optional Wear setting. */
final class WearSettings extends XC_MethodHook {
    private final String key;
    private final String status;
    private final AtomicBoolean reported = new AtomicBoolean();

    private WearSettings(String key, String status) {
        this.key = key;
        this.status = status;
    }

    static void installPairedDevice() throws NoSuchMethodException {
        XposedBridge.hookMethod(Settings.Global.class.getMethod("getInt",
                ContentResolver.class, String.class, int.class),
                new WearSettings("paired_device_os_type", "paired-os=caller-default"));
        Entry.log("paired-os=ready");
    }

    static void installTileHost() throws NoSuchMethodException {
        XposedBridge.hookMethod(Settings.Global.class.getMethod("getString",
                ContentResolver.class, String.class),
                new WearSettings("clockwork_sysui_package", "tile-host=absent"));
        Entry.log("tile-host=ready");
    }

    @Override protected void afterHookedMethod(MethodHookParam param) {
        if (key.equals(param.args[1]) && param.getThrowable() instanceof SecurityException) {
            param.setResult(param.args.length == 3 ? param.args[2] : null);
            if (reported.compareAndSet(false, true)) Entry.log(status);
        }
    }
}
