package com.winlator.cmod.thor;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.AssetManager;

import androidx.preference.PreferenceManager;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * Installs the game side of the panel link into the player's own game folder:
 * RE-UE4SS (the open-source UE scripting loader, MIT) plus our ThorLink Lua mod.
 *
 * Layout inside VotV/Binaries/Win64 after install (UE4SS 3.x put everything next to the exe,
 * 4.x keeps it in a ue4ss/ folder; both are handled):
 *   dwmapi.dll                      UE4SS proxy loader (Wine needs WINEDLLOVERRIDES=dwmapi=n,b)
 *   ue4ss/UE4SS.dll, UE4SS-settings.ini, Mods/
 *   ue4ss/Mods/ThorLink/            our mod: Scripts/main.lua, enabled.txt, link/ (state.json, cmd.txt)
 *
 * If the player already has UE4SS (Thunderstore or manual install), only the mod is added and
 * their loader is left alone. Turning the link off removes exactly what this class installed.
 */
public final class ThorLink {
    public static final String PREF_ENABLED = "votv_link";
    static final String UE4SS_VERSION = "v4.0.0";
    static final String UE4SS_URL =
            "https://github.com/UE4SS-RE/RE-UE4SS/releases/download/" + UE4SS_VERSION + "/UE4SS_" + UE4SS_VERSION + ".zip";
    /** Bundled by CI when available; otherwise fetched once from GitHub into the app's files. */
    static final String ASSET_UE4SS = "thor/link/ue4ss.zip";
    static final String ASSET_MOD = "thor/link/ThorLink";
    static final String MOD_NAME = "ThorLink";
    /** Second mod: controller buttons in the game's key prompts (VotvGamepad.PREF_PROMPTS). */
    static final String ASSET_BUTTONS = "thor/link/ThorButtons";
    static final String BUTTONS_NAME = "ThorButtons";
    static final String MARKER = "thorlink-installed-ue4ss.txt";
    static final String DLL_OVERRIDE = "dwmapi=n,b";

    private ThorLink() {}

    public static boolean isEnabled(Context ctx) {
        return PreferenceManager.getDefaultSharedPreferences(ctx).getBoolean(PREF_ENABLED, false);
    }

    static void setEnabled(Context ctx, boolean on) {
        PreferenceManager.getDefaultSharedPreferences(ctx).edit().putBoolean(PREF_ENABLED, on).apply();
    }

    /**
     * First step after any crash: if the game link was on, turn it off before the fallback ladder
     * touches graphics or CPU settings. UE4SS hooks native code, so it is the likeliest new cause
     * under Box64/FEX. The next PLAY's sync() removes what we installed. Returns what changed, or
     * null when the link was already off.
     */
    static String offAfterCrash(Context ctx) {
        boolean link = isEnabled(ctx), prompts = VotvGamepad.promptsEnabled(ctx);
        if (!link && !prompts) return null;
        if (link) setEnabled(ctx, false);
        if (prompts) PreferenceManager.getDefaultSharedPreferences(ctx).edit().putInt(VotvGamepad.PREF_PROMPTS, 0).apply();
        String what = link && prompts ? "Game link and button prompts" : link ? "Game link" : "Button prompts";
        return what + " turned off (you can turn " + (link && prompts ? "them" : "it") + " back on in Settings)";
    }

    /** UE4SS is needed for the game link or for controller button prompts. */
    public static boolean needsLoader(Context ctx) {
        return isEnabled(ctx) || VotvGamepad.promptsEnabled(ctx);
    }

    static File win64(File gameDir) {
        return new File(gameDir, "VotV/Binaries/Win64");
    }

    /** Where UE4SS.dll lives: Win64/ue4ss (4.x) or Win64 itself (3.x / shimloader-style installs). */
    static File ue4ssHome(File gameDir) {
        File w = win64(gameDir);
        File nested = new File(w, "ue4ss");
        if (new File(nested, "UE4SS.dll").isFile()) return nested;
        if (new File(w, "UE4SS.dll").isFile()) return w;
        return nested;
    }

    /** The link folder the panel reads and writes, or null if the game folder isn't set. */
    public static File linkDir(Context ctx) {
        File game = new VotvGame(ctx).gameDir();
        if (game == null) return null;
        return new File(ue4ssHome(game), "Mods/" + MOD_NAME + "/link");
    }

