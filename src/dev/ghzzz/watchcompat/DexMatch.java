package dev.ghzzz.watchcompat;

import java.io.DataInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Enumeration;
import java.util.HashMap;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * Locate Wear callbacks even when R8 changes all internal names.
 * Only combine a query definition with a call site that consumes its Set of nodes.
 * References can cross DEX files. The key is a full method descriptor, not a DEX id.
 */
final class DexMatch {
    private static final String QUERY = "getCapability(...)";
    private static final String CHECK = "capability must not be null";
    private static final String LISTEN = "com.google.android.gms.wearable.CAPABILITY_CHANGED";
    private static final String EMPTY = "No node with capability ";
    private static final String PAIR = "pin_pairing_continue_on_phone_button";
    static final String PAIR_SIGNATURE = "onPairOnPhoneClicked(Landroid/content/Context;)V";
    private static final int MAX_DEX = 24 * 1024 * 1024;

    static final class Match {
        final String owner, method, continuation, info, getter;
        Match(String owner, String method, String continuation, String info, String getter) {
            this.owner = owner;
            this.method = method;
            this.continuation = continuation;
            this.info = info;
            this.getter = getter;
        }

        String key() { return owner + "#" + method + "(" + continuation + ")"; }
        @Override public String toString() { return key() + " -> " + info + "#" + getter; }
    }

    static final class Phone {
        final String owner, method, unit, field;
        final boolean shared;
        Phone(String owner, String method, String unit, String field, boolean shared) {
            this.owner = owner;
            this.method = method;
            this.unit = unit;
            this.field = field;
            this.shared = shared;
        }
        @Override public String toString() {
            return owner + "#" + method + " -> " + unit + "#" + field + (shared ? " (shared)" : "");
        }
    }

    static final class Targets {
        final Match nodes;
        final Phone phone;
        final Menu menu;
        Targets(Match nodes, Phone phone) {
            this(nodes, phone, null);
        }
        Targets(Match nodes, Phone phone, Menu menu) {
            this.nodes = nodes;
            this.phone = phone;
            this.menu = menu;
        }
    }

    static final class Menu {
        final String item, list, add, renderClass, render, unit, field;
        final int key;
        Menu(String item, String list, String add, String renderClass, String render, int key,
                String unit, String field) {
            this.item = item;
            this.list = list;
            this.add = add;
            this.renderClass = renderClass;
            this.render = render;
            this.key = key;
            this.unit = unit;
            this.field = field;
        }
        @Override public String toString() {
            return item + " in " + list + "#" + add + " via " + renderClass + "#" + render;
        }
    }

    private final int[] settingsIds;
    private Menu menu;
    private boolean ambiguousMenu;
    DexMatch() { this(null); }
    DexMatch(int[] ids) { settingsIds = ids; }

    private final Map<String, Match> definitions = new HashMap<>();
    private final Map<String, Match> uses = new HashMap<>();
    private boolean ambiguous;
    private Phone phone;
    private boolean ambiguousPhone;
    private long remaining = 72L * 1024 * 1024;

    static Targets scan(String base, String[] splits) throws IOException {
        return scan(base, splits, null);
    }

    static Targets scan(String base, String[] splits, int[] ids) throws IOException {
        DexMatch result = new DexMatch(ids);
        result.readApk(base);
        if (splits != null) for (String apk : splits) result.readApk(apk);
        return result.targets();
    }

    Targets targets() {
        return new Targets(unique(), ambiguousPhone ? null : phone, ambiguousMenu ? null : menu);
    }

    private void recordPhone(Phone target) {
        if (phone != null) ambiguousPhone = true;
        else phone = target;
    }

    private void readApk(String apk) throws IOException {
        try (ZipFile zip = new ZipFile(apk)) {
            Enumeration<? extends ZipEntry> entries = zip.entries();
            while (entries.hasMoreElements()) {
                ZipEntry entry = entries.nextElement();
                String name = entry.getName();
                if (!name.startsWith("classes") || !name.matches("classes[0-9]*[.]dex")) continue;
                long size = entry.getSize();
                if (size < 112 || size > MAX_DEX || (remaining -= size) < 0)
                    throw new IOException("Unsupported DEX size");
                byte[] data = new byte[(int) size];
                try (DataInputStream stream = new DataInputStream(zip.getInputStream(entry))) {
                    stream.readFully(data);
                }
                accept(data);
            }
        }
    }

    void accept(byte[] data) throws IOException {
        try {
            new Reader(data).inspect(this);
        } catch (IndexOutOfBoundsException | IllegalArgumentException bad) {
            throw new IOException("Invalid DEX table", bad);
        }
    }

    private void record(Match match) {
        Map<String, Match> table = match.info == null ? definitions : uses;
        Match old = table.put(match.key(), match);
        if (old != null && (match.info == null || !old.info.equals(match.info)
                || !old.getter.equals(match.getter))) ambiguous = true;
    }

