package com.winlator.cmod.thor;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Environment;

import androidx.appcompat.app.AppCompatActivity;
import androidx.preference.PreferenceManager;

import com.winlator.cmod.XServerDisplayActivity;
import com.winlator.cmod.box64.Box64Preset;
import com.winlator.cmod.container.Container;
import com.winlator.cmod.container.ContainerManager;
import com.winlator.cmod.contents.AdrenotoolsManager;
import com.winlator.cmod.contents.ContentsManager;
import com.winlator.cmod.core.DefaultVersion;
import com.winlator.cmod.core.OpenGLDriverDefaults;
import com.winlator.cmod.core.WineInfo;
import com.winlator.cmod.fexcore.FEXCorePreset;
import com.winlator.cmod.xenvironment.ImageFs;
import com.winlator.cmod.xenvironment.ImageFsInstaller;

import org.json.JSONObject;

import java.io.File;
import java.io.FileWriter;
import java.io.PrintWriter;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;

/**
 * Everything the Voices of the Void launcher needs from Winlator: preparing the Windows layer,
 * one container tuned for the game, the player's game folder, performance settings, and launching.
 */
public final class VotvGame {
    static final String PREF_GAME_DIR = "votv_game_dir";
    static final String PREF_CONTAINER = "votv_container_id";
    static final String PREF_LAST_LAUNCH = "votv_last_launch";
    static final String CONTAINER_NAME = "Voices of the Void";
    static final String SHIPPING_EXE = "VotV/Binaries/Win64/VotV-Win64-Shipping.exe";

    // ---- performance settings (stored in prefs, applied to the container before each launch)
    static final String S_RES = "votv_res", S_FPS = "votv_fps", S_API = "votv_api", S_CPU = "votv_cpu",
            S_DRIVER = "votv_driver", S_HUD = "votv_hud", S_ASYNC = "votv_async",
            S_RENDER = "votv_render", S_AUTOFIX = "votv_autofix", S_DIAG = "votv_diag",
            S_AUDIO = "votv_audio", S_DISPLAY = "votv_display",
            S_PERFPACK = "votv_perfpack", S_FRAMEGEN = "votv_framegen";
    static final String PREF_FIX_STEP = "votv_fix_step", PREF_CRASH_SEEN = "votv_crash_seen";
    static final String PREF_SAVE_FIX = "votv_save_fix";
    static final String[] RES = {"960x540", "1280x720", "1600x900", "1920x1080"};
    static final String[] FPS = {"Unlimited", "30", "45", "60"};
    static final String[] API = {"DirectX 11", "DirectX 12", "Vulkan"};
    static final String[] CPU = {"Stable", "Balanced", "Fast"};
    static final String[] HUD = {"Off", "FPS", "Full"};
    static final String[] ONOFF = {"Off", "On"};
    /** Full = Unreal's normal PC renderer. Lite = the game's cooked ES3.1 (mobile) renderer, DX11 only. */
    static final String[] RENDER = {"Full", "Lite"};
    static final String[] AUDIO = {"PulseAudio", "Direct"};
    static final String[] LOOK = {"Slow", "Normal", "Fast"};
    static final String[] DISPLAY = {"Standard", "DisplayX", "DisplayX+"};

    final Context ctx;
    final SharedPreferences prefs;

    VotvGame(Context ctx) {
        this.ctx = ctx.getApplicationContext();
        prefs = PreferenceManager.getDefaultSharedPreferences(ctx);
        // Best tested setup on the Thor (user, 2026-12-16): Vulkan + DisplayX. Fresh installs start there;
        // a choice the player already made is kept.
        SharedPreferences.Editor first = prefs.edit();
        if (!prefs.contains(S_API)) first.putInt(S_API, 2);
        if (!prefs.contains(S_DISPLAY)) first.putInt(S_DISPLAY, 1);
        first.apply();
    }

    // ---------------------------------------------------------------- game files
    File gameDir() {
        String p = prefs.getString(PREF_GAME_DIR, null);
        return p == null ? null : new File(p);
    }

    boolean hasGame() {
        File d = gameDir();
        return d != null && isGameDir(d);
    }

    /** The folder that contains VotV.exe (or the shipping exe) and VotV/Content/Paks. */
    static boolean isGameDir(File d) {
        return new File(d, SHIPPING_EXE).isFile() && new File(d, "VotV/Content/Paks/" + VotvArtCore.PAK_NAME).isFile();
    }