    static boolean hasLoader(File gameDir) {
        File w = win64(gameDir);
        return new File(w, "dwmapi.dll").isFile()
                && (new File(w, "ue4ss/UE4SS.dll").isFile() || new File(w, "UE4SS.dll").isFile());
    }

    // ------------------------------------------------------------------ install / remove

    /** Brings the game folder in line with the setting. Call off the main thread before launch. */
    static String sync(Context ctx) {
        File game = new VotvGame(ctx).gameDir();
        if (game == null) return "No game folder.";
        try {
            if (needsLoader(ctx)) return install(ctx, game, isEnabled(ctx), VotvGamepad.promptsEnabled(ctx));
            uninstall(game);
            return null;
        } catch (Exception e) {
            return "Panel link setup failed: " + e.getMessage();
        }
    }

    static String install(Context ctx, File game, boolean link, boolean prompts) throws IOException {
        File w = win64(game);
        if (!w.isDirectory()) throw new IOException("Win64 folder not found");
        if (!hasLoader(game)) {
            File zip = ue4ssZip(ctx);
            unzip(zip, w);
            Files.write(new File(w, MARKER).toPath(),
                    ("Installed by the VotV Thor launcher (panel link). UE4SS " + UE4SS_VERSION
                            + ". Turn the panel link off in the launcher to remove it.\n").getBytes(StandardCharsets.UTF_8));
            quietSettings(ue4ssHome(game));
        }
        File mods = new File(ue4ssHome(game), "Mods");
        File mod = new File(mods, MOD_NAME);
        if (link) {
            copyAssetDir(ctx.getAssets(), ASSET_MOD, mod);
            File dir = new File(mod, "link");
            if (!dir.isDirectory() && !dir.mkdirs()) throw new IOException("can't create " + dir);
            // A fresh session: no stale commands or state from the last run.
            new File(dir, "cmd.txt").delete();
            new File(dir, "state.json").delete();
        } else {
            deleteTree(mod);
        }
        File buttons = new File(mods, BUTTONS_NAME);
        if (prompts) {
            copyAssetDir(ctx.getAssets(), ASSET_BUTTONS, buttons);
            Files.write(new File(buttons, "buttons.txt").toPath(), buttonsFile().getBytes(StandardCharsets.UTF_8));
        } else {
            deleteTree(buttons);
        }
        return null;
    }

    /** The controller layout as the ThorButtons mod reads it: "UE key name<TAB>label" lines. */
    static String buttonsFile() {
        StringBuilder sb = new StringBuilder("# Written by the VotV Dual Screen launcher from its controller layout.\n");
        for (java.util.Map.Entry<String, String> e : VotvGamepad.promptLabels().entrySet())
            sb.append(e.getKey()).append('\t').append(e.getValue()).append('\n');
        return sb.toString();
    }

    static void uninstall(File game) {
        File home = ue4ssHome(game);
        deleteTree(new File(home, "Mods/" + MOD_NAME));
        deleteTree(new File(home, "Mods/" + BUTTONS_NAME));
        File w = win64(game);
        File marker = new File(w, MARKER);
        if (!marker.isFile()) return;   // the player's own UE4SS: leave it alone
        new File(w, "dwmapi.dll").delete();
        File nested = new File(w, "ue4ss");
        if (nested.isDirectory()) deleteTree(nested);
        else {
            new File(w, "UE4SS.dll").delete();
            new File(w, "UE4SS-settings.ini").delete();
            deleteTree(new File(w, "Mods"));
        }
        marker.delete();
    }

    /** No extra console or GUI windows under Wine: they would steal focus from the game. */
    static void quietSettings(File home) throws IOException {
        File ini = new File(home, "UE4SS-settings.ini");
        if (!ini.isFile()) return;
        String s = new String(Files.readAllBytes(ini.toPath()), StandardCharsets.UTF_8);
        s = setIni(s, "ConsoleEnabled", "0");
        s = setIni(s, "GuiConsoleEnabled", "0");
        s = setIni(s, "GuiConsoleVisible", "0");
        Files.write(ini.toPath(), s.getBytes(StandardCharsets.UTF_8));
    }