    Match unique() {
        if (ambiguous) return null;
        Match found = null;
        for (Match use : uses.values()) {
            if (!definitions.containsKey(use.key())) continue;
            if (found != null) return null;
            found = use;
        }
        return found;
    }

    private static final class Reader {
        final byte[] data;
        final int strings, types, protos, fields, methods, classes;
        final int query, check, listen, empty, objectType, pair, view, browsable;
        int cursor;

        Reader(byte[] bytes) throws IOException {
            data = bytes;
            if (data.length < 112 || u32(0) != 0x0a786564 || u32(32) != data.length
                    || u32(36) != 112 || u32(40) != 0x12345678)
                throw new IOException("Unsupported DEX header");
            strings = u32(60);
            types = u32(68);
            protos = u32(76);
            fields = u32(84);
            methods = u32(92);
            classes = u32(100);
            query = find(QUERY);
            check = find(CHECK);
            listen = find(LISTEN);
            empty = find(EMPTY);
            pair = find(PAIR);
            view = find("android.intent.action.VIEW");
            browsable = find("android.intent.category.BROWSABLE");
            objectType = find("Ljava/lang/Object;");
        }

        int u16(int p) { return (data[p] & 255) | ((data[p+1] & 255) << 8); }
        int u32(int p) { return u16(p) | (u16(p+2) << 16); }
        int leb() {
            int value = 0;
            for (int shift = 0; shift < 35; shift += 7) {
                int b = data[cursor++] & 255;
                value |= (b & 127) << shift;
                if (b < 128) return value;
            }
            throw new IllegalArgumentException("uleb128");
        }

        int stringStart(int id) {
            int p = u32(strings + id * 4);
            while (data[p++] < 0) { /* skip UTF-16 length */ }
            return p;
        }

        // Marker strings are ASCII; DEX string_ids are sorted by UTF-16 value.
        int find(String value) {
            int lo = 0, hi = u32(56) - 1;
            while (lo <= hi) {
                int id = (lo + hi) >>> 1;
                int p = stringStart(id);
                int i = 0;
                while (i < value.length() && data[p+i] == value.charAt(i)) i++;
                int cmp = (data[p+i] & 255) - (i == value.length() ? 0 : value.charAt(i));
                if (cmp == 0) return id;
                if (cmp < 0) lo = id + 1; else hi = id - 1;
            }
            return -1;
        }

        String string(int id) {
            int p = stringStart(id), end = p;
            while (data[end] != 0) end++;
            return new String(data, p, end - p, StandardCharsets.UTF_8);
        }
        String type(int id) { return string(u32(types + id * 4)); }
        String name(int id) {
            String descriptor = type(id);
            if (!descriptor.startsWith("L") || !descriptor.endsWith(";"))
                throw new IllegalArgumentException("object descriptor");
            return descriptor.substring(1, descriptor.length() - 1).replace('/', '.');
        }

        void inspect(DexMatch result) {
            if (query < 0 && check < 0 && listen < 0 && empty < 0 && pair < 0 && result.settingsIds == null) return;
            int count = u32(96);
            if (count < 0 || count > data.length / 32) throw new IllegalArgumentException();
            for (int i = 0; i < count; i++) {
                cursor = u32(classes + i * 32 + 24);
                if (cursor == 0) continue;
                int fields = leb() + leb(), direct = leb(), virtual = leb();
                for (int f = 0; f < fields; f++) { leb(); leb(); }
                readMethods(direct, result);
                readMethods(virtual, result);
            }
            if (menuBody >= 0 && !badMenu) {
                for (int code : listBuilders) identifyMenu(code, result);
            }
        }

        // Locate a reusable settings row and the list builder in the same DEX.
        // The four resource IDs come from the currently installed Spotify APK.
        int menuBody = -1, menuRender = -1, menuUnit = -1;
        boolean badMenu;
        final java.util.List<Integer> listBuilders = new java.util.ArrayList<>();

        boolean isRow(int ref) {
            int proto = protos + u16(ref+2)*12, a = u32(proto+8);
            if (a == 0 || (u32(a) != 6 && u32(a) != 4)
                    || !"Ljava/lang/String;".equals(type(u16(a+6)))
                    || !"V".equals(type(u32(proto+4)))) return false;
            return u32(a) == 6 ? "I".equals(type(u16(a+12))) && "I".equals(type(u16(a+14)))
                    && type(u16(a+4)).startsWith("L") : "I".equals(type(u16(a+4)));
        }

