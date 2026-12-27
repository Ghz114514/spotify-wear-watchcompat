package dev.ghzzz.watchcompat;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.provider.Settings;
import android.widget.Toast;
import de.robv.android.xposed.XposedBridge;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Set;

public final class HookTest {
    static void check(boolean ok, String title) {
        if (!ok) throw new AssertionError(title);
        System.out.println("PASS " + title);
    }

    private static final int CODE = 1048576;
    private static final String BT = Settings.ACTION_BLUETOOTH_SETTINGS;
    private static final String SETTINGS = Settings.ACTION_SETTINGS;
    private static final String PANEL = "com.android.settings.panel.action.MEDIA_OUTPUT";
    private static final String PACKAGE = "com.android.settings.panel.extra.PACKAGE_NAME";

    public static class Component extends Activity {
        final List<String> requests = new ArrayList<>();
        RuntimeException failure = new ActivityNotFoundException();
        String available;
        int cancelled;
        @Override public void startActivityForResult(Intent request, int code, Bundle options) {
            if (code != CODE) throw new AssertionError("request code changed");
            if (!requests.isEmpty() && OutputPanel.matches(request))
                throw new AssertionError("retry would match again");
            requests.add(request.getAction());
            if (!request.getAction().equals(available)) throw failure;
        }
        @Override public void onActivityResult(int code, int result, Intent data) {
            if (code != CODE || result != RESULT_CANCELED || data != null)
                throw new AssertionError("invalid cancellation");
            cancelled++;
        }
        void request(Intent intent) { XposedBridge.invoke(this, intent, CODE, new Bundle()); }
    }
    public static final class Wear extends Component {}

    static void expectOriginalFailure(Component activity, Intent request, String title) {
        try { activity.request(request); }
        catch (RuntimeException e) {
            Handler.drain();
            check(e == activity.failure && activity.requests.size() == 1 && activity.cancelled == 0, title);
            return;
        }
        throw new AssertionError("suppressed " + title);
    }

    static void panel() throws Exception {
        OutputPanel.install(Activity.class);
        check(XposedBridge.installs == 0, "framework Activity left alone");
        OutputPanel.install(Wear.class);
        Intent panel = new Intent(PANEL).putExtra(PACKAGE, Entry.PACKAGE);
        Intent pairing = new Intent(BT).putExtra("EXTRA_CONNECTION_ONLY", true)
                .putExtra("EXTRA_CLOSE_ON_CONNECT", false)
                .putExtra("android.bluetooth.devicepicker.extra.FILTER_TYPE", 1);
        Wear w = new Wear();
        w.available = PANEL;
        w.request(panel);
        Handler.drain();
        check(w.requests.equals(Arrays.asList(PANEL)) && w.cancelled == 0, "successful three-argument launch");
        expectOriginalFailure(new Wear(), new Intent("unrelated"), "non-audio action");
        expectOriginalFailure(new Wear(), new Intent(PANEL).putExtra(PACKAGE, "other"), "other package");
        expectOriginalFailure(new Wear(), new Intent(BT), "ordinary Bluetooth settings");
        expectOriginalFailure(new Component(), panel, "other activity inheriting same method");
        w = new Wear();
        w.failure = new IllegalStateException();
        expectOriginalFailure(w, panel, "unrelated exception");

        w = new Wear();
        w.available = BT;
        w.request(panel);
        Handler.drain();
        check(w.requests.equals(Arrays.asList(PANEL, BT)) && w.cancelled == 0, "missing panel to Bluetooth");
        w = new Wear();
        w.failure = new SecurityException();
        w.available = SETTINGS;
        w.request(pairing);
        Handler.drain();
        check(w.requests.equals(Arrays.asList(BT, BT, SETTINGS)) && w.cancelled == 0,
                "denied pairing to plain Bluetooth then settings");
        w = new Wear();
        w.request(panel);
        check(w.requests.equals(Arrays.asList(PANEL, BT, SETTINGS)) && w.cancelled == 0,
                "no handler, cancellation deferred");
        Handler.drain();
        check(w.cancelled == 1, "one cancellation delivered");
        w = new Wear();
        w.request(pairing);
        w.destroyed = true;
        Handler.drain();
        check(w.cancelled == 0, "no callback after destruction");
    }