    static String setIni(String ini, String key, String value) {
        java.util.regex.Pattern p = java.util.regex.Pattern.compile("(?m)^(\\s*" + key + "\\s*=).*$");
        java.util.regex.Matcher m = p.matcher(ini);
        if (m.find()) return m.replaceAll("$1 " + value);
        return ini;
    }

    /** WINEDLLOVERRIDES with dwmapi=n,b added (link on) or removed (link off). */
    static String envWithOverride(String env, boolean on) {
        StringBuilder sb = new StringBuilder();
        String overrides = null;
        for (String part : env.split(" ")) {
            if (part.isEmpty()) continue;
            if (part.startsWith("WINEDLLOVERRIDES=")) { overrides = part.substring("WINEDLLOVERRIDES=".length()); continue; }
            if (sb.length() > 0) sb.append(' ');
            sb.append(part);
        }
        StringBuilder ov = new StringBuilder();
        if (overrides != null) {
            for (String o : overrides.replace("\"", "").split(";")) {
                if (o.isEmpty() || o.startsWith("dwmapi=")) continue;
                if (ov.length() > 0) ov.append(';');
                ov.append(o);
            }
        }
        if (on) { if (ov.length() > 0) ov.append(';'); ov.append(DLL_OVERRIDE); }
        if (ov.length() > 0) { if (sb.length() > 0) sb.append(' '); sb.append("WINEDLLOVERRIDES=").append(ov); }
        return sb.toString();
    }

    // ------------------------------------------------------------------ files

    static File ue4ssZip(Context ctx) throws IOException {
        File cached = new File(ctx.getFilesDir(), "thor/ue4ss-" + UE4SS_VERSION + ".zip");
        if (cached.isFile() && cached.length() > 0) return cached;
        cached.getParentFile().mkdirs();
        File tmp = new File(cached.getPath() + ".part");
        try (InputStream in = ctx.getAssets().open(ASSET_UE4SS); OutputStream out = new FileOutputStream(tmp)) {
            copy(in, out);
        } catch (IOException notBundled) {
            HttpURLConnection c = (HttpURLConnection) new URL(UE4SS_URL).openConnection();
            c.setInstanceFollowRedirects(true);
            c.setConnectTimeout(15000);
            c.setReadTimeout(30000);
            if (c.getResponseCode() != 200) throw new IOException("UE4SS download failed (HTTP " + c.getResponseCode() + ")");
            try (InputStream in = c.getInputStream(); OutputStream out = new FileOutputStream(tmp)) {
                copy(in, out);
            } finally {
                c.disconnect();
            }
        }
        if (!tmp.renameTo(cached)) throw new IOException("can't save " + cached);
        return cached;
    }

    static void unzip(File zip, File dest) throws IOException {
        String root = dest.getCanonicalPath() + File.separator;
        try (ZipInputStream z = new ZipInputStream(new java.io.FileInputStream(zip))) {
            ZipEntry e;
            while ((e = z.getNextEntry()) != null) {
                File out = new File(dest, e.getName());
                if (!out.getCanonicalPath().startsWith(root)) throw new IOException("bad zip entry " + e.getName());
                if (e.isDirectory()) { out.mkdirs(); continue; }
                out.getParentFile().mkdirs();
                try (OutputStream o = new FileOutputStream(out)) { copy(z, o); }
            }
        }
    }

    static void copyAssetDir(AssetManager am, String from, File to) throws IOException {
        String[] list = am.list(from);
        if (list == null || list.length == 0) {
            to.getParentFile().mkdirs();
            try (InputStream in = am.open(from); OutputStream out = new FileOutputStream(to)) { copy(in, out); }
            return;
        }
        to.mkdirs();
        for (String n : list) copyAssetDir(am, from + "/" + n, new File(to, n));
    }

    static void copy(InputStream in, OutputStream out) throws IOException {
        byte[] buf = new byte[64 * 1024];
        int n;
        while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
    }

    static void deleteTree(File f) {
        if (f == null || !f.exists()) return;
        File[] kids = f.listFiles();
        if (kids != null) for (File k : kids) deleteTree(k);
        f.delete();
    }
}