        boolean isListAdd(int ref) {
            int proto = protos + u16(ref+2)*12, a = u32(proto+8);
            return a != 0 && u32(a) == 4 && u16(a+4) == u16(ref)
                    && "Ljava/lang/String;".equals(type(u16(a+6)))
                    && type(u16(a+8)).startsWith("L") && "I".equals(type(u16(a+10)))
                    && "V".equals(type(u32(proto+4)));
        }

        private void menuRow(int ref, int start, int end) {
            Map<Integer,Integer> calls = new HashMap<>();
            int[] loaded = new int[256];
            int unit = -1;
            for (int p=start; p<end; p+=width(p)) {
                int op = data[p] & 255;
                int reg = data[p+1] & 255;
                if (op == 0x62) loaded[reg] = fields + 8*u16(p+2);
                if (op == 0x11 && loaded[reg] != 0) {
                    int f = loaded[reg];
                    if (u16(f) != u16(f+2) || (unit >= 0 && unit != f)) return;
                    unit = f;
                }
                if (op != 0x71 && op != 0x77) continue;
                int f = methods + 8*u16(p+2);
                if (isRow(f)) calls.put(f, calls.getOrDefault(f, 0) + 1);
            }
            if (unit < 0) return;
            for (Map.Entry<Integer,Integer> call : calls.entrySet()) {
                if (call.getValue() < 3) continue;
                if (menuBody >= 0) badMenu = true;
                menuBody = u16(ref);
                menuRender = call.getKey();
                menuUnit = unit;
            }
        }

        private void identifyMenu(int code, DexMatch out) {
            int start = code+16, end = start+u32(code+12)*2;
            int listAdd = -1, key = 0, matches = 0;
            for (int p=start; p<end; p+=width(p)) {
                if ((data[p]&255) != 0x22 || u16(p+2) != menuBody) continue;
                int current = 0;
                for (int q=p+4; q<end && q<=p+56; q+=width(q)) {
                    int op = data[q]&255;
                    if (op == 0x14) current = u32(q+2);
                    if (op != 0x71 && op != 0x77) continue;
                    int ref = methods + 8*u16(q+2);
                    if (current == 0 || !isListAdd(ref)) break;
                    if (listAdd == -1) { listAdd=ref; key=current; }
                    if (ref != listAdd) return;
                    matches++;
                    break;
                }
            }
            if (matches < 4) return;
            if (out.menu != null) out.ambiguousMenu = true;
            out.menu = new Menu(name(menuBody), name(u16(listAdd)), string(u32(listAdd+4)),
                    name(u16(menuRender)), string(u32(menuRender+4)), key,
                    name(u16(menuUnit)), string(u32(menuUnit+4)));
        }

        void readMethods(int count, DexMatch result) {
            int id = 0;
            for (int i = 0; i < count; i++) {
                id += leb();
                int flags = leb(), code = leb();
                if (code == 0) continue;
                int ref = methods + id * 8;
                int proto = protos + u16(ref + 2) * 12;
                // The suspend query, its consumers and the Kotlin callback all return Object.
                if (u32(types + 4 * u32(proto+4)) != objectType) continue;
                int size = u32(code + 12), start = code + 16;
                if (size < 0 || size > (data.length - start) / 2) throw new IllegalArgumentException();
                int end = start + size * 2;
                int markers = 0, settings = 0, adds = 0;
                boolean inspectMenu = result.settingsIds != null && size >= 75 && (flags & 8) == 0;
                for (int p = start; p < end; p += width(p)) {
                    int op = data[p] & 255;
                    if (inspectMenu && op == 0x14) {
                        int idValue = u32(p+2);
                        for (int j=0; j<result.settingsIds.length; j++)
                            if (idValue != 0 && idValue == result.settingsIds[j]) settings |= 1<<j;
                    }
                    if (inspectMenu && (op == 0x71 || op == 0x77)
                            && (op == 0x71 ? ((data[p+1]&255)>>>4) : (data[p+1]&255)) == 4) adds++;
                    if (op != 0x1a && op != 0x1b) continue;
                    int index = op == 0x1a ? u16(p+2) : u32(p+2);
                    if (index == query || index == check) markers |= 1;
                    if (index == listen || index == empty) markers |= 2;
                    if (index == pair) markers |= 4;
                    if (index == view) markers |= 8;
                    if (index == browsable) markers |= 16;
                }
                if ((markers & 1) != 0 && (flags & 8) == 0) {
                    Match def = queryRef(ref, null, null);
                    if (def != null) result.record(def);
                }
                if ((markers & 2) != 0) inspectCaller(start, end, result);
                if ((markers & 28) == 28 && (flags & 8) == 0)
                    inspectPhone(ref, proto, start, end, result);
                if (Integer.bitCount(settings) >= 3) menuRow(ref, start, end);
                if (adds >= 4) listBuilders.add(code);
            }
        }

