package dev.ghzzz.watchcompat;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;

/** One private, disposable mapping, invalidated on APK or split replacement. */
final class MappingCache {
    private static final int FORMAT = 4;

    static String key(String base, String[] splits) {
        StringBuilder key = new StringBuilder();
        append(key, base);
        if (splits != null) for (String path : splits) append(key, path);
        return key.toString();
    }

    private static void append(StringBuilder key, String path) {
        File file = new File(path);
        key.append(path).append(':').append(file.length()).append(':').append(file.lastModified()).append('\n');
    }

    static DexMatch.Targets read(File file, String key) {
        if (!file.isFile() || file.length() > 65536) return null;
        try (DataInputStream in = new DataInputStream(new BufferedInputStream(new FileInputStream(file)))) {
            if (in.readInt() != FORMAT || !key.equals(in.readUTF())) return null;
            DexMatch.Match nodes = in.readBoolean() ? new DexMatch.Match(in.readUTF(), in.readUTF(),
                    in.readUTF(), in.readUTF(), in.readUTF()) : null;
            DexMatch.Phone phone = in.readBoolean() ? new DexMatch.Phone(in.readUTF(), in.readUTF(),
                    in.readUTF(), in.readUTF(), in.readBoolean()) : null;
            DexMatch.Menu menu = in.readBoolean() ? new DexMatch.Menu(in.readUTF(), in.readUTF(),
                    in.readUTF(), in.readUTF(), in.readUTF(), in.readInt(), in.readUTF(), in.readUTF()) : null;
            return new DexMatch.Targets(nodes, phone, menu);
        } catch (IOException ignored) {
            return null;
        }
    }

    static void write(File file, String key, DexMatch.Targets targets) {
        try (DataOutputStream out = new DataOutputStream(new BufferedOutputStream(new FileOutputStream(file)))) {
            out.writeInt(FORMAT);
            out.writeUTF(key);
            DexMatch.Match match = targets.nodes;
            out.writeBoolean(match != null);
            if (match != null) {
                out.writeUTF(match.owner);
                out.writeUTF(match.method);
                out.writeUTF(match.continuation);
                out.writeUTF(match.info);
                out.writeUTF(match.getter);
            }
            DexMatch.Phone phone = targets.phone;
            out.writeBoolean(phone != null);
            if (phone != null) {
                out.writeUTF(phone.owner);
                out.writeUTF(phone.method);
                out.writeUTF(phone.unit);
                out.writeUTF(phone.field);
                out.writeBoolean(phone.shared);
            }
            DexMatch.Menu menu = targets.menu;
            out.writeBoolean(menu != null);
            if (menu != null) {
                out.writeUTF(menu.item);
                out.writeUTF(menu.list);
                out.writeUTF(menu.add);
                out.writeUTF(menu.renderClass);
                out.writeUTF(menu.render);
                out.writeInt(menu.key);
                out.writeUTF(menu.unit);
                out.writeUTF(menu.field);
            }
        } catch (IOException ignored) {
            // A truncated or absent cache only causes another scan next time.
        }
    }
}
