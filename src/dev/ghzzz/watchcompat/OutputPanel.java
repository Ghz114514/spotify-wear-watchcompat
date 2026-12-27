package dev.ghzzz.watchcompat;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;
import java.lang.reflect.Method;

final class OutputPanel extends XC_MethodHook {
    private static final String MEDIA_OUTPUT = "com.android.settings.panel.action.MEDIA_OUTPUT";
    private static final String EXTRA_PACKAGE = "com.android.settings.panel.extra.PACKAGE_NAME";
    private static final String AUDIO_FILTER = "android.bluetooth.devicepicker.extra.FILTER_TYPE";

    static void install(Class<?> mainActivity) throws ReflectiveOperationException {
        // Use the Wear activity's override (usually inherited from ComponentActivity).
        Method launch = mainActivity.getMethod("startActivityForResult", Intent.class, int.class, Bundle.class);
        if (launch.getDeclaringClass() == Activity.class) {
            Entry.log("output=skip: no app override");
            return;
        }
        Method callback = mainActivity.getMethod("onActivityResult", int.class, int.class, Intent.class);
        XposedBridge.hookMethod(launch, new OutputPanel(mainActivity, callback));
        Entry.log("output=ready");
    }

    private final Class<?> mainActivity;
    private final Method callback;
    private OutputPanel(Class<?> mainActivity, Method callback) {
        this.mainActivity = mainActivity;
        this.callback = callback;
    }

    static boolean matches(Intent request) {
        if (request == null) return false;
        if (MEDIA_OUTPUT.equals(request.getAction())) {
            return Entry.PACKAGE.equals(request.getStringExtra(EXTRA_PACKAGE));
        }
        return Settings.ACTION_BLUETOOTH_SETTINGS.equals(request.getAction())
                && request.getBooleanExtra("EXTRA_CONNECTION_ONLY", false)
                && request.hasExtra("EXTRA_CLOSE_ON_CONNECT")
                && request.getIntExtra(AUDIO_FILTER, -1) == 1;
    }

    @Override protected void afterHookedMethod(MethodHookParam param) {
        Throwable error = param.getThrowable();
        if (!(error instanceof ActivityNotFoundException || error instanceof SecurityException)
                || !mainActivity.isInstance(param.thisObject)) return;
        Intent original = (Intent) param.args[0];
        if (!matches(original)) return;
        Activity activity = (Activity) param.thisObject;
        int code = (Integer) param.args[1];
        // Plain system actions carry no original extras, so retries cannot match this hook.
        if (launch(activity, Settings.ACTION_BLUETOOTH_SETTINGS, code)
                || launch(activity, Settings.ACTION_SETTINGS, code)) {
            param.setResult(null);
            Entry.log("output=fallback");
            return;
        }
        if (code >= 0 && !activity.isFinishing() && !activity.isDestroyed()) {
            new Handler(Looper.getMainLooper()).post(() -> {
                if (activity.isFinishing() || activity.isDestroyed()) return;
                try {
                    callback.invoke(activity, code, Activity.RESULT_CANCELED, null);
                } catch (ReflectiveOperationException e) {
                    Entry.problem("output-result", e);
                }
            });
        }
        param.setResult(null);
        Entry.log("output=cancelled");
    }

    @SuppressWarnings("deprecation")
    private static boolean launch(Activity activity, String action, int code) {
        try {
            activity.startActivityForResult(new Intent(action), code);
            return true;
        } catch (ActivityNotFoundException | SecurityException unavailable) {
            return false;
        }
    }
}
