package com.winlator.cmod.thor;

import android.os.Build;
import android.os.Environment;

import com.winlator.cmod.container.Container;
import com.winlator.cmod.xenvironment.ImageFs;

import java.io.File;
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

    /** Scans the end of VotV.log for Unreal's fatal error line. */
    static String fatalLine(Container c) {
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
            z.putNextEntry(new ZipEntry("launcher-settings.txt"));
            z.write(info.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8));
            z.closeEntry();

            addTree(z, new File(saved, "Logs"), "Logs", 64L << 20);
            addTree(z, new File(saved, "Config"), "Config", 4L << 20);
            File crash = newestCrash(c, 0);
            if (crash != null) addTree(z, crash, "Crashes/" + crash.getName(), 64L << 20);
            File dir = game.gameDir();
            if (dir != null) {
                File ue4ss = new File(dir, "VotV/Binaries/Win64/ue4ss/UE4SS.log");
                if (ue4ss.isFile()) addTree(z, ue4ss, "UE4SS.log", 16L << 20);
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
}
