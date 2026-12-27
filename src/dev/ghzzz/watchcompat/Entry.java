package dev.ghzzz.watchcompat;

import android.app.Application;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.os.Build;
import de.robv.android.xposed.IXposedHookLoadPackage;
import de.robv.android.xposed.IXposedHookZygoteInit;
import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.callbacks.XC_LoadPackage.LoadPackageParam;
import java.io.File;
import java.lang.reflect.Method;
import java.util.concurrent.atomic.AtomicBoolean;

public final class Entry implements IXposedHookLoadPackage, IXposedHookZygoteInit {
    static final String PACKAGE = "com.spotify.music";
    private static final String APP = "com.spotify.app.wear.WearApplication";
    private static final String MAIN = "com.spotify.wear.main.MainActivity";
    private static final AtomicBoolean installed = new AtomicBoolean();
    private static String modulePath;

    @Override public void initZygote(StartupParam startup) {
        modulePath = startup.modulePath;
    }

    @Override public void handleLoadPackage(LoadPackageParam app) {
        if (!PACKAGE.equals(app.packageName) || !PACKAGE.equals(app.processName)
                || app.appInfo == null || app.classLoader == null) return;
        try {
            ClassLoader loader = app.classLoader;
            String appName = app.appInfo.className;
            Class<?> application = appName == null ? Application.class
                    : Class.forName(appName, false, loader).asSubclass(Application.class);
            Method attach = findAttach(application);
            XposedBridge.hookMethod(attach, new XC_MethodHook() {
                @Override protected void afterHookedMethod(MethodHookParam param) {
                    if (!param.hasThrowable() && application.isInstance(param.thisObject))
                        install((Context) param.args[0], loader);
                }
            });
        } catch (Exception | LinkageError e) {
            problem("wear-entry", e);
        }
    }

    private static Method findAttach(Class<?> type) throws NoSuchMethodException {
        while (type != null && type != Object.class) {
            try {
                return type.getDeclaredMethod("attachBaseContext", Context.class);
            } catch (NoSuchMethodException inherited) {
                type = type.getSuperclass();
            }
        }
        throw new NoSuchMethodException("attachBaseContext");
    }

    @SuppressWarnings("deprecation")
    private static boolean isWear(Context context, ClassLoader loader) throws Exception {
        if (!PACKAGE.equals(context.getPackageName())) return false;
        PackageManager pm = context.getPackageManager();
        if (!pm.hasSystemFeature(PackageManager.FEATURE_WATCH)) return false;
        if (APP.equals(context.getApplicationInfo().className)) return true;
        ApplicationInfo info = pm.getApplicationInfo(PACKAGE, PackageManager.GET_META_DATA);
        if (info.metaData != null && info.metaData.containsKey("com.google.android.wearable.standalone"))
            return true;
        try {
            Class.forName(MAIN, false, loader);
            return true;
        } catch (ClassNotFoundException notWear) {
            return false;
        }
    }

    private static Class<?> launcher(Context context, ClassLoader loader) throws ClassNotFoundException {
        try {
            return Class.forName(MAIN, false, loader);
        } catch (ClassNotFoundException renamed) {
            Intent intent = context.getPackageManager().getLaunchIntentForPackage(PACKAGE);
            if (intent == null || intent.getComponent() == null
                    || !PACKAGE.equals(intent.getComponent().getPackageName())) throw renamed;
            return Class.forName(intent.getComponent().getClassName(), false, loader);
        }
    }

    private static void install(Context context, ClassLoader loader) {
        try {
            if (installed.get() || !isWear(context, loader) || !installed.compareAndSet(false, true)) return;
        } catch (Exception | LinkageError e) {
            problem("wear-check", e);
            return;
        }
        if (Build.VERSION.SDK_INT >= 35 && context.getApplicationInfo().targetSdkVersion > 34) {
            try {
                WearSettings.installPairedDevice();
            } catch (Exception | LinkageError e) {
                problem("paired-os", e);
            }
            try {
                WearSettings.installTileHost();
            } catch (Exception | LinkageError e) {
                problem("tile-host", e);
            }
        }
        if (Build.VERSION.SDK_INT >= 34) {
            try {
                Haptics.install(loader, modulePath);
            } catch (Exception | LinkageError e) {
                problem("haptic", e);
            }
        }
        try {
            OutputPanel.install(launcher(context, loader));
        } catch (Exception | LinkageError e) {
            problem("output", e);
        }
        try {
            ApplicationInfo app = context.getApplicationInfo();
            File dir = context.getCodeCacheDir();
            File cache = dir == null ? null : new File(dir, "watchcompat-spotify.map");
            String key = MappingCache.key(app.sourceDir, app.splitSourceDirs);
            DexMatch.Targets targets = cache == null ? null : MappingCache.read(cache, key);
            boolean nodes = false, phone = false;
            if (targets != null) {
                nodes = installNodes(loader, targets.nodes, true);
                phone = installPhone(loader, targets.phone, true);
                if (nodes && phone && installCrown(context, loader, targets.menu, true)) return;
            }
            targets = DexMatch.scan(app.sourceDir, app.splitSourceDirs, CrownMenu.ids(context));
            if (!nodes) nodes = installNodes(loader, targets.nodes, false);
            if (!phone) phone = installPhone(loader, targets.phone, false);
            boolean crown = installCrown(context, loader, targets.menu, false);
            if (nodes && phone && crown && cache != null) MappingCache.write(cache, key, targets);
        } catch (Exception | LinkageError e) {
            problem("wear-scan", e);
        }
    }

    private static boolean installCrown(Context context, ClassLoader loader, DexMatch.Menu menu, boolean cached) {
        if (Build.VERSION.SDK_INT < 34 || menu == null) {
            log("crown=skip (no settings match or pre-34)");
            return true;
        }
        try {
            CrownMenu.install(context, loader, launcher(context, loader), menu);
            return true;
        } catch (Exception | LinkageError e) {
            if (cached) log("crown=rescan");
            else problem("crown", e);
            return false;
        }
    }

    private static boolean installNodes(ClassLoader loader, DexMatch.Match match, boolean cached) {
        try {
            Capability.install(loader, match);
            return true;
        } catch (Exception | LinkageError e) {
            if (cached) log("wear-nodes=rescan");
            else problem("wear-nodes", e);
            return false;
        }
    }

    private static boolean installPhone(ClassLoader loader, DexMatch.Phone phone, boolean cached) {
        try {
            PhonePairing.install(loader, phone);
            return true;
        } catch (Exception | LinkageError e) {
            if (cached) log("phone-pair=rescan");
            else problem("phone-pair", e);
            return false;
        }
    }

    static void problem(String stage, Throwable error) {
        log(stage + "=skip (" + error.getClass().getSimpleName() + ")");
    }

    static void log(String message) {
        XposedBridge.log("[WatchCompat] " + message);
    }
}