    public interface Info { String getName(); Set<?> nodes(); }
    public interface WrongInfo extends Info { int other(); }
    public static final class Continuation {}
    public static final class Query {
        public Object query(String name, int filter, Continuation continuation) { return this; }
    }

    static void capability() throws Exception {
        int count = XposedBridge.installs;
        ClassLoader loader = HookTest.class.getClassLoader();
        Capability.install(loader, null);
        check(XposedBridge.installs == count, "no unique match");
        try {
            new Capability(WrongInfo.class, "nodes");
            throw new AssertionError("unexpected interface accepted");
        } catch (NoSuchMethodException expected) {
            check(XposedBridge.installs == count, "wrong interface rejected");
        }
        Capability.install(loader, new DexMatch.Match(Query.class.getName(), "query",
                Continuation.class.getName(), Info.class.getName(), "nodes"));
        Continuation next = new Continuation();
        Query q = new Query();
        Info result = (Info) XposedBridge.invoke(q, "wear", 1, next);
        check(result.nodes().isEmpty() && "wear".equals(result.getName()), "empty reachable nodes");
        check(result.equals(result) && !result.equals(q) && result.hashCode() == System.identityHashCode(result),
                "proxy identity");
        check(XposedBridge.invoke(q, "wear", 0, next) == q, "filter 0 passed through");
        check(XposedBridge.invoke(q, null, 0, next) == q, "coroutine resume passed through");
        check(XposedBridge.invoke(q, null, 1, next) == q && XposedBridge.invoke(q, "wear", 1, null) == q,
                "incomplete query passed through");
    }

    static void pairedDevice() throws Exception {
        WearSettings.installPairedDevice();
        String key = "paired_device_os_type";
        check(XposedBridge.invoke(null, null, key, -7).equals(42), "readable paired OS preserved");
        Settings.Global.failure = new SecurityException();
        check(XposedBridge.invoke(null, null, key, -7).equals(-7), "paired OS denial uses caller default");
        check(XposedBridge.invoke(null, null, key, 1).equals(1), "per-call default");
        try {
            XposedBridge.invoke(null, null, "other", -7);
            throw new AssertionError("other setting suppressed");
        } catch (SecurityException e) {
            check(e == Settings.Global.failure, "other setting not touched");
        }
        Settings.Global.failure = new IllegalArgumentException();
        try {
            XposedBridge.invoke(null, null, key, -7);
            throw new AssertionError("other failure suppressed");
        } catch (IllegalArgumentException e) {
            check(e == Settings.Global.failure, "other failure not touched");
        }
    }

    static void tileHost() throws Exception {
        WearSettings.installTileHost();
        String key = "clockwork_sysui_package";
        Settings.Global.failure = null;
        check("available".equals(XposedBridge.invoke(null, null, key)), "readable tile host preserved");
        Settings.Global.failure = new SecurityException();
        check(XposedBridge.invoke(null, null, key) == null, "tile denial uses absent host");
        try {
            XposedBridge.invoke(null, null, "paired_device_os_type");
            throw new AssertionError("wrong method suppressed");
        } catch (SecurityException e) {
            check(e == Settings.Global.failure, "getString of other key unchanged");
        }
        Settings.Global.failure = new IllegalStateException();
        try {
            XposedBridge.invoke(null, null, key);
            throw new AssertionError("other error suppressed");
        } catch (IllegalStateException e) {
            check(e == Settings.Global.failure, "other tile host error unchanged");
        }
    }

