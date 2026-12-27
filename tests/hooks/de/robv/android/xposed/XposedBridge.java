package de.robv.android.xposed;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import de.robv.android.xposed.XC_MethodHook.MethodHookParam;

/** Exercise one installed method at a time, including calls to the original. */
public final class XposedBridge {
    private static Method method;
    private static XC_MethodHook hook;
    public static int installs;
    public static void hookMethod(Method target, XC_MethodHook callback) {
        method = target;
        hook = callback;
        installs++;
    }
    public static Object invoke(Object receiver, Object... args) {
        MethodHookParam p = new MethodHookParam();
        p.thisObject = receiver;
        p.args = args;
        hook.beforeHookedMethod(p);
        if (!p.skip) {
            try { p.result = method.invoke(receiver, args); }
            catch (InvocationTargetException e) { p.error = e.getCause(); }
            catch (IllegalAccessException e) { throw new AssertionError(e); }
        }
        hook.afterHookedMethod(p);
        if (p.error instanceof Error) throw (Error) p.error;
        if (p.error != null) throw (RuntimeException) p.error;
        return p.result;
    }
}
