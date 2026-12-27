package dev.ghzzz.watchcompat;

import dalvik.system.DexFile;
import java.io.IOException;

final class Haptics {
    private static final String API = "com.google.wear.input.WearHapticFeedbackConstants";

    // Define just the missing type with the app's loader. Adding the whole module
    // to the app class path would expose unrelated classes to normal app lookups.
    @SuppressWarnings("deprecation")
    static void install(ClassLoader app, String modulePath) throws Exception {
        try {
            Class.forName(API, false, app);
            Entry.log("haptic=system");
            return;
        } catch (ClassNotFoundException missing) {
            // The SDK on some watches exposes FEATURE_WATCH without the Wear input API.
        }
        if (modulePath == null) throw new IOException("module path unavailable");
        DexFile file = new DexFile(modulePath);
        try {
            Class<?> shim = file.loadClass(API, app);
            if (shim == null || shim != Class.forName(API, false, app)) {
                throw new ClassNotFoundException(API);
            }
            for (String method : new String[]{"getScrollTick", "getScrollItemFocus", "getScrollLimit"}) {
                if (shim.getMethod(method).getReturnType() != int.class) throw new NoSuchMethodException(method);
            }
        } finally {
            file.close();
        }
        Entry.log("haptic=shim");
    }
}