    /** Accepts the game folder itself or any folder above/below it, and returns the real game folder. */
    static File resolveGameDir(File picked) {
        if (picked == null) return null;
        if (isGameDir(picked)) return picked;
        // picked a folder inside the game: walk up
        for (File p = picked.getParentFile(); p != null; p = p.getParentFile()) if (isGameDir(p)) return p;
        // picked a folder above the game: walk down a few levels
        return searchDown(picked, 4);
    }

    void setGameDir(File dir) {
        prefs.edit().putString(PREF_GAME_DIR, dir.getAbsolutePath()).apply();
    }

    /** The chosen game's pak, or a storage search as a fallback. */
    static File findPakForArt(Context ctx) {
        File pak = new VotvGame(ctx).pak();
        if (pak != null && pak.isFile()) return pak;
        return VotvArt.findPak(ctx);
    }

    File pak() {
        File d = gameDir();
        return d == null ? null : new File(d, "VotV/Content/Paks/" + VotvArtCore.PAK_NAME);
    }

    String versionLabel() {
        File d = gameDir();
        if (d == null) return "";
        // builds are usually unpacked as <version>/WindowsNoEditor
        String n = d.getName();
        if (n.equalsIgnoreCase("WindowsNoEditor") && d.getParentFile() != null) n = d.getParentFile().getName();
        return n;
    }

    /** Looks through shared storage for an unpacked copy of the game. */
    static File findGame() {
        File hit = searchDown(Environment.getExternalStorageDirectory(), 7);
        if (hit != null) return hit;
        File[] media = new File("/storage").listFiles();
        if (media != null) for (File m : media) {
            if (m.getName().equals("self") || m.getName().equals("emulated")) continue;
            hit = searchDown(m, 6);
            if (hit != null) return hit;
        }
        return null;
    }

    private static File searchDown(File root, int maxDepth) {
        if (root == null || !root.isDirectory()) return null;
        ArrayDeque<Object[]> q = new ArrayDeque<>();
        q.add(new Object[]{root, 0});
        int visited = 0;
        while (!q.isEmpty() && visited < 30000) {
            Object[] e = q.poll();
            File d = (File) e[0];
            int depth = (Integer) e[1];
            visited++;
            if (isGameDir(d)) return d;
            File[] kids = d.listFiles();
            if (kids == null) continue;
            for (File k : kids) {
                String n = k.getName();
                if (k.isDirectory() && depth < maxDepth && !n.startsWith(".")
                        && !(d.getName().equals("Android") && (n.equals("data") || n.equals("obb")))) {
                    q.add(new Object[]{k, depth + 1});
                }
            }
        }
        return null;
    }

    // ---------------------------------------------------------------- Windows layer + container
    boolean systemReady() {
        ImageFs fs = ImageFs.find(ctx);
        return fs.isValid() && fs.getVersion() >= ImageFsInstaller.LATEST_VERSION;
    }

    Container container() {
        ContainerManager m = new ContainerManager(ctx);
        int id = prefs.getInt(PREF_CONTAINER, 0);
        Container c = id != 0 ? m.getContainerById(id) : null;
        if (c == null) for (Container k : m.getContainers()) if (CONTAINER_NAME.equals(k.getName())) c = k;
        return c;
    }

    interface Progress { void step(String what, int percent); void done(boolean ok, String error); }

    /** Installs the Windows layer if needed and creates the game's container. */
    void prepare(AppCompatActivity activity, Progress p) {
        if (!systemReady()) {
            p.step("Installing the Windows layer", 0);
            ImageFsInstaller.installFromAssetsSilently(activity, new ImageFsInstaller.InstallationProgressListener() {
                @Override public void onProgress(int progress) { p.step("Installing the Windows layer", progress); }
                @Override public void onFinished(boolean success) {
                    if (!success) p.done(false, "The Windows layer could not be installed. Check free space and try again.");
                    else createContainer(activity, p);
                }
            });
        } else {
            createContainer(activity, p);
        }
    }

