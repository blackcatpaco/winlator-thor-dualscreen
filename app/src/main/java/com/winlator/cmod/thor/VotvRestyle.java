package com.winlator.cmod.thor;

/**
 * Turns textures read from the player's game into the panel's look: plates re-tinted to the
 * gunmetal ramp and pixelated, the red press button, and a banded topo map from the heightmap.
 * Pure Java on ARGB int arrays.
 */
final class VotvRestyle {
    static final class Img {
        final int w, h;
        final int[] px;
        Img(int w, int h, int[] px) { this.w = w; this.h = h; this.px = px; }
    }

    /** Crop boxes in the 512x512 tex_newpolaritygreeble (x0, y0, x1, y1). */
    static final String[] PLATES = {"plate_1", "plate_5", "plate_15", "plate_10", "plate_100", "plate_freq", "plate_pol"};
    static final int[][] PLATE_BOXES = {
            {258, 387, 315, 446}, {317, 387, 376, 446}, {378, 387, 440, 446},
            {317, 450, 376, 508}, {378, 450, 440, 508}, {442, 372, 508, 440}, {442, 442, 508, 508}};

    private static final int[][] RAMP = {{13, 15, 16}, {36, 39, 42}, {58, 63, 66}, {120, 116, 104}, {169, 164, 147}, {232, 226, 208}};
    private static final int[][] TOPO = {{6, 20, 12}, {9, 30, 18}, {12, 40, 23}, {15, 50, 28}, {19, 60, 34}, {23, 70, 40},
            {27, 80, 46}, {31, 90, 52}, {35, 100, 58}, {39, 110, 64}, {43, 120, 70}};

    static Img crop(Img src, int[] box512) {
        float s = src.w / 512f;
        int x0 = Math.round(box512[0] * s), y0 = Math.round(box512[1] * s);
        int x1 = Math.round(box512[2] * s), y1 = Math.round(box512[3] * s);
        int w = Math.max(1, x1 - x0), h = Math.max(1, y1 - y0);
        int[] p = new int[w * h];
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) {
            int sx = Math.min(src.w - 1, x0 + x), sy = Math.min(src.h - 1, y0 + y);
            p[y * w + x] = src.px[sy * src.w + sx];
        }
        return new Img(w, h, p);
    }

    static Img resizeBilinear(Img s, int w, int h) {
        int[] p = new int[w * h];
        for (int y = 0; y < h; y++) {
            float fy = Math.max(0, (y + 0.5f) * s.h / h - 0.5f);
            int y0 = Math.min(s.h - 1, (int) fy), y1 = Math.min(s.h - 1, y0 + 1);
            float ty = fy - y0;
            for (int x = 0; x < w; x++) {
                float fx = Math.max(0, (x + 0.5f) * s.w / w - 0.5f);
                int x0 = Math.min(s.w - 1, (int) fx), x1 = Math.min(s.w - 1, x0 + 1);
                float tx = fx - x0;
                int c = 0;
                for (int sh = 0; sh <= 24; sh += 8) {
                    float a = ch(s.px[y0 * s.w + x0], sh) * (1 - tx) + ch(s.px[y0 * s.w + x1], sh) * tx;
                    float b = ch(s.px[y1 * s.w + x0], sh) * (1 - tx) + ch(s.px[y1 * s.w + x1], sh) * tx;
                    c |= (Math.round(a * (1 - ty) + b * ty) & 255) << sh;
                }
                p[y * w + x] = c;
            }
        }
        return new Img(w, h, p);
    }

    static Img resizeNearest(Img s, int w, int h) {
        int[] p = new int[w * h];
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) p[y * w + x] = s.px[(y * s.h / h) * s.w + (x * s.w / w)];
        return new Img(w, h, p);
    }

    private static int ch(int c, int sh) { return (c >>> sh) & 255; }

    private static float luma(int c) {
        return (0.299f * ch(c, 16) + 0.587f * ch(c, 8) + 0.114f * ch(c, 0)) / 255f;
    }

    /** Grey, shrink to ~21 px, quantise to the gunmetal ramp, blow up 4x with hard pixels. */
    static Img plate(Img src) {
        int px = 4;
        int m = Math.max(src.w, src.h);
        int sw = Math.max(1, src.w * 84 / m / px), sh = Math.max(1, src.h * 84 / m / px);
        Img sm = resizeBilinear(src, sw, sh);
        int[] o = new int[sw * sh];
        for (int i = 0; i < o.length; i++) {
            float a = Math.max(0, Math.min(1, (luma(sm.px[i]) - 0.15f) / 0.75f));
            int[] r = RAMP[Math.round(a * (RAMP.length - 1))];
            o[i] = 0xff000000 | r[0] << 16 | r[1] << 8 | r[2];
        }
        return resizeNearest(new Img(sw, sh, o), sw * px, sh * px);
    }

    /** Red press button: centre on the red blob in the top-left of tex_coordinatesgreeb. */
    static Img redButton(Img src) {
        int lim = Math.round(200 * src.w / 512f);
        long sx = 0, sy = 0, n = 0;
        int minX = Integer.MAX_VALUE, maxX = 0, minY = Integer.MAX_VALUE, maxY = 0;
        for (int y = 0; y < Math.min(lim, src.h); y++) for (int x = 0; x < Math.min(lim, src.w); x++) {
            int c = src.px[y * src.w + x];
            if (ch(c, 16) > 150 && ch(c, 8) < 80 && ch(c, 0) < 80) {
                sx += x; sy += y; n++;
                minX = Math.min(minX, x); maxX = Math.max(maxX, x); minY = Math.min(minY, y); maxY = Math.max(maxY, y);
            }
        }
        if (n == 0) return null;
        int cx = (int) (sx / n), cy = (int) (sy / n), rad = Math.max(maxY - minY, maxX - minX) / 2 + 4;
        int[] p = new int[4 * rad * rad];
        for (int y = 0; y < 2 * rad; y++) for (int x = 0; x < 2 * rad; x++) {
            int X = Math.max(0, Math.min(src.w - 1, cx - rad + x)), Y = Math.max(0, Math.min(src.h - 1, cy - rad + y));
            p[y * 2 * rad + x] = src.px[Y * src.w + X];
        }
        Img b = resizeNearest(resizeBilinear(new Img(2 * rad, 2 * rad, p), 24, 24), 96, 96);
        for (int y = 0; y < 96; y++) for (int x = 0; x < 96; x++) {
            float dx = x - 47.5f, dy = y - 47.5f;
            int i = y * 96 + x;
            b.px[i] = (dx * dx + dy * dy <= 48 * 48) ? (b.px[i] | 0xff000000) : 0;
        }
        return b;
    }

    /** Banded phosphor-green topo map from the heightmap. */
    static Img topo(Img height) {
        Img s = resizeBilinear(height, 220, 220);
        int[] band = new int[220 * 220];
        for (int i = 0; i < band.length; i++) band[i] = Math.min(10, Math.round(luma(s.px[i]) * 255) / 24);
        int[] o = new int[band.length];
        for (int y = 0; y < 220; y++) for (int x = 0; x < 220; x++) {
            int i = y * 220 + x, b = band[i];
            boolean edge = (y > 0 && band[i - 220] != b) || (x > 0 && band[i - 1] != b);
            int[] c = edge ? new int[]{60, 170, 105} : TOPO[b];
            o[i] = 0xff000000 | c[0] << 16 | c[1] << 8 | c[2];
        }
        return resizeNearest(new Img(220, 220, o), 880, 880);
    }
}
