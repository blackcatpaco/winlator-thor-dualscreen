package com.winlator.cmod.thor;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;

/** Decodes a cooked UE4 Texture2D (.uexp/.ubulk) to ARGB pixels. Supports DXT1, DXT5, BGRA8, G8, G16. */
final class VotvTexture {
    final int width, height;
    final int[] argb;

    private VotvTexture(int w, int h, int[] px) { width = w; height = h; argb = px; }

    static VotvTexture decode(byte[] uexp, byte[] ubulk) {
        int i = indexOf(uexp, "PF_".getBytes(StandardCharsets.US_ASCII));
        if (i < 4) throw new IllegalArgumentException("no pixel format");
        ByteBuffer b = ByteBuffer.wrap(uexp).order(ByteOrder.LITTLE_ENDIAN);
        int len = b.getInt(i - 4);
        String fmt = new String(uexp, i, len - 1, StandardCharsets.US_ASCII);
        int packed = b.getInt(i - 8);
        int o = i - 4 + 4 + len;
        if ((packed & (1 << 31)) != 0) o += 4;
        b.position(o);
        b.getInt();             // first mip
        int mips = b.getInt();
        for (int m = 0; m < mips; m++) {
            b.getInt();         // cooked
            int fl = b.getInt();
            long sod;
            if ((fl & 0x2000) != 0) { b.getLong(); sod = b.getLong(); }
            else { b.getInt(); sod = b.getInt() & 0xffffffffL; }
            long off = b.getLong();
            byte[] data = null;
            if ((fl & 0x20) != 0) {
                // unused
            } else if ((fl & 0x100) != 0) {
                if (ubulk != null && off + sod <= ubulk.length) {
                    data = new byte[(int) sod];
                    System.arraycopy(ubulk, (int) off, data, 0, (int) sod);
                }
            } else if ((fl & 0x1) != 0 && (fl & 0x40) == 0) {
                // stored elsewhere
            } else {
                data = new byte[(int) sod];
                b.get(data);
            }
            int w = b.getInt(), h = b.getInt();
            b.getInt();
            if (data != null) return new VotvTexture(w, h, pixels(fmt, w, h, data));
        }
        throw new IllegalArgumentException("no mip data");
    }

    private static int[] pixels(String fmt, int w, int h, byte[] d) {
        switch (fmt) {
            case "PF_DXT1": return dxt(w, h, d, false);
            case "PF_DXT5": return dxt(w, h, d, true);
            case "PF_B8G8R8A8": {
                int[] p = new int[w * h];
                for (int i = 0; i < p.length; i++) {
                    int bl = d[i * 4] & 255, g = d[i * 4 + 1] & 255, r = d[i * 4 + 2] & 255, a = d[i * 4 + 3] & 255;
                    p[i] = a << 24 | r << 16 | g << 8 | bl;
                }
                return p;
            }
            case "PF_G8": {
                int[] p = new int[w * h];
                for (int i = 0; i < p.length; i++) { int v = d[i] & 255; p[i] = 0xff000000 | v << 16 | v << 8 | v; }
                return p;
            }
            case "PF_G16": {
                int[] p = new int[w * h];
                for (int i = 0; i < p.length; i++) { int v = d[i * 2 + 1] & 255; p[i] = 0xff000000 | v << 16 | v << 8 | v; }
                return p;
            }
            default: throw new IllegalArgumentException("unsupported format " + fmt);
        }
    }

    private static int[] dxt(int w, int h, byte[] d, boolean dxt5) {
        int[] out = new int[w * h];
        int bw = Math.max(1, (w + 3) / 4), bh = Math.max(1, (h + 3) / 4);
        int stride = dxt5 ? 16 : 8;
        int[] col = new int[4];
        int[] alpha = new int[8];
        for (int by = 0; by < bh; by++) for (int bx = 0; bx < bw; bx++) {
            int o = (by * bw + bx) * stride;
            if (o + stride > d.length) continue;
            long abits = 0;
            if (dxt5) {
                int a0 = d[o] & 255, a1 = d[o + 1] & 255;
                alpha[0] = a0; alpha[1] = a1;
                if (a0 > a1) for (int k = 1; k < 7; k++) alpha[k + 1] = ((7 - k) * a0 + k * a1) / 7;
                else { for (int k = 1; k < 5; k++) alpha[k + 1] = ((5 - k) * a0 + k * a1) / 5; alpha[6] = 0; alpha[7] = 255; }
                for (int k = 0; k < 6; k++) abits |= (long) (d[o + 2 + k] & 255) << (8 * k);
                o += 8;
            }
            int c0 = (d[o] & 255) | (d[o + 1] & 255) << 8, c1 = (d[o + 2] & 255) | (d[o + 3] & 255) << 8;
            int[] r = {rgb(c0), rgb(c1)};
            col[0] = r[0]; col[1] = r[1];
            if (c0 > c1 || dxt5) { col[2] = mix(r[0], r[1], 2, 1, 3); col[3] = mix(r[0], r[1], 1, 2, 3); }
            else { col[2] = mix(r[0], r[1], 1, 1, 2); col[3] = 0; }
            int bits = (d[o + 4] & 255) | (d[o + 5] & 255) << 8 | (d[o + 6] & 255) << 16 | (d[o + 7] & 255) << 24;
            for (int py = 0; py < 4; py++) for (int px = 0; px < 4; px++) {
                int x = bx * 4 + px, y = by * 4 + py;
                if (x >= w || y >= h) continue;
                int k = py * 4 + px;
                int ci = (bits >>> (2 * k)) & 3;
                int c = col[ci];
                int a = dxt5 ? alpha[(int) ((abits >>> (3 * k)) & 7)] : (c0 <= c1 && ci == 3 ? 0 : 255);
                out[y * w + x] = (a << 24) | (c & 0xffffff);
            }
        }
        return out;
    }

    private static int rgb(int c) {
        int r = (c >> 11) & 31, g = (c >> 5) & 63, b = c & 31;
        return (r * 255 / 31) << 16 | (g * 255 / 63) << 8 | (b * 255 / 31);
    }

    private static int mix(int a, int b, int wa, int wb, int div) {
        int r = (((a >> 16) & 255) * wa + ((b >> 16) & 255) * wb) / div;
        int g = (((a >> 8) & 255) * wa + ((b >> 8) & 255) * wb) / div;
        int bl = ((a & 255) * wa + (b & 255) * wb) / div;
        return r << 16 | g << 8 | bl;
    }

    private static int indexOf(byte[] h, byte[] n) {
        outer:
        for (int i = 0; i <= h.length - n.length; i++) {
            for (int j = 0; j < n.length; j++) if (h[i + j] != n[j]) continue outer;
            return i;
        }
        return -1;
    }
}
