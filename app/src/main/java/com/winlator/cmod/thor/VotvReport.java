package com.winlator.cmod.thor;

import android.os.Build;
import android.os.Environment;

import com.winlator.cmod.container.Container;
import com.winlator.cmod.xenvironment.ImageFs;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * Collects what's needed to diagnose a game crash: Unreal's own log and crash folders
 * (from the game's Wine prefix), the game's config files and the settings this launcher used.
 * Nothing from the game's install folder is copied.
 */
final class VotvReport {
    private VotvReport() {}

    /** %LOCALAPPDATA%\VotV\Saved inside the container. */
    static File savedDir(Container c) {
        return new File(c.getRootDir(), ".wine/drive_c/users/" + ImageFs.USER + "/AppData/Local/VotV/Saved");
    }

    /** Newest crash folder Unreal wrote after {@code since} (ms), or null. */
    static File newestCrash(Container c, long since) {
        File[] dirs = new File(savedDir(c), "Crashes").listFiles(File::isDirectory);
        File best = null;
        if (dirs != null) for (File d : dirs) {
            if (d.lastModified() >= since && (best == null || d.lastModified() > best.lastModified())) best = d;
        }
        return best;
    }

    /** True when Unreal wrote a crash folder or a fatal log line after {@code since}. */
    static boolean crashedSince(Container c, long since) {
        if (since == 0) return false;
        if (newestCrash(c, since) != null) return true;
        File log = new File(savedDir(c), "Logs/VotV.log");
        return log.isFile() && log.lastModified() >= since && fatalLine(c) != null;
    }

    /**
     * The Windows module the last fatal exception happened in, from Wine's +seh trace in Winlator's
     * process log of the run that started at {@code since} (needs the Diagnostic log setting).
     * Returns e.g. "DSOUND.dll", or null when unknown.
     */
    static String crashModule(long since) {
        File[] logs = new File(com.winlator.cmod.SettingsFragment.DEFAULT_WINLATOR_PATH, "logs").listFiles();
        File newest = null;
        if (logs != null) for (File f : logs) {
            if (f.isFile() && f.lastModified() >= since && (newest == null || f.lastModified() > newest.lastModified())) newest = f;
        }
        if (newest == null) return null;
        String module = null;
        boolean afterException = false;
        try (BufferedReader r = new BufferedReader(new FileReader(newest))) {
            String line;
            while ((line = r.readLine()) != null) {
                if (line.contains("backtrace: --- Exception 0xc")) { afterException = true; continue; }
                if (afterException && line.contains("virtual_unwind backtrace:")) {
                    int a = line.indexOf("L\""), b = a < 0 ? -1 : line.indexOf('"', a + 2);
                    if (b > a) module = line.substring(a + 2, b);
                    afterException = false;
                }
            }
        } catch (IOException ignored) {}
        return module;
    }

    static boolean isAudioModule(String module) {
        if (module == null) return false;
        String m = module.toLowerCase(Locale.ROOT);
        return m.startsWith("dsound") || m.startsWith("xaudio") || m.startsWith("mmdevapi") || m.startsWith("audioses")
                || m.startsWith("winealsa") || m.startsWith("winepulse") || m.startsWith("faudio") || m.startsWith("x3daudio");
    }

    /** Scans the end of VotV.log for Unreal's fatal error line. */
    static String fatalLine(Container c) {
        // Shipping builds write no VotV.log; the crash folder's context has the error message.
        File crash = newestCrash(c, 0);
        if (crash != null) {
            File ctx = new File(crash, "CrashContext.runtime-xml");
            try {
                String x = new String(java.nio.file.Files.readAllBytes(ctx.toPath()), java.nio.charset.StandardCharsets.UTF_8);
                int a = x.indexOf("<ErrorMessage>"), b = x.indexOf("</ErrorMessage>");
                if (a >= 0 && b > a) {
                    String m = x.substring(a + 14, b).trim();
                    if (!m.isEmpty()) return m.length() > 300 ? m.substring(0, 300) : m;
                }
            } catch (IOException ignored) {}
        }
        File log = new File(savedDir(c), "Logs/VotV.log");
        if (!log.isFile()) return null;
        try (java.io.RandomAccessFile f = new java.io.RandomAccessFile(log, "r")) {
            long len = f.length();
            long start = Math.max(0, len - 64 * 1024);
            byte[] buf = new byte[(int) (len - start)];
            f.seek(start);
            f.readFully(buf);
            String[] lines = new String(buf, java.nio.charset.StandardCharsets.UTF_8).split("\n");
            String found = null;
            for (String l : lines) {
                if (l.contains("Fatal error") || l.contains("Assertion failed") || l.contains("LogWindows: Error")
                        || l.contains("Out of video memory") || l.contains("Unhandled Exception")) {
                    found = l.trim();
                    if (found.length() > 300) found = found.substring(0, 300);
                }
            }
            return found;
        } catch (IOException e) {
            return null;
        }
    }

    /** Writes a zip to Download/VotV-Thor and returns it. */
    static File save(VotvGame game, Container c) throws IOException {
        File outDir = new File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "VotV-Thor");
        if (!outDir.isDirectory() && !outDir.mkdirs()) throw new IOException("Can't create " + outDir);
        String stamp = new SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(new Date());
        File zip = new File(outDir, "votv-crash-report-" + stamp + ".zip");
        File saved = savedDir(c);
        try (ZipOutputStream z = new ZipOutputStream(new FileOutputStream(zip))) {
            StringBuilder info = new StringBuilder();
            info.append("device: ").append(Build.MANUFACTURER).append(' ').append(Build.MODEL)
                    .append(" (Android ").append(Build.VERSION.RELEASE).append(", ").append(Build.VERSION.SDK_INT >= 31 ? Build.SOC_MODEL : Build.HARDWARE).append(")\n");
            info.append("game: ").append(game.versionLabel()).append('\n');
            info.append("launch args: ").append(game.launchArgs()).append('\n');
            info.append("screen: ").append(c.getScreenSize()).append('\n');
            info.append("wine: ").append(c.getWineVersion()).append('\n');
            info.append("emulator: ").append(c.getEmulator()).append(" fex=").append(c.getFEXCorePreset())
                    .append(" box64=").append(c.getBox64Preset()).append('\n');
            info.append("dxwrapper: ").append(c.getDXWrapper()).append(" | ").append(c.getDXWrapperConfig()).append('\n');
            info.append("graphics: ").append(c.getGraphicsDriver()).append(" | ").append(c.getGraphicsDriverConfig()).append('\n');
            info.append("env: ").append(c.getEnvVars()).append('\n');
            String fatal = fatalLine(c);
            if (fatal != null) info.append("fatal: ").append(fatal).append('\n');
            String module = crashModule(since0(game));
            if (module != null) info.append("crash module: ").append(module).append('\n');
            info.append("audio: ").append(c.getAudioDriver()).append('\n');
            String saveFix = game.prefs.getString(VotvGame.PREF_SAVE_FIX, null);
            if (saveFix != null) info.append("save fix: ").append(saveFix).append('\n');
            z.putNextEntry(new ZipEntry("launcher-settings.txt"));
            z.write(info.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8));
            z.closeEntry();

            addTree(z, new File(saved, "Logs"), "Logs", 64L << 20);
            addTree(z, new File(saved, "Config"), "Config", 4L << 20);
            File crash = newestCrash(c, 0);
            if (crash != null) addTree(z, crash, "Crashes/" + crash.getName(), 64L << 20);
            long since = game.prefs.getLong(VotvGame.PREF_LAST_LAUNCH, 0);
            // Winlator's process log (Wine stderr, DXVK, exceptions) from the last run.
            File[] logs = new File(com.winlator.cmod.SettingsFragment.DEFAULT_WINLATOR_PATH, "logs").listFiles();
            if (logs != null) for (File f : logs) {
                if (f.isFile() && f.lastModified() >= since) addTail(z, f, "Winlator/" + f.getName(), 24L << 20);
            }
            File dir = game.gameDir();
            if (dir != null) {
                File ue4ss = new File(dir, "VotV/Binaries/Win64/ue4ss/UE4SS.log");
                if (ue4ss.isFile()) addTree(z, ue4ss, "UE4SS.log", 16L << 20);
                File win64 = new File(dir, "VotV/Binaries/Win64");
                File[] gfx = win64.listFiles((d, n) -> n.endsWith(".log"));
                if (gfx != null) for (File f : gfx) addTail(z, f, "Graphics/" + f.getName(), 8L << 20);
                File link = new File(win64, "ue4ss/Mods/ThorLink/link");
                for (String n : new String[]{"state.json", "dump.txt"}) {
                    File f = new File(link, n);
                    if (f.isFile()) addTree(z, f, "ThorLink/" + n, 8L << 20);
                }
                File proxy = new File(dir, "VotV/Binaries/Win64/dwmapi.dll");
                info.setLength(0);
                info.append("game link (UE4SS dwmapi.dll) installed: ").append(proxy.isFile()).append('\n');
                z.putNextEntry(new ZipEntry("mods.txt"));
                z.write(info.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8));
                z.closeEntry();
            }
        }
        return zip;
    }

    /** Adds a file, keeping only its last {@code max} bytes when it's bigger. */
    private static void addTail(ZipOutputStream z, File src, String name, long max) throws IOException {
        long len = src.length();
        z.putNextEntry(new ZipEntry(name));
        try (java.io.RandomAccessFile f = new java.io.RandomAccessFile(src, "r")) {
            f.seek(Math.max(0, len - max));
            byte[] buf = new byte[64 * 1024];
            int n;
            while ((n = f.read(buf)) > 0) z.write(buf, 0, n);
        }
        z.closeEntry();
    }

    private static void addTree(ZipOutputStream z, File src, String name, long maxFile) throws IOException {
        if (src.isDirectory()) {
            File[] kids = src.listFiles();
            if (kids != null) for (File k : kids) addTree(z, k, name + "/" + k.getName(), maxFile);
            return;
        }
        if (!src.isFile() || src.length() > maxFile) return;
        z.putNextEntry(new ZipEntry(name));
        byte[] buf = new byte[64 * 1024];
        try (InputStream in = new FileInputStream(src)) {
            int n;
            while ((n = in.read(buf)) > 0) z.write(buf, 0, n);
        }
        z.closeEntry();
    }

    private static long since0(VotvGame game) {
        return game.prefs.getLong(VotvGame.PREF_LAST_LAUNCH, 0);
    }
}
