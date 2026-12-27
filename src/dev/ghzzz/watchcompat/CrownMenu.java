package dev.ghzzz.watchcompat;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;
import java.lang.ref.WeakReference;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.lang.reflect.Proxy;

/** Use the app's own scrolling settings list, row renderer and Kotlin Unit. */
final class CrownMenu extends XC_MethodHook {
    static final String PREF = "player_crown_paging";
    private final DexMatch.Menu menu;
    private final SharedPreferences prefs;
    private final CrownPager pager;
    private final Method add, render;
    private final Class<?> item;
    private final Object content, unit;
    private WeakReference<Activity> current = new WeakReference<>(null);
    private boolean renderingFailed;

    static int[] ids(Context context) {
        String[] names = {"download_settings", "audio_quality_settings", "connect_headphones_button", "about_title"};
        int[] ids = new int[names.length];
        for (int i=0; i<names.length; i++)
            ids[i] = context.getResources().getIdentifier(names[i], "string", Entry.PACKAGE);
        return ids;
    }

    static void install(Context context, ClassLoader loader, Class<?> main, DexMatch.Menu target) throws Exception {
        CrownMenu menu = new CrownMenu(context, loader, main, target);
        Method start = main.getMethod("onStart");
        Method motion = main.getMethod("dispatchGenericMotionEvent", android.view.MotionEvent.class);
        Method touch = main.getMethod("dispatchTouchEvent", android.view.MotionEvent.class);
        Method key = main.getMethod("dispatchKeyEvent", android.view.KeyEvent.class);
        Method focus = main.getMethod("onWindowFocusChanged", boolean.class);
        XposedBridge.hookMethod(start, new XC_MethodHook() {
            @Override protected void afterHookedMethod(MethodHookParam p) {
                if (main.isInstance(p.thisObject) && !p.hasThrowable()) {
                    menu.pager.reset();
                    menu.current = new WeakReference<>((Activity) p.thisObject);
                }
            }
        });
        XC_MethodHook navigation = new XC_MethodHook() {
            @Override protected void beforeHookedMethod(MethodHookParam p) {
                if (!main.isInstance(p.thisObject)) return;
                if (p.args[0] instanceof android.view.MotionEvent
                        && ((android.view.MotionEvent) p.args[0]).getActionMasked()
                            != android.view.MotionEvent.ACTION_DOWN) return;
                menu.pager.reset();
            }
        };
        XposedBridge.hookMethod(touch, navigation);
        XposedBridge.hookMethod(key, navigation);
        XposedBridge.hookMethod(focus, navigation);
        XposedBridge.hookMethod(motion, menu.pager);
        XposedBridge.hookMethod(menu.add, menu);
        Entry.log("crown=ready " + (menu.prefs.getBoolean(PREF, false) ? "paging" : "volume"));
    }

    private CrownMenu(Context context, ClassLoader loader, Class<?> main, DexMatch.Menu m) throws Exception {
        menu = m;
        prefs = context.getSharedPreferences("watchcompat_spotify", Context.MODE_PRIVATE);
        pager = new CrownPager(main, prefs);
        item = Class.forName(m.item, false, loader);
        Class<?> list = Class.forName(m.list, false, loader);
        add = method(list, m.add, true);
        render = method(Class.forName(m.renderClass, false, loader), m.render, false);
        Class<?> type = Class.forName(m.unit, false, loader);
        Field instance = type.getDeclaredField(m.field);
        if (instance.getType() != type || !Modifier.isStatic(instance.getModifiers())
                || !Modifier.isFinal(instance.getModifiers())) throw new NoSuchFieldException();
        instance.setAccessible(true);
        unit = instance.get(null);
        if (unit == null || !"kotlin.Unit".equals(unit.toString())) throw new NoSuchFieldException();
        Class<?>[] args = render.getParameterTypes();
        Object click = function(args.length == 4 ? args[2] : args[0], 0, in -> show());
        content = function(add.getParameterTypes()[2], 2, in -> {
            if (renderingFailed || in == null || !args[3].isInstance(in[0])) return;
            try {
                if (args.length == 4) render.invoke(null, 0, "表冠设置", click, in[0]);
                else render.invoke(null, click, "表冠设置", null, in[0], 0, 4);
            } catch (ReflectiveOperationException | RuntimeException | LinkageError error) {
                renderingFailed = true;
                Entry.problem("crown-row", error.getCause() == null ? error : error.getCause());
            }
        });
    }

    private static Method method(Class<?> owner, String name, boolean add) throws NoSuchMethodException {
        Method found = null;
        for (Method m : owner.getDeclaredMethods()) {
            if (!name.equals(m.getName()) || !Modifier.isStatic(m.getModifiers())
                    || m.getReturnType() != void.class) continue;
            Class<?>[] p = m.getParameterTypes();
            if ((p.length != 4 && p.length != 6) || p[1] != String.class) continue;
            if (add) {
                if (p.length != 4 || p[0] != owner || !p[2].isInterface() || p[3] != int.class) continue;
            } else if (p.length == 4) {
                if (p[0] != int.class || !p[2].isInterface() || p[3].isPrimitive()) continue;
            } else if (!p[0].isInterface() || p[2].isPrimitive() || p[3].isPrimitive()
                    || p[4] != int.class || p[5] != int.class) continue;
            if (found != null) throw new NoSuchMethodException("Ambiguous Compose method");
            found = m;
        }
        if (found == null) throw new NoSuchMethodException(name);
        found.setAccessible(true);
        return found;
    }

