package dev.ghzzz.watchcompat;

import android.content.Context;
import android.widget.Toast;
import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;

/** Keep the PIN page usable if Wear's phone browser handoff is unavailable. */
final class PhonePairing extends XC_MethodHook {
    private static final String MANAGER =
            "com.google.wear.services.remoteinteractions.RemoteInteractionsManager";
    private final Object unit;
    private final boolean shared;

    private PhonePairing(Object unit, boolean shared) {
        this.unit = unit;
        this.shared = shared;
    }

    static void install(ClassLoader loader, DexMatch.Phone phone) throws ReflectiveOperationException {
        if (phone == null) {
            Entry.log("phone-pair=skip (no unique match)");
            return;
        }
        try {
            Class.forName(MANAGER, false, loader);
            Entry.log("phone-pair=system");
            return;
        } catch (ClassNotFoundException unavailable) {
            // Only this callback can fall back to manual pairing on the same screen.
        }
        Class<?> owner = Class.forName(phone.owner, false, loader);
        Method callback = owner.getDeclaredMethod(phone.method, Object.class);
        if (Modifier.isStatic(callback.getModifiers()) || callback.getReturnType() != Object.class)
            throw new NoSuchMethodException();
        Class<?> type = Class.forName(phone.unit, false, loader);
        Field field = type.getDeclaredField(phone.field);
        if (!Modifier.isStatic(field.getModifiers()) || !Modifier.isFinal(field.getModifiers())
                || field.getType() != type) throw new NoSuchFieldException();
        field.setAccessible(true);
        Object unit = field.get(null);
        if (unit == null || (phone.shared && !"kotlin.Unit".equals(unit.toString())))
            throw new NoSuchFieldException();
        XposedBridge.hookMethod(callback, new PhonePairing(unit, phone.shared));
        Entry.log("phone-pair=ready");
    }

    // Shared callbacks retain the Kotlin function signature in their base type.
    // Only inspect that metadata after the specific Wear linkage failure.
    private static boolean isPairReference(Object callback) {
        if (callback == null) return false;
        try {
            for (Class<?> c = callback.getClass().getSuperclass(); c != null; c = c.getSuperclass()) {
                for (Field f : c.getDeclaredFields()) {
                    int flags = f.getModifiers();
                    if (f.getType() != String.class || Modifier.isStatic(flags) || !Modifier.isFinal(flags))
                        continue;
                    f.setAccessible(true);
                    if (DexMatch.PAIR_SIGNATURE.equals(f.get(callback))) return true;
                }
            }
        } catch (ReflectiveOperationException | RuntimeException | LinkageError ignored) {
            // Leave unrelated/unknown callbacks alone.
        }
        return false;
    }

    @Override protected void afterHookedMethod(MethodHookParam param) {
        Throwable error = param.getThrowable();
        if (!(error instanceof NoClassDefFoundError) || !(param.args[0] instanceof Context)) return;
        String message = error.getMessage();
        if (!MANAGER.equals(message) && !MANAGER.replace('.', '/').equals(message)
                && !("Failed resolution of: L" + MANAGER.replace('.', '/') + ";").equals(message)
                && !(error.getCause() instanceof ClassNotFoundException
                && MANAGER.equals(error.getCause().getMessage()))) return;
        if (shared && !isPairReference(param.thisObject)) return;
        param.setResult(unit);
        Entry.log("phone-pair=manual");
        try {
            Toast.makeText((Context) param.args[0], "请在手机浏览器打开手表显示的网址，输入配对码",
                    Toast.LENGTH_LONG).show();
        } catch (RuntimeException ignored) {
            // Spotify already displays the instructions below the button.
        }
    }
}
