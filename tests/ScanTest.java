package dev.ghzzz.watchcompat;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;

public final class ScanTest {
    static void require(boolean ok, String scenario) {
        if (!ok) throw new AssertionError(scenario);
        System.out.println("PASS " + scenario);
    }
    static byte[] rename(byte[] src, String oldName, String newName) {
        byte[] pattern = (oldName + "\0").getBytes(StandardCharsets.US_ASCII);
        byte[] changed = (newName + "\0").getBytes(StandardCharsets.US_ASCII);
        if (pattern.length != changed.length) throw new AssertionError("length mismatch");
        byte[] copy = src.clone();
        int found = 0;
        for (int i = 1; i <= copy.length - pattern.length; i++) {
            if (copy[i-1] != oldName.length()) continue;
            int j = 0;
            while (j < pattern.length && pattern[j] == copy[i+j]) j++;
            if (j == pattern.length) {
                System.arraycopy(changed, 0, copy, i, j);
                found++;
            }
        }
        if (found != 1) throw new AssertionError(oldName + " hit " + found);
        return copy;
    }

    public static void main(String[] args) throws Exception {
        if (args.length == 1 || args.length == 2) {
            int[] ids = args.length == 1 ? null : Arrays.stream(args[1].split(",")).mapToInt(Integer::decode).toArray();
            DexMatch.Targets targets = DexMatch.scan(args[0], null, ids);
            System.out.println("Wear query: " + targets.nodes);
            System.out.println("Phone pairing: " + targets.phone);
            System.out.println("Settings: " + targets.menu);
            if (targets.menu != null) System.out.println("Entry key: " + Integer.toHexString(targets.menu.key));
            if (targets.nodes == null) throw new AssertionError("No unique query");
            return;
        }
        File apkm = new File(args[0], "apkm");
        String[] splits = Arrays.stream(apkm.listFiles((dir, name) -> name.startsWith("split_") && name.endsWith(".apk")))
                .map(File::getPath).toArray(String[]::new);
        long start = System.nanoTime();
        int[] ids = {0x7f120124,0x7f120055,0x7f1200f4,0x7f12001e};
        DexMatch.Targets targets = DexMatch.scan(new File(apkm, "base.apk").getPath(), splits, ids);
        DexMatch.Match original = targets.nodes;
        System.out.println("Original: " + original + " with " + splits.length + " splits in "
                + (System.nanoTime() - start) / 1000000 + " ms (desktop JVM)");
        require(original != null && original.toString().equals("ee.c#d(f90.c) -> sb.b#k"), "real sample incl splits");
        File cache = new File(args[2], "mapping");
        String base = new File(apkm, "base.apk").getPath();
        String key = MappingCache.key(base, splits);
        require(targets.phone != null && "a40.b0#invoke -> x80.b0#a (shared)".equals(targets.phone.toString()),
                "real shared button callback");
        System.out.println("Settings: " + targets.menu);
        require(targets.menu != null && targets.menu.key == 0xe9d9bc59, "real settings list");
        MappingCache.write(cache, key, targets);
        require(original.toString().equals(MappingCache.read(cache, key).nodes.toString()), "cache hit");
        require(targets.menu.toString().equals(MappingCache.read(cache,key).menu.toString()), "settings cache");
        DexMatch.Phone phone = new DexMatch.Phone("screen", "button", "unit", "value", true);
        MappingCache.write(cache, key, new DexMatch.Targets(null, phone));
        DexMatch.Targets saved = MappingCache.read(cache,key);
        require(saved.nodes == null && saved.phone.toString().equals(phone.toString()), "independent phone cache");
        require(MappingCache.read(cache, MappingCache.key(args[1], splits)) == null, "base update invalidates cache");
        require(MappingCache.read(cache, MappingCache.key(base, null)) == null, "split update invalidates cache");
        Files.write(cache.toPath(), new byte[]{0,0,0,4});
        require(MappingCache.read(cache, key) == null, "truncated cache ignored");
        byte[] dex = Files.readAllBytes(Paths.get(args[0], "dex_apk_static", "classes.dex"));
        // Reader-only fixtures in memory. No APK is rebuilt or written.
        byte[] renamed = rename(rename(rename(dex, "Lee/c;", "Lee/C;"), "Lf90/c;", "Lf90/C;"), "Lsb/b;", "Lsb/B;");
        DexMatch run = new DexMatch();
        run.accept(renamed);
        require(run.unique() != null && run.unique().toString().equals("ee.C#d(f90.C) -> sb.B#k"), "renamed internal types");
        run.accept(dex);
        require(run.unique() == null, "ambiguous targets skipped");
        run = new DexMatch();
        run.accept(rename(rename(dex, "getCapability(...)", "getCapabilitY(...)"),
                "capability must not be null", "capability must not be nulL"));
        require(run.unique() == null, "unverified definition skipped");
        run = new DexMatch();
        run.accept(rename(rename(dex, "No node with capability ", "No node with capabilitY "),
                "com.google.android.gms.wearable.CAPABILITY_CHANGED", "com.google.android.gms.wearable.CAPABILITY_CHANGEd"));
        require(run.unique() == null, "unverified callers skipped");
        byte[] dex2 = Files.readAllBytes(Paths.get(args[0], "dex_apk_static", "classes2.dex"));
        run = new DexMatch();
        run.accept(rename(rename(dex2, "La40/b0;", "La40/c0;"), "Lx80/b0;", "Lx80/c0;"));
        require(run.targets().phone != null && "a40.c0#invoke -> x80.c0#a (shared)".equals(
                run.targets().phone.toString()), "renamed phone callback and Unit");
        run.accept(dex2);
        require(run.targets().phone == null, "ambiguous phone callbacks skipped");
        run = new DexMatch();
        run.accept(rename(dex2, DexMatch.PAIR_SIGNATURE, DexMatch.PAIR_SIGNATURE.replace("Phone","Ph0ne")));
        require(run.targets().phone == null, "missing shared signature skipped");
        run = new DexMatch();
        run.accept(rename(dex2, "pin_pairing_continue_on_phone_button", "pin_pairing_continue_on_phone_buttoN"));
        require(run.targets().phone == null, "missing button marker skipped");
        try {
            run.accept(Arrays.copyOf(dex, 48));
            throw new AssertionError("truncated input accepted");
        } catch (IOException expected) {
            require(true, "truncated input rejected");
        }
        DexMatch.Targets module = DexMatch.scan(args[1], null);
        require(module.nodes == null && module.phone == null, "ordinary module not matched");
    }
}
