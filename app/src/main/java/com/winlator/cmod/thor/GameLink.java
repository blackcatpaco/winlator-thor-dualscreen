package com.winlator.cmod.thor;

import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;

import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayDeque;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Live connection to the ThorLink mod running inside the game.
 *
 * The mod writes link/state.json about five times a second; this class polls it on a background
 * thread and hands each new state to listeners on the main thread. Commands go the other way
 * through link/cmd.txt: each line is "seq TAB verb TAB args...", and the mod reports the last
 * seq it ran as "ack". The file keeps the last few commands so a slow tick can't drop one.
 */
public final class GameLink {
    public interface Listener {
        /** state is null when the link is down (no mod, game still loading, or game closed). */
        void onState(JSONObject state);
    }

    private static final long POLL_MS = 200;
    /** Poll rate while there's no live game: the Thor's big cores belong to the emulator. */
    private static final long IDLE_POLL_MS = 1000;
    /** The mod rewrites state.json on change and at least once a second. */
    private static final long STALE_MS = 3500;
    private static final int KEEP_COMMANDS = 24;

    private final File dir;
    private final HandlerThread thread = new HandlerThread("ThorLink", android.os.Process.THREAD_PRIORITY_BACKGROUND);
    private final Handler io;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final CopyOnWriteArrayList<Listener> listeners = new CopyOnWriteArrayList<>();
    private final ArrayDeque<String> pending = new ArrayDeque<>();

    private volatile JSONObject state;
    private long lastTick = -1, lastChange;
    private String lastText;
    private long seq;
    private boolean running;

    public GameLink(File linkDir) {
        this.dir = linkDir;
        thread.start();
        io = new Handler(thread.getLooper());
    }

    public File dir() { return dir; }

    public boolean isUp() { return state != null; }

    public JSONObject state() { return state; }

    public void addListener(Listener l) {
        listeners.add(l);
        JSONObject s = state;
        main.post(() -> l.onState(s));
    }

    public void removeListener(Listener l) { listeners.remove(l); }

    public void start() {
        if (running) return;
        running = true;
        io.post(poll);
    }

    /** Stops polling while the panel can't be seen; resume picks up where it left off. */
    public void setPaused(boolean paused) {
        if (!running) return;
        io.removeCallbacks(poll);
        if (!paused) io.post(poll);
    }

    public void stop() {
        running = false;
        io.removeCallbacksAndMessages(null);
        thread.quitSafely();
    }

    private final Runnable poll = new Runnable() {
        @Override public void run() {
            if (!running) return;
            try { read(); } catch (Throwable ignored) {}
            io.postDelayed(this, state != null ? POLL_MS : IDLE_POLL_MS);
        }
    };

    private void read() {
        long now = System.currentTimeMillis();
        File f = new File(dir, "state.json");
        JSONObject next = state;
        // Read every poll: shared-storage timestamps can be too coarse to spot 5 Hz rewrites.
        if (f.isFile()) {
            try {
                String text = new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8);
                if (text.equals(lastText)) {
                    if (state != null && now - lastChange > STALE_MS) { state = null; publish(null); }
                    return;   // unchanged: no parse, no UI work
                }
                JSONObject s = new JSONObject(text);
                lastText = text;
                long tick = s.optLong("tick", -1);
                if (tick != lastTick) { lastTick = tick; lastChange = now; }
                long ack = s.optLong("ack", 0);
                if (ack > seq) seq = ack;   // e.g. the panel restarted while the game kept running
                next = s;
            } catch (Exception partialWrite) {
                return;   // caught the mod mid-write; next poll will get it
            }
        }
        if (next != null && now - lastChange > STALE_MS) next = null;
        if (next != state) {
            state = next;
            publish(next);
        }
    }

    private void publish(JSONObject s) {
        main.post(() -> { for (Listener l : listeners) l.onState(s); });
    }

    /** Sends a command to the mod, e.g. send("add", "panels", "DL_FrFilterOffset", "0.1"). */
    public void send(String verb, String... args) {
        io.post(() -> {
            StringBuilder line = new StringBuilder().append(++seq).append('\t').append(verb);
            for (String a : args) line.append('\t').append(a.replace('\t', ' ').replace('\n', ' '));
            pending.addLast(line.toString());
            while (pending.size() > KEEP_COMMANDS) pending.removeFirst();
            writeCommands();
        });
    }

    private void writeCommands() {
        if (!dir.isDirectory()) return;
        File tmp = new File(dir, "cmd.tmp");
        StringBuilder sb = new StringBuilder();
        for (String l : pending) sb.append(l).append('\n');
        try (FileOutputStream out = new FileOutputStream(tmp)) {
            out.write(sb.toString().getBytes(StandardCharsets.UTF_8));
        } catch (Exception e) {
            return;
        }
        File cmd = new File(dir, "cmd.txt");
        if (!tmp.renameTo(cmd)) { cmd.delete(); tmp.renameTo(cmd); }
    }

    // ------------------------------------------------------------------ helpers for panels

    /** state.path.to.value as a double, or NaN. */
    public static double num(JSONObject s, String path) {
        Object v = at(s, path);
        return v instanceof Number ? ((Number) v).doubleValue() : Double.NaN;
    }

    public static Boolean bool(JSONObject s, String path) {
        Object v = at(s, path);
        return v instanceof Boolean ? (Boolean) v : null;
    }

    public static String str(JSONObject s, String path) {
        Object v = at(s, path);
        return v == null || v == JSONObject.NULL ? null : String.valueOf(v);
    }

    static Object at(JSONObject s, String path) {
        if (s == null) return null;
        Object cur = s;
        for (String k : path.split("\\.")) {
            if (!(cur instanceof JSONObject)) return null;
            cur = ((JSONObject) cur).opt(k);
        }
        return cur;
    }
}
