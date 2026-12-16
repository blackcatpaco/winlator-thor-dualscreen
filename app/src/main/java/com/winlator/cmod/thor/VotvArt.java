package com.winlator.cmod.thor;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Typeface;
import android.os.Environment;
import android.util.Log;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;

/**
 * Art the VotV panel takes from the player's own copy of the game. Nothing from the game is
 * bundled: on first run we look for the player's VotV-WindowsNoEditor.pak and read a few
 * textures and fonts from it into the app's private storage.
 */
final class VotvArt {
    private static final String TAG = "VotvArt";
    static final String CREATOR_URL = "https://mrdrnose.itch.io/votv";
    private static final String MARKER = "extracted.ok";

    private final File dir;

    VotvArt(Context ctx) {
        dir = new File(ctx.getFilesDir(), "votv-art");
    }

    /** True once the art is in place. A missing key image (e.g. the Map tab's topo map) means extract again. */
    boolean isReady() {
        if (!new File(dir, MARKER).exists()) return false;
        for (String name : VotvArtCore.KEY_IMAGES) if (!new File(dir, name + ".png").exists()) return false;
        return true;
    }

    Bitmap image(String name) {
        File f = new File(dir, name + ".png");
        return f.exists() ? BitmapFactory.decodeFile(f.getAbsolutePath()) : null;
    }

    Typeface font(String name) {
        File f = new File(dir, name);
        if (!f.exists()) return null;
        try {
            return Typeface.createFromFile(f);
        } catch (RuntimeException e) {
            return null;
        }
    }

    void forget() {
        File[] fs = dir.listFiles();
        if (fs != null) for (File f : fs) f.delete();
    }

    /** Extracts from the given pak. Returns a short status line. Run off the main thread. */
    String extractFrom(File pak) {
        dir.mkdirs();
        StringBuilder log = new StringBuilder();
        try {
            int n = VotvArtCore.extract(pak, new VotvArtCore.Sink() {
                @Override public void image(String name, VotvRestyle.Img img) throws IOException {
                    Bitmap b = Bitmap.createBitmap(img.px, img.w, img.h, Bitmap.Config.ARGB_8888);
                    try (FileOutputStream o = new FileOutputStream(new File(dir, name + ".png"))) {
                        b.compress(Bitmap.CompressFormat.PNG, 100, o);
                    }
                }
                @Override public void font(String name, byte[] ttf) throws IOException {
                    try (FileOutputStream o = new FileOutputStream(new File(dir, name))) { o.write(ttf); }
                }
                @Override public void log(String msg) { Log.w(TAG, msg); log.append(msg).append('\n'); }
            });
            if (n == 0) return "Found the game, but couldn't read its art. Using the plain look.";
            new File(dir, MARKER).createNewFile();
            return "Loaded " + n + " pieces of art from your game.";
        } catch (Exception e) {
            Log.w(TAG, "extract failed", e);
            return "Couldn't read the game files: " + e.getMessage();
        }
    }

    /**
     * Looks for the player's pak in shared storage and Winlator's own drives.
     * Breadth-first, a few levels deep, skipping Android/data and hidden folders.
     */
    static File findPak(Context ctx) {
        List<File> roots = new ArrayList<>();
        roots.add(Environment.getExternalStorageDirectory());
        roots.add(new File(ctx.getFilesDir(), "imagefs/home"));
        File[] media = new File("/storage").listFiles();
        if (media != null) for (File m : media) if (!m.getName().equals("self") && !m.getName().equals("emulated")) roots.add(m);
        for (File root : roots) {
            File hit = search(root, 9);
            if (hit != null) return hit;
        }
        return null;
    }

    private static File search(File root, int maxDepth) {
        if (root == null || !root.isDirectory()) return null;
        ArrayDeque<Object[]> q = new ArrayDeque<>();
        q.add(new Object[]{root, 0});
        int visited = 0;
        while (!q.isEmpty() && visited < 20000) {
            Object[] e = q.poll();
            File d = (File) e[0];
            int depth = (Integer) e[1];
            File[] kids = d.listFiles();
            visited++;
            if (kids == null) continue;
            for (File k : kids) {
                String n = k.getName();
                if (k.isFile() && n.equalsIgnoreCase(VotvArtCore.PAK_NAME)) return k;
                if (k.isDirectory() && depth < maxDepth && (!n.startsWith(".") || n.equals(".wine"))
                        && !n.equals("dosdevices") && !(n.equals("data") && d.getName().equals("Android"))
                        && !(n.equals("obb") && d.getName().equals("Android"))) {
                    q.add(new Object[]{k, depth + 1});
                }
            }
        }
        return null;
    }
}