    public static final class Unit {
        public static final Unit INSTANCE = new Unit();
        @Override public String toString() { return "kotlin.Unit"; }
    }
    public static class Reference {
        final String signature;
        Reference(String signature) { this.signature = signature; }
    }
    public static final class Callback extends Reference {
        Callback(String signature) { super(signature); }
        NoClassDefFoundError error;
        public Object invoke(Object context) {
            if (error != null) throw error;
            return this;
        }
    }
    static void phone() throws Exception {
        DexMatch.Phone target = new DexMatch.Phone(Callback.class.getName(), "invoke",
                Unit.class.getName(), "INSTANCE", false);
        ClassLoader loader = HookTest.class.getClassLoader();
        int count = XposedBridge.installs;
        PhonePairing.install(loader, null);
        check(XposedBridge.installs == count, "no phone hook on ambiguous or absent match");
        PhonePairing.install(loader, target);
        Context ctx = new Context();
        Callback cb = new Callback("test");
        check(XposedBridge.invoke(cb, ctx) == cb && Toast.shown == 0, "normal phone handoff unaffected");
        cb.error = new NoClassDefFoundError("Failed resolution of: Lcom/google/wear/services/"
                + "remoteinteractions/RemoteInteractionsManager;");
        check(XposedBridge.invoke(cb, ctx) == Unit.INSTANCE && Toast.shown == 1, "manual prompt on missing manager");
        try {
            XposedBridge.invoke(cb, "not context");
            throw new AssertionError("wrong argument suppressed");
        } catch (NoClassDefFoundError e) {
            check(e == cb.error && Toast.shown == 1, "unexpected callback argument ignored");
        }
        PhonePairing.install(loader, new DexMatch.Phone(Callback.class.getName(), "invoke",
                Unit.class.getName(), "INSTANCE", true));
        try {
            XposedBridge.invoke(cb, ctx);
            throw new AssertionError("other branch suppressed");
        } catch (NoClassDefFoundError e) {
            check(e == cb.error && Toast.shown == 1, "other branch of shared callback preserved");
        }
        Callback pair = new Callback(DexMatch.PAIR_SIGNATURE);
        pair.error = cb.error;
        check(XposedBridge.invoke(pair, ctx) == Unit.INSTANCE && Toast.shown == 2,
                "verified shared callback gets manual prompt");
        cb.error = new NoClassDefFoundError("Failed resolution of: Lother/MissingClass;");
        try {
            XposedBridge.invoke(cb, ctx);
            throw new AssertionError("other missing class suppressed");
        } catch (NoClassDefFoundError e) {
            check(e == cb.error && Toast.shown == 2, "other missing class preserved");
        }
    }

    static void rotary() {
        CrownGesture g = new CrownGesture();
        check(g.turn(-0.3f, 1000) == 0 && g.turn(-0.3f, 1060) == 1, "small increments page down");
        check(g.turn(1, 1240) == 0 && g.turn(1, 1550) == -1, "cooldown then reverse");
        check(g.turn(-0.25f, 2050) == 0 && g.turn(0.25f, 2090) == 0
                && g.turn(0.25f, 2450) == 0, "reset partial ticks on reversal and timeout");
        check(g.turn(Float.NaN, 2500) == 0 && g.turn(0, 2600) == 0, "bad or empty axis ignored");
        check(CrownGesture.returnToPlayer(1,true,true,true,false,true), "list top returns to player");
        check(!CrownGesture.returnToPlayer(-1,true,true,true,false,true), "list top forward remains native");
        check(!CrownGesture.returnToPlayer(1,true,true,true,true,true), "list middle remains native");
        check(!CrownGesture.returnToPlayer(1,true,true,true,true,false), "list bottom remains native");
        check(!CrownGesture.returnToPlayer(1,true,true,false,false,true)
                && !CrownGesture.returnToPlayer(1,true,false,true,false,true)
                && !CrownGesture.returnToPlayer(1,false,true,true,false,true), "other lists remain native");
    }

    public static void main(String[] args) throws Exception {
        panel();
        capability();
        pairedDevice();
        tileHost();
        phone();
        rotary();
    }
}