    private interface Action { void run(Object[] args); }

    private Object function(Class<?> type, int count, Action action) throws NoSuchMethodException {
        Method fun = type.getMethod("invoke", count == 0 ? new Class<?>[0]
                : new Class<?>[]{Object.class, Object.class});
        if (fun.getReturnType() != Object.class) throw new NoSuchMethodException();
        return Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type}, (proxy, method, args) -> {
            if (method.equals(fun)) {
                action.run(args);
                return unit;
            }
            switch (method.getName()) {
                case "equals": return proxy == args[0];
                case "hashCode": return System.identityHashCode(proxy);
                case "toString": return "WatchCompat.Crown";
                default: throw new UnsupportedOperationException(method.getName());
            }
        });
    }

    @Override protected void afterHookedMethod(MethodHookParam p) {
        Object wrapped = p.args[2];
        if (p.hasThrowable() || wrapped == null || wrapped == content || renderingFailed) return;
        try {
            // The first settings entry is wrapped in a Compose lambda. Match both
            // its generated group key and captured renderer before adding a row.
            boolean key = false, body = false;
            for (Field f : wrapped.getClass().getDeclaredFields()) {
                if (Modifier.isStatic(f.getModifiers())) continue;
                if (f.getType() == int.class) {
                    f.setAccessible(true);
                    if (f.getInt(wrapped) == menu.key) key = true;
                } else if (f.getType() == Object.class) {
                    f.setAccessible(true);
                    if (item.isInstance(f.get(wrapped))) body = true;
                }
            }
            if (key && body) {
                XposedBridge.invokeOriginalMethod(add, null, new Object[]{p.args[0], "watchcompat.crown", content, 0});
                Entry.log("crown-row=added");
            }
        } catch (ReflectiveOperationException | RuntimeException | LinkageError failure) {
            Entry.problem("crown-row", failure);
        }
    }

    private static GradientDrawable pill(int color, float radius) {
        GradientDrawable result = new GradientDrawable();
        result.setColor(color);
        result.setCornerRadius(radius);
        return result;
    }

    private static TextView text(Activity a, String label, int size, int color) {
        TextView t = new TextView(a);
        t.setText(label);
        t.setTextSize(size);
        t.setTextColor(color);
        t.setGravity(Gravity.CENTER);
        t.setIncludeFontPadding(false);
        return t;
    }

    private void show() {
        Activity a = current.get();
        if (a == null || a.isDestroyed() || a.isFinishing()) return;
        try {
            Dialog dialog = new Dialog(a, android.R.style.Theme_Material_NoActionBar_Fullscreen);
            Window window = dialog.getWindow();
            window.setBackgroundDrawable(new ColorDrawable(Color.BLACK));
            int w = a.getWindow().getDecorView().getWidth();
            int h = a.getWindow().getDecorView().getHeight();
            int green = 0xff1ed760;
            ScrollView scroller = new ScrollView(a);
            scroller.setFillViewport(true);
            LinearLayout root = new LinearLayout(a);
            root.setGravity(Gravity.CENTER);
            root.setOrientation(LinearLayout.VERTICAL);
            root.setPadding(w/14, h/12, w/14, h/12);
            scroller.addView(root, new ScrollView.LayoutParams(-1, -2));
            TextView title = text(a, "表冠设置", 17, Color.WHITE);
            title.setTypeface(Typeface.DEFAULT_BOLD);
            root.addView(title, -1, -2);
            Switch toggle = new Switch(a);
            toggle.setText("禁用表冠调音量");
            toggle.setTextSize(15);
            toggle.setTextColor(Color.WHITE);
            toggle.setGravity(Gravity.CENTER_VERTICAL);
            toggle.setPadding(w/16, h/40, w/20, h/40);
            toggle.setSwitchPadding(w/50);
            toggle.setBackground(pill(0xff252525, w/8f));
            toggle.setMinHeight(h/5);
            toggle.setChecked(prefs.getBoolean(PREF, false));
            int[][] states = {{android.R.attr.state_checked}, {}};
            toggle.setTrackTintList(new ColorStateList(states, new int[]{0xff12783a,0xff626262}));
            toggle.setThumbTintList(new ColorStateList(states, new int[]{green,0xffdddddd}));
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1,-2);
            params.setMargins(0,h/25,0,h/30);
            root.addView(toggle,params);
            TextView hint = text(a, "播放器和沉浸页改为上下翻页\n音量页仍可调节音量", 12, 0xffc8c8c8);
            root.addView(hint, -1,-2);
            TextView done = text(a, "完成", 15, Color.BLACK);
            done.setTypeface(Typeface.DEFAULT_BOLD);
            done.setBackground(pill(green,w/8f));
            done.setOnClickListener(v -> dialog.dismiss());
            LinearLayout.LayoutParams bottom = new LinearLayout.LayoutParams(w*2/5, h/6);
            bottom.topMargin = h/25;
            root.addView(done, bottom);
            toggle.setOnCheckedChangeListener((v, enabled) -> {
                pager.reset();
                prefs.edit().putBoolean(PREF, enabled).apply();
                Entry.log("crown=" + (enabled ? "paging" : "volume"));
            });
            dialog.setContentView(scroller);
            dialog.show();
            window.setLayout(ViewGroup.LayoutParams.MATCH_PARENT,ViewGroup.LayoutParams.MATCH_PARENT);
        } catch (RuntimeException | LinkageError error) {
            Entry.problem("crown-dialog", error);
        }
    }
}