    private void createContainer(AppCompatActivity activity, Progress p) {
        if (container() != null) { p.done(true, null); return; }
        p.step("Setting up Voices of the Void", 100);
        try {
            ContentsManager contents = new ContentsManager(ctx);
            contents.syncContents();
            ContainerManager manager = new ContainerManager(ctx);
            String runtime = WineInfo.MAIN_WINE_VERSION.identifier();
            WineInfo wine = WineInfo.fromIdentifier(ctx, contents, runtime);
            JSONObject data = new JSONObject();
            data.put("name", CONTAINER_NAME);
            data.put("screenSize", "1280x720");
            data.put("envVars", Container.DEFAULT_ENV_VARS);
            data.put("graphicsDriver", Container.DEFAULT_GRAPHICS_DRIVER);
            data.put("graphicsDriverConfig", Container.DEFAULT_GRAPHICSDRIVERCONFIG);
            data.put("rendererNative", false);
            data.put("rendererPresentMode", "fifo");
            data.put("dxwrapper", Container.DEFAULT_DXWRAPPER);
            data.put("dxwrapperConfig", Container.DEFAULT_DXWRAPPERCONFIG);
            data.put("audioDriver", Container.DEFAULT_AUDIO_DRIVER);
            data.put("emulator", wine.isArm64EC() ? "FEXCore" : "Box64");
            data.put("wincomponents", Container.DEFAULT_WINCOMPONENTS);
            data.put("drives", Container.DEFAULT_DRIVES);
            data.put("box64Version", wine.isArm64EC() ? DefaultVersion.WOWBOX64 : DefaultVersion.BOX64);
            data.put("box64Preset", Box64Preset.COMPATIBILITY);
            data.put("fexcoreVersion", DefaultVersion.FEXCORE);
            data.put("fexcorePreset", FEXCorePreset.INTERMEDIATE);
            data.put("wineVersion", runtime);
            OpenGLDriverDefaults.initialize(ctx, data);
            manager.createContainerAsync(data, contents, created -> {
                if (created == null) { p.done(false, "Couldn't create the game's Windows setup."); return; }
                prefs.edit().putInt(PREF_CONTAINER, created.id).apply();
                p.done(true, null);
            });
        } catch (Exception e) {
            p.done(false, "Couldn't create the game's Windows setup: " + e.getMessage());
        }
    }

    // ---------------------------------------------------------------- settings
    int get(String key, int def) { return prefs.getInt(key, def); }
    void set(String key, int v) { prefs.edit().putInt(key, v).apply(); }

    List<String> drivers() {
        List<String> out = new ArrayList<>();
        out.add("");   // system / bundled default
        out.addAll(new AdrenotoolsManager(ctx).enumarateInstalledDrivers());
        return out;
    }

    String driverName(String id) {
        if (id == null || id.isEmpty()) return "Default";
        try { return new AdrenotoolsManager(ctx).getDriverName(id); } catch (Exception e) { return id; }
    }

