package com.winlator.cmod.thor;

import java.io.Closeable;
import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

/**
 * Minimal reader for the player's own Unreal 4.27 .pak (version 11, uncompressed entries,
 * unencrypted index). Used only to read a few UI textures and fonts from a copy of the game
 * the player already has; nothing from the game ships with the app.
 */
final class VotvPak implements Closeable {
    private final RandomAccessFile f;
    private final Map<String, long[]> entries = new HashMap<>(); // lower-case path -> {offset, size}

    VotvPak(File file) throws IOException {
        f = new RandomAccessFile(file, "r");
        long size = f.length();
        ByteBuffer foot = read(size - 221, 221);
        foot.position(17);
        int magic = foot.getInt();
        int version = foot.getInt();
        long indexOffset = foot.getLong();
        long indexSize = foot.getLong();
        if (magic != 0x5A6F12E1) throw new IOException("Not an Unreal pak file");
        if (version < 10) throw new IOException("Unsupported pak version " + version);
        ByteBuffer idx = read(indexOffset, (int) indexSize);
        String mount = fstr(idx);
        idx.getInt();             // file count
        idx.getLong();            // path hash seed
        if (idx.getInt() != 0) idx.position(idx.position() + 36); // path hash index
        if (idx.getInt() == 0) throw new IOException("Pak has no full directory index");
        long fdOff = idx.getLong();
        long fdSize = idx.getLong();
        idx.position(idx.position() + 20); // hash
        int encSize = idx.getInt();
        byte[] enc = new byte[encSize];
        idx.get(enc);
        ByteBuffer encoded = ByteBuffer.wrap(enc).order(ByteOrder.LITTLE_ENDIAN);

        ByteBuffer d = read(fdOff, (int) fdSize);
        int dirs = d.getInt();
        for (int i = 0; i < dirs; i++) {
            String dir = fstr(d);
            int files = d.getInt();
            for (int j = 0; j < files; j++) {
                String name = fstr(d);
                int eo = d.getInt();
                if (eo < 0) continue;
                encoded.position(eo);
                int flags = encoded.getInt();
                long off = (flags & (1 << 31)) != 0 ? (encoded.getInt() & 0xffffffffL) : encoded.getLong();
                long usz = (flags & (1 << 30)) != 0 ? (encoded.getInt() & 0xffffffffL) : encoded.getLong();
                if (((flags >>> 23) & 0x3f) != 0) continue; // compressed entries are not needed here
                entries.put((mount + dir + name).toLowerCase(java.util.Locale.ROOT), new long[]{off, usz});
            }
        }
    }

    private ByteBuffer read(long pos, int len) throws IOException {
        byte[] b = new byte[len];
        f.seek(pos);
        f.readFully(b);
        return ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN);
    }

    private static String fstr(ByteBuffer b) {
        int n = b.getInt();
        if (n == 0) return "";
        if (n < 0) {
            byte[] s = new byte[-n * 2];
            b.get(s);
            return new String(s, StandardCharsets.UTF_16LE).replace("\0", "");
        }
        byte[] s = new byte[n];
        b.get(s);
        return new String(s, StandardCharsets.ISO_8859_1).replace("\0", "");
    }

    /** Finds a file whose path ends with the given suffix (case-insensitive). */
    String find(String suffix) {
        String s = suffix.toLowerCase(java.util.Locale.ROOT);
        for (String k : entries.keySet()) if (k.endsWith(s)) return k;
        return null;
    }

    byte[] readFile(String key) throws IOException {
        long[] e = entries.get(key);
        if (e == null) return null;
        // skip the in-data FPakEntry header (v11): offset, size, usize, method, hash, flags, block size
        ByteBuffer b = read(e[0] + 8 + 8 + 8 + 4 + 20 + 1 + 4, (int) e[1]);
        return b.array();
    }

    @Override public void close() throws IOException { f.close(); }
}