        // R8 can merge many function references into one switch. Only accept the
        // first branch if it has the pairing marker and returns a known singleton.
        void inspectPhone(int ref, int proto, int start, int end, DexMatch result) {
            int args = u32(proto+8);
            if (args == 0 || u32(args) != 1 || u32(types + 4*u16(args+4)) != objectType) return;
            boolean context = false, button = false, dispatch = false;
            int singleton = -1, reg = -1, load = -1;
            for (int p = start; p < end; p += width(p)) {
                int op = data[p] & 255;
                if (op == 0x1f && "Landroid/content/Context;".equals(type(u16(p+2)))) context = true;
                if ((op == 0x1a && u16(p+2) == pair) || (op == 0x1b && u32(p+2) == pair))
                    button = true;
                if (op == 0x2b && !context && !button) dispatch = true;
                if (op == 0x62 && (p == end-6 || (!dispatch && !context))) {
                    int field = fields + 8 * u16(p+2);
                    if (u16(field) != u16(field+2)) continue;
                    singleton = field;
                    load = p;
                    reg = data[p+1] & 255;
                }
                if (op != 0x11) continue;
                if (!context || !button || singleton < 0 || (data[p+1] & 255) != reg) return;
                boolean shared = p != end-2;
                if (shared ? (!dispatch || find(PAIR_SIGNATURE) < 0) : load != p-4) return;
                result.recordPhone(new Phone(name(u16(ref)), string(u32(ref+4)),
                        name(u16(singleton)), string(u32(singleton+4)), shared));
                return;
            }
        }

        Match queryRef(int ref, String info, String getter) {
            int proto = protos + u16(ref+2)*12, args = u32(proto+8);
            if (args == 0 || u32(args) != 3 || !"Ljava/lang/String;".equals(type(u16(args+4)))
                    || !"I".equals(type(u16(args+6))) || !type(u16(args+8)).startsWith("L")
                    || !"Ljava/lang/Object;".equals(type(u32(proto+4)))) return null;
            return new Match(name(u16(ref)), string(u32(ref+4)), name(u16(args+8)), info, getter);
        }

        void inspectCaller(int start, int end, DexMatch result) {
            for (int p = start; p < end; p += width(p)) {
                int op = data[p] & 255;
                if (op != 0x6e && op != 0x74) continue; // invoke-virtual, /range
                int ref = methods + 8 * u16(p+2);
                if (queryRef(ref, null, null) == null || p+8 > end || data[p+6] != 0x0c) continue;
                int reg = data[p+7] & 255;
                for (int q = p+8; q+10 <= end && q <= p+40; q += width(q)) {
                    if ((data[q] & 255) != 0x1f || (data[q+1] & 255) != reg) continue;
                    int call = data[q+4] & 255;
                    if (call != 0x72 && call != 0x78) break; // invoke-interface, /range
                    if (u16(q+8) != reg) break;
                    int target = methods + 8 * u16(q+6);
                    int proto = protos + 12 * u16(target+2);
                    int cast = u16(q+2);
                    if (cast == u16(target) && u32(proto+8) == 0
                            && "Ljava/util/Set;".equals(type(u32(proto+4)))) {
                        result.record(queryRef(ref, name(cast), string(u32(target+4))));
                    }
                    break;
                }
            }
        }

        // Byte sizes of DEX 035..040 instructions and aligned switch/array payloads.
        int width(int p) {
            int op = data[p] & 255;
            if (op == 0 && data[p+1] != 0) {
                int kind = data[p+1], n = u16(p+2);
                if (kind == 1) return 8 + 4*n;
                if (kind == 2) return 4 + 8*n;
                long length = (long) n * u32(p+4);
                if (kind != 3 || length < 0 || length > data.length) throw new IllegalArgumentException();
                return 8 + (int)((length + 1) & ~1L);
            }
            if (op == 0x18) return 10;
            if (op == 0xfa || op == 0xfb) return 8;
            if (op == 3 || op == 6 || op == 9 || op == 0x14 || op == 0x17 || op == 0x1b
                    || (op >= 0x24 && op <= 0x26) || (op >= 0x2a && op <= 0x2c)
                    || (op >= 0x6e && op <= 0x72) || (op >= 0x74 && op <= 0x78)
                    || op == 0xfc || op == 0xfd) return 6;
            if (op == 2 || op == 5 || op == 8 || op == 0x13 || op == 0x15 || op == 0x16
                    || op == 0x19 || op == 0x1a || op == 0x1c || op == 0x1f || op == 0x20
                    || op == 0x22 || op == 0x23 || op == 0x29 || (op >= 0x2d && op <= 0x3d)
                    || (op >= 0x44 && op <= 0x6d) || (op >= 0x90 && op <= 0xaf)
                    || (op >= 0xd0 && op <= 0xe2) || op >= 0xfe) return 4;
            return 2;
        }
    }
}