    /** Writes the chosen performance settings into the container. */
    void applySettings(Container c) {
        c.setScreenSize(RES[get(S_RES, 1)]);

        String fps = get(S_FPS, 0) == 0 ? "0" : FPS[get(S_FPS, 0)];
        String dx = setKey(c.getDXWrapperConfig(), ",", "framerate", fps);
        dx = setKey(dx, ",", "async", get(S_ASYNC, 1) == 1 ? "1" : "0");
        dx = setKey(dx, ",", "asyncCache", get(S_ASYNC, 1) == 1 ? "1" : "0");
        // DX12 needs a real VKD3D-Proton; the container default ("None") falls back to Wine's
        // own d3d12, which can't run Unreal's DX12 renderer.
        dx = setKey(dx, ",", "vkd3dVersion", get(S_API, 0) == 1 ? "2.14.1" : "None");
        c.setDXWrapperConfig(dx);

        // Audio: Wine's ALSA path opens one Android AudioTrack per game sound stream and reopens them on
        // every route change. VotV keeps many streams (XAudio2, DirectSound via RtAudio, CEF), and on the
        // Thor AudioFlinger ran out of tracks (status -12); Wine's DirectSound then crashed on the failed
        // reopen. PulseAudio keeps a single Android stream and mixes the game's streams itself.
        c.setAudioDriver(get(S_AUDIO, 0) == 0 ? "pulse-audio-gn" : "alsa-oboe");

        // How finished frames get from the game to the screen. Standard: the X server's own Vulkan
        // compositor. DisplayX / DisplayX+: Ludashi's direct swapchain bridge, which hands the game's
        // images to the compositor without the X11 copy. User test: 15 FPS even on the main menu with
        // the GPU mostly idle, which points at this path.
        int display = get(S_DISPLAY, 0);
        // Frame generation (Ludashi's built-in WFG, no extra files) only exists on the standard
        // Vulkan compositor, so it overrides the display path while on.
        boolean frameGen = get(S_FRAMEGEN, 0) == 1;
        if (frameGen) display = 0;
        c.putExtra("frameGen", frameGen ? "1" : "0");
        c.putExtra("frameGenEngine", "wfg");
        c.putExtra("frameGenMultiplier", "2");
        c.putExtra("frameGenTargetRate", "-1");
        c.setUseDisplayX(display >= 1);
        c.setTrueDisplayX(display == 2);
        c.setSurfaceFormat(display >= 1 ? "rgba8" : "bgra8");
        c.setDisplayXPerformanceMode(true);
        c.setRendererPresentMode("mailbox");

        String driver = prefs.getString(S_DRIVER, "");
        c.setGraphicsDriverConfig(setKey(c.getGraphicsDriverConfig(), ";", "version", driver));

        String[] presets = {FEXCorePreset.STABILITY, FEXCorePreset.INTERMEDIATE, FEXCorePreset.PERFORMANCE};
        String[] box = {Box64Preset.STABILITY, Box64Preset.COMPATIBILITY, Box64Preset.PERFORMANCE};
        int cpu = get(S_CPU, 1);
        c.setFEXCorePreset(presets[cpu]);
        c.setBox64Preset(box[cpu]);

        // Keep the game off the little cores (Snapdragon 8 Gen 2: cpu0-2 are A510s). Unreal sizes its
        // worker pool from the core count, and a game thread that lands on an A510 halves the frame rate.
        String big = bigCores();
        c.setCPUList(big);
        c.setCPUListWoW64(big);
        c.setSyncCpuTopology(big != null);

        String env = removeEnv(c.getEnvVars(), "DXVK_HUD");
        // Turnip: Ludashi defaults to TU_DEBUG=noconform,sysmem. sysmem turns off Adreno's tiled (GMEM)
        // rendering, its fast path; keep noconform only. (No effect on the stock Qualcomm driver.)
        env = removeEnv(env, "TU_DEBUG") + " TU_DEBUG=noconform";
        int hud = get(S_HUD, 0);
        if (hud == 1) env += " DXVK_HUD=fps";
        else if (hud == 2) env += " DXVK_HUD=fps,frametimes,gpuload,memory";
        // Proton: lets the in-game TV play videos (Media Foundation) instead of staying black.
        env = removeEnv(env, "WINE_DO_NOT_CREATE_DXGI_DEVICE_MANAGER") + " WINE_DO_NOT_CREATE_DXGI_DEVICE_MANAGER=1";
        // Diagnostic log: Wine errors, exceptions (with addresses) and DLL load addresses, so a crash
        // can be traced to a module. Written with the rest of the game's output by Winlator's logger.
        env = removeEnv(env, "WINEDEBUG");
        boolean diag = get(S_DIAG, 0) == 1;
        if (diag) env += " WINEDEBUG=-all,err+all,+seh,+loaddll";
        prefs.edit().putBoolean("enable_winlator_logs", diag).apply();
        // Panel link: Wine has its own dwmapi, so UE4SS's proxy dll must be preferred explicitly.
        env = ThorLink.envWithOverride(env.trim(), ThorLink.needsLoader(ctx) && hasGame() && ThorLink.hasLoader(gameDir()));
        c.setEnvVars(env.trim());
        c.saveData();
    }

