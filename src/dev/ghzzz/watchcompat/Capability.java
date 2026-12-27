package dev.ghzzz.watchcompat;

import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.lang.reflect.Proxy;
import java.util.Collections;
import java.util.Set;

final class Capability extends XC_MethodHook {
    private final Class<?> info;
    private final Method nodes;
    private final Method name;

    static void install(ClassLoader app, DexMatch.Match match) throws Exception {
        if (match == null) {
            Entry.log("wear-nodes=skip (no unique match)");
            return;
        }
        Class<?> owner = Class.forName(match.owner, false, app);
        Class<?> continuation = Class.forName(match.continuation, false, app);
        Class<?> info = Class.forName(match.info, false, app);
        Method query = owner.getDeclaredMethod(match.method, String.class, int.class, continuation);
        if (Modifier.isStatic(query.getModifiers()) || query.getReturnType() != Object.class
                || !info.isInterface() || continuation == Object.class) {
            throw new NoSuchMethodException();
        }
        XposedBridge.hookMethod(query, new Capability(info, match.getter));
        Entry.log("wear-nodes=ready");
    }

    Capability(Class<?> info, String getter) throws NoSuchMethodException {
        this.info = info;
        nodes = info.getMethod(getter);
        if (nodes.getReturnType() != Set.class) throw new NoSuchMethodException();
        Method label = null;
        for (Method m : info.getMethods()) {
            if (!Modifier.isAbstract(m.getModifiers()) || m.equals(nodes)) continue;
            if (label != null || m.getParameterCount() != 0 || m.getReturnType() != String.class)
                throw new NoSuchMethodException();
            label = m;
        }
        name = label;
    }

    Object empty(String capability) {
        return Proxy.newProxyInstance(info.getClassLoader(), new Class<?>[]{info}, (proxy, m, args) -> {
            if (nodes.equals(m)) return Collections.emptySet();
            if (m.equals(name)) return capability;
            if (m.getDeclaringClass() == Object.class) {
                switch (m.getName()) {
                    case "equals": return proxy == args[0];
                    case "hashCode": return System.identityHashCode(proxy);
                    case "toString": return "CapabilityInfo{nodes=[]}";
                }
            }
            throw new UnsupportedOperationException(m.getName());
        });
    }

    @Override protected void beforeHookedMethod(MethodHookParam param) {
        // Only FILTER_REACHABLE. Resumed coroutines call with (null, 0, continuation).
        if (param.args[0] instanceof String && Integer.valueOf(1).equals(param.args[1])
                && param.args[2] != null) {
            param.setResult(empty((String) param.args[0]));
        }
    }
}
