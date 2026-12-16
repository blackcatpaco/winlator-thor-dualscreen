package com.winlator.cmod.thor;

import java.io.File;
import java.io.IOException;

/** Pulls the panel's art out of the player's own VotV pak. Pure Java so it can be tested off-device. */
final class VotvArtCore {
    interface Sink {
        void image(String name, VotvRestyle.Img img) throws IOException;
        void font(String name, byte[] ttf) throws IOException;
        void log(String msg);
    }

    static final String PAK_NAME = "VotV-WindowsNoEditor.pak";
    /** Images the panel needs; if one is missing after an update or a failed read, extraction runs again. */
    static final String[] KEY_IMAGES = {"map_topo", "red_button", "plate_1", "plate_100"};
    private static final String[][] FONTS = {
            {"FSEX300.ttf", "/content/main/fsex300.ufont"},
            {"ShareTechMono.ttf", "/content/main/sharetechmono-regular.ufont"},
            {"NoteThis.ttf", "/content/main/note_this.ufont"}};

    /** Returns how many items were extracted. Throws only if the pak can't be opened at all. */
    static int extract(File pakFile, Sink sink) throws IOException {
        int n = 0;
        try (VotvPak pak = new VotvPak(pakFile)) {
            for (String[] f : FONTS) {
                try {
                    String key = pak.find(f[1]);
                    if (key == null) { sink.log("missing " + f[1]); continue; }
                    sink.font(f[0], pak.readFile(key));
                    n++;
                } catch (Exception e) { sink.log(f[0] + ": " + e); }
            }
            VotvRestyle.Img pol = texture(pak, "/meshes/deskpanels2/tex_newpolaritygreeble", sink);
            if (pol != null) {
                for (int i = 0; i < VotvRestyle.PLATES.length; i++) {
                    try {
                        sink.image(VotvRestyle.PLATES[i], VotvRestyle.plate(VotvRestyle.crop(pol, VotvRestyle.PLATE_BOXES[i])));
                        n++;
                    } catch (Exception e) { sink.log(VotvRestyle.PLATES[i] + ": " + e); }
                }
            }
            VotvRestyle.Img coords = texture(pak, "/meshes/deskpanels2/tex_coordinatesgreeb", sink);
            if (coords != null) {
                VotvRestyle.Img red = VotvRestyle.redButton(coords);
                if (red != null) { sink.image("red_button", red); n++; }
            }
            VotvRestyle.Img hm = texture(pak, "/textures/misc/heightmap2", sink);
            if (hm != null) {
                try { sink.image("map_topo", VotvRestyle.topo(hm)); n++; }
                catch (Exception | OutOfMemoryError e) { sink.log("map_topo: " + e); }
            }
        }
        return n;
    }

    private static VotvRestyle.Img texture(VotvPak pak, String base, Sink sink) {
        try {
            String uexp = pak.find(base + ".uexp");
            if (uexp == null) { sink.log("missing " + base); return null; }
            String ubulkKey = pak.find(base + ".ubulk");
            byte[] ubulk = ubulkKey != null ? pak.readFile(ubulkKey) : null;
            VotvTexture t = VotvTexture.decode(pak.readFile(uexp), ubulk);
            return new VotvRestyle.Img(t.width, t.height, t.argb);
        } catch (Exception | OutOfMemoryError e) {
            // a big texture can run out of memory while the game is loading; skip it, retry next launch
            sink.log(base + ": " + e);
            return null;
        }
    }
}