    /** The CPU cores above the slowest cluster, e.g. "3,4,5,6,7"; null when all cores are alike. */
    static String bigCores() {
        int n = Runtime.getRuntime().availableProcessors();
        long[] f = new long[n];
        long min = Long.MAX_VALUE, max = 0;
        for (int i = 0; i < n; i++) {
            try (java.io.BufferedReader r = new java.io.BufferedReader(new java.io.FileReader(
                    "/sys/devices/system/cpu/cpu" + i + "/cpufreq/cpuinfo_max_freq"))) {
                f[i] = Long.parseLong(r.readLine().trim());
            } catch (Exception e) {
                return null;
            }
            min = Math.min(min, f[i]);
            max = Math.max(max, f[i]);
        }
        if (max == min) return null;
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < n; i++) if (f[i] > min) sb.append(sb.length() > 0 ? "," : "").append(i);
        // Don't go below four cores: Unreal plus Wine need the threads.
        return sb.toString().split(",").length >= 4 ? sb.toString() : null;
    }

    static String setKey(String cfg, String sep, String key, String value) {
        if (cfg == null) cfg = "";
        StringBuilder sb = new StringBuilder();
        boolean found = false;
        for (String part : cfg.split(java.util.regex.Pattern.quote(sep))) {
            if (part.isEmpty()) continue;
            int i = part.indexOf('=');
            String k = i >= 0 ? part.substring(0, i) : part;
            if (sb.length() > 0) sb.append(sep);
            if (k.equals(key)) { sb.append(key).append('=').append(value); found = true; }
            else sb.append(part);
        }
        if (!found) { if (sb.length() > 0) sb.append(sep); sb.append(key).append('=').append(value); }
        return sb.toString();
    }

    private static String removeEnv(String env, String key) {
        StringBuilder sb = new StringBuilder();
        for (String part : env.split(" ")) {
            if (part.isEmpty() || part.startsWith(key + "=")) continue;
            if (sb.length() > 0) sb.append(' ');
            sb.append(part);
        }
        return sb.toString();
    }

    /** Makes sure Wine can see the game folder: maps a free drive letter to it if no drive covers it. */
    static void ensureGameDriveMapped(Container c, File dir) {
        String path = dir.getAbsolutePath();
        boolean[] used = new boolean[26];
        StringBuilder drives = new StringBuilder();
        for (String[] d : c.drivesIterator()) {
            if (d == null || d.length < 2 || d[0] == null || d[1] == null) continue;
            String letter = d[0].replace(":", "").trim().toUpperCase(java.util.Locale.ENGLISH);
            if (letter.length() != 1) continue;
            used[letter.charAt(0) - 'A'] = true;
            String mapped = d[1].endsWith("/") ? d[1].substring(0, d[1].length() - 1) : d[1];
            if (!mapped.isEmpty() && (path.equals(mapped) || path.startsWith(mapped + "/"))) {
                com.winlator.cmod.core.WineUtils.createDosdevicesSymlinks(c);
                return;
            }
            drives.append(letter).append(':').append(d[1]);
        }
        for (char l = 'G'; l <= 'Y'; l++) {
            if (!used[l - 'A']) {
                drives.append(l).append(':').append(path);
                c.setDrives(drives.toString());
                c.saveData();
                com.winlator.cmod.core.WineUtils.createDosdevicesSymlinks(c);
                return;
            }
        }
    }

    /**
     * Thor performance pack: engine settings that cost a lot on a mobile GPU but barely change how
     * VotV looks. Set as [SystemSettings], which outrank the in-game quality groups, so they hold
     * whatever preset the player picks. Fog, lighting, post effects and the game's own materials
     * (pixelation, grain) are untouched; only how finely some of them are computed changes.
     */
    static final String[] PERF_PACK = {
            // Volumetric fog at a quarter of the froxels: same fog, slightly softer edges.
            "[SystemSettings]:r.VolumetricFog.GridPixelSize=16",
            "[SystemSettings]:r.VolumetricFog.GridSizeZ=64",
            // Lit translucency volume at half resolution (smoke, glass lighting).
            "[SystemSettings]:r.TranslucencyLightingVolumeDim=32",
            // Cheaper upscale from the in-game render resolution (bilinear instead of the default multi-tap filter).
            "[SystemSettings]:r.Upscale.Quality=1",
            "[SystemSettings]:r.MaxAnisotropy=4",
            // Thor Max has 12-16 GB shared memory: a bigger texture pool means fewer streaming stalls.
            "[SystemSettings]:r.Streaming.PoolSize=1500",
    };

    String launchArgs() {
        StringBuilder a = new StringBuilder();
        switch (get(S_API, 0)) {
            case 1: a.append("-dx12"); break;
            case 2: a.append("-vulkan"); break;
            default:
                a.append("-dx11");
                // The game ships PCD3D_ES31 shaders: Unreal's mobile renderer on DX11, far lighter on an Adreno.
                // The Lite renderer (-featureleveles31) draws one texture over the whole screen under DXVK
                // on the Thor (user test 2026-12-15), so it is no longer offered.
        }
        // Render at the same size as the X screen, so Unreal never tries a display mode change.
        String[] wh = RES[get(S_RES, 1)].split("x");
        a.append(" -ResX=").append(wh[0]).append(" -ResY=").append(wh[1]);
        // No VR runtime here; don't let Unreal probe for one.
        a.append(" -nohmd");
        if (get(S_PERFPACK, 1) == 1) a.append(" -ini:Engine:").append(String.join(",", PERF_PACK));
        return a.toString();
    }

    // ---------------------------------------------------------------- crash auto-fix
    /** One step of the fallback ladder: what to change after a crash, or null when out of ideas. */
    /** After a crash inside the audio stack, switch to PulseAudio instead of walking the graphics ladder. */
    String applyAudioFix() {
        if (get(S_AUDIO, 0) == 0) return null;
        prefs.edit().putInt(S_AUDIO, 0).apply();
        return "Audio switched to PulseAudio (the crash was in the sound system)";
    }

    String applyNextFix() {
        int step = prefs.getInt(PREF_FIX_STEP, 0);
        SharedPreferences.Editor e = prefs.edit();
        String what = null;
        while (what == null && step < 5) {
            switch (step++) {
                case 0:
                    if (get(S_CPU, 1) != 0) { e.putInt(S_CPU, 0); what = "CPU translation set to Stable"; }
                    break;
                case 1:
                    if (get(S_API, 0) != 2) { e.putInt(S_API, 2); what = "Graphics API set to Vulkan"; }
                    break;
                case 2:
                    if (get(S_API, 0) != 0) { e.putInt(S_API, 0); what = "Graphics API set back to DirectX 11"; }
                    break;
                case 3:
                    if (!prefs.getString(S_DRIVER, "").isEmpty()) { e.putString(S_DRIVER, ""); what = "GPU driver set back to Default"; }
                    break;
                case 4:
                    if (get(S_RES, 1) != 0) { e.putInt(S_RES, 0); what = "Resolution lowered to 960x540"; }
                    break;
            }
        }
        e.putInt(PREF_FIX_STEP, step).apply();
        return what;
    }

    // ---------------------------------------------------------------- launch
    Intent launchIntent(Context from) throws Exception {
        Container c = container();
        if (c == null) throw new IllegalStateException("The game isn't set up yet.");
        applySettings(c);
        ensureGameDriveMapped(c, gameDir());
        // The below-100% render scale hang was found under DX11 (DXVK). On Vulkan the player runs a
        // lowered scale on the Thor as their main performance setting (2026-12-16), so leave it alone there.
        String saveFix = get(S_API, 0) == 0 ? VotvSaveFix.apply(VotvReport.savedDir(c)) : null;
        if (saveFix != null) prefs.edit().putString(PREF_SAVE_FIX, saveFix).apply();
        File exe = new File(gameDir(), SHIPPING_EXE);
        File desktop = new File(ctx.getFilesDir(), "votv.desktop");
        String home = "/home/" + ImageFs.USER;
        File imagefs = new File(ctx.getFilesDir(), "imagefs");
        String root = c.getRootDir().getAbsolutePath();
        if (root.startsWith(imagefs.getAbsolutePath())) home = root.substring(imagefs.getAbsolutePath().length());
        try (PrintWriter w = new PrintWriter(new FileWriter(desktop))) {
            w.println("[Desktop Entry]");
            w.println("Name=Voices of the Void");
            w.println("Exec=env WINEPREFIX=\"" + home + "/.wine\" wine \"" + exe.getAbsolutePath() + "\"");
            w.println("Type=Application");
            w.println("container_id:" + c.id);
            w.println();
            w.println("[Extra Data]");
            w.println("execArgs=" + launchArgs());
        }
        Intent i = new Intent(from, XServerDisplayActivity.class);
        i.putExtra("container_id", c.id);
        i.putExtra("shortcut_path", desktop.getAbsolutePath());
        i.putExtra("shortcut_name", "Voices of the Void");
        i.putExtra(EXTRA_VOTV_MODE, true);
        return i;
    }

    public static final String EXTRA_VOTV_MODE = "votv_mode";
}
