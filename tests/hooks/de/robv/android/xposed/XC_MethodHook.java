package de.robv.android.xposed;

public abstract class XC_MethodHook {
    public static final class MethodHookParam {
        public Object thisObject;
        public Object[] args;
        Object result;
        Throwable error;
        boolean skip;
        public Throwable getThrowable() { return error; }
        public void setResult(Object value) { result = value; error = null; skip = true; }
    }
    protected void beforeHookedMethod(MethodHookParam p) {}
    protected void afterHookedMethod(MethodHookParam p) {}
}
