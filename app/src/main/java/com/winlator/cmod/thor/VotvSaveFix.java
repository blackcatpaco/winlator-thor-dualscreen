package com.winlator.cmod.thor;

import android.util.Log;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.zip.Deflater;
import java.util.zip.Inflater;

/**
 * Compatibility fixes applied to the player's own VotV settings save before launch.
 *
 * Found by running the real game under Wine + DXVK: when settings.sav has a resolution
 * scale below 100% (the "Very low" preset stores 75), the next launch hangs right after
 * the start-up warning and UE gives up with "GameThread timed out waiting for RenderThread".
 * With the same save at 100% the game boots normally. Output resolution is set by the
 * launcher (-ResX/-ResY), so 100% scale loses nothing there.
 *
 * settings.sav is a GVAS save wrapped in UE's compressed-file format: a 48-byte header
 * (tag, chunk size, compressed size, uncompressed size, then the same pair again for the
 * single chunk) followed by one zlib stream.
 */
final class VotvSaveFix {
    private static final String TAG = "VotvSaveFix";
    private static final long PACKAGE_TAG = 0x9E2A83C1L;

    private VotvSaveFix() {}

    /** Returns a short note of what was changed, or null if nothing needed changing. */
    static String apply(File savedDir) {
        File f = new File(savedDir, "settings.sav");
        if (!f.isFile()) return null;
        try {
            byte[] file = Files.readAllBytes(f.toPath());
            byte[] raw = unpack(file);
            if (raw == null) return null;
            int old = byteProperty(raw, "sg_resolution");
            if (old < 0 || old >= 100) return null;
            setByteProperty(raw, "sg_resolution", 100);
            File bak = new File(savedDir, "settings.sav.thor-backup");
            if (!bak.exists()) Files.copy(f.toPath(), bak.toPath());
            File tmp = new File(savedDir, "settings.sav.tmp");
            try (FileOutputStream o = new FileOutputStream(tmp)) { o.write(pack(raw)); }
            if (!tmp.renameTo(f)) { f.delete(); if (!tmp.renameTo(f)) return null; }
            String note = "Resolution scale " + old + "% -> 100% (below 100% hangs the game at start under Wine)";
            Log.i(TAG, note);
            return note;
        } catch (Throwable t) {
            Log.w(TAG, "settings.sav fix skipped", t);
            return null;
        }
    }

    // ------------------------------------------------------------ container format
    static byte[] unpack(byte[] file) throws Exception {
        if (file.length < 48) return null;
        ByteBuffer b = ByteBuffer.wrap(file).order(ByteOrder.LITTLE_ENDIAN);
        if ((b.getLong(0) & 0xFFFFFFFFL) != PACKAGE_TAG) return null;
        long comp = b.getLong(16), size = b.getLong(24);
        // Only the single-chunk layout VotV writes for its small settings file.
        if (size <= 0 || size > b.getLong(8) || comp != file.length - 48) return null;
        Inflater inf = new Inflater();
        inf.setInput(file, 48, (int) comp);
        byte[] out = new byte[(int) size];
        int n = inf.inflate(out);
        inf.end();
        return n == size ? out : null;
    }

    static byte[] pack(byte[] raw) {
        Deflater def = new Deflater();
        def.setInput(raw);
        def.finish();
        ByteArrayOutputStream z = new ByteArrayOutputStream();
        byte[] buf = new byte[4096];
        while (!def.finished()) z.write(buf, 0, def.deflate(buf));
        def.end();
        byte[] c = z.toByteArray();
        ByteBuffer h = ByteBuffer.allocate(48).order(ByteOrder.LITTLE_ENDIAN);
        h.putLong(PACKAGE_TAG).putLong(0x20000).putLong(c.length).putLong(raw.length)
         .putLong(c.length).putLong(raw.length);
        byte[] out = new byte[48 + c.length];
        System.arraycopy(h.array(), 0, out, 0, 48);
        System.arraycopy(c, 0, out, 48, c.length);
        return out;
    }

    // ------------------------------------------------------------ GVAS properties
    /** Offset of the value byte of a ByteProperty with no enum ("None"), or -1. */
    private static int valueOffset(byte[] d, String name) {
        byte[] key = fstring(name), type = fstring("ByteProperty"), none = fstring("None");
        int i = indexOf(d, key);
        if (i < 0) return -1;
        int p = i + key.length;
        if (!startsWith(d, p, type)) return -1;
        p += type.length + 8;            // type, int64 size
        if (!startsWith(d, p, none)) return -1;
        p += none.length + 1;            // enum name, has-guid byte
        return p < d.length ? p : -1;
    }

    static int byteProperty(byte[] d, String name) {
        int p = valueOffset(d, name);
        return p < 0 ? -1 : d[p] & 0xFF;
    }

    static void setByteProperty(byte[] d, String name, int value) {
        int p = valueOffset(d, name);
        if (p >= 0) d[p] = (byte) value;
    }

    private static byte[] fstring(String s) {
        byte[] a = s.getBytes(StandardCharsets.US_ASCII);
        ByteBuffer b = ByteBuffer.allocate(4 + a.length + 1).order(ByteOrder.LITTLE_ENDIAN);
        b.putInt(a.length + 1).put(a).put((byte) 0);
        return b.array();
    }

    private static boolean startsWith(byte[] d, int p, byte[] s) {
        if (p < 0 || p + s.length > d.length) return false;
        for (int k = 0; k < s.length; k++) if (d[p + k] != s[k]) return false;
        return true;
    }

    private static int indexOf(byte[] d, byte[] s) {
        for (int i = 0; i + s.length <= d.length; i++) if (startsWith(d, i, s)) return i;
        return -1;
    }
}
