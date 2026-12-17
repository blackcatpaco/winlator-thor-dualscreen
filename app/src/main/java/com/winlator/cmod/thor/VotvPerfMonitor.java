package com.winlator.cmod.thor;

import android.app.Activity;
import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Handler;
import android.os.HandlerThread;
import android.util.TypedValue;
import android.view.Gravity;
import android.widget.FrameLayout;
import android.widget.TextView;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Locale;

/**
 * Small on-screen readout that says what limits the frame rate: GPU busy %, GPU clock, and the
 * game's busiest threads (Wine passes Unreal's thread names through, e.g. GameThread,
 * RenderThread, RHIThread). A thread near 100% means that thread is the limit; GPU near 100%
 * means the graphics are. Unreal's own "stat unit" is compiled out of the shipping game.
 */
public final class VotvPerfMonitor {
    public static final String PREF = "votv_perfmon";
    private static final long PERIOD_MS = 1000;
    private static final int TICKS = 100; // USER_HZ on Android kernels

    private final Activity activity;
    private final TextView view;
    private final HandlerThread thread = new HandlerThread("VotvPerfMonitor");
    private Handler worker;
    private final HashMap<String, Long> lastTicks = new HashMap<>();
    private long lastTime;
    private volatile boolean running;

    public VotvPerfMonitor(Activity activity, FrameLayout root) {
        this.activity = activity;
        view = new TextView(activity);
        view.setTypeface(Typeface.MONOSPACE);
        view.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        view.setTextColor(Color.rgb(255, 200, 90));
        view.setBackgroundColor(Color.argb(150, 0, 0, 0));
        int p = (int) (6 * activity.getResources().getDisplayMetrics().density);
        view.setPadding(p, p / 2, p, p / 2);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.TOP | Gravity.END);
        lp.setMargins(p * 4, p * 4, p * 4, p * 4);
        root.addView(view, lp);
    }

    public void start() {
        if (running) return;
        running = true;
        thread.start();
        worker = new Handler(thread.getLooper());
        worker.post(sample);
    }

    public void stop() {
        running = false;
        thread.quitSafely();
    }

    private final Runnable sample = new Runnable() {
        @Override public void run() {
            if (!running) return;
            String text;
            try { text = measure(); } catch (Throwable t) { text = "perf: " + t.getClass().getSimpleName(); }
            final String shown = text;
            activity.runOnUiThread(() -> view.setText(shown));
            worker.postDelayed(this, PERIOD_MS);
        }
    };

    private String measure() {
        StringBuilder sb = new StringBuilder();
        String busy = readLine("/sys/class/kgsl/kgsl-3d0/gpu_busy_percentage");
        String clk = readLine("/sys/class/kgsl/kgsl-3d0/gpuclk");
        sb.append("GPU ").append(busy != null ? busy.replace(" ", "") : "?");
        if (clk != null) {
            try { sb.append("  ").append(Long.parseLong(clk.trim()) / 1000000).append(" MHz"); } catch (NumberFormatException ignored) {}
        }

        long now = System.nanoTime();
        double seconds = lastTime == 0 ? 0 : (now - lastTime) / 1e9;
        lastTime = now;
        ArrayList<Object[]> threads = new ArrayList<>();
        HashMap<String, Long> ticks = new HashMap<>();
        double total = 0;
        File[] procs = new File("/proc").listFiles();
        if (procs != null) for (File proc : procs) {
            String name = proc.getName();
            if (!Character.isDigit(name.charAt(0))) continue;
            String cmd = readLine("/proc/" + name + "/cmdline");
            if (cmd == null || !cmd.contains("VotV-Win64-Shipping")) continue;
            File[] tasks = new File(proc, "task").listFiles();
            if (tasks == null) continue;
            for (File task : tasks) {
                String stat = readLine(task.getPath() + "/stat");
                if (stat == null) continue;
                int open = stat.indexOf('('), close = stat.lastIndexOf(')');
                if (open < 0 || close < open) continue;
                String comm = stat.substring(open + 1, close);
                String[] f = stat.substring(close + 2).split(" ");
                if (f.length < 13) continue;
                long t = Long.parseLong(f[11]) + Long.parseLong(f[12]);
                String key = name + "/" + task.getName();
                ticks.put(key, t);
                Long before = lastTicks.get(key);
                if (before != null && seconds > 0) {
                    double pct = (t - before) * 100.0 / TICKS / seconds;
                    total += pct;
                    threads.add(new Object[]{comm, pct});
                }
            }
        }
        lastTicks.clear();
        lastTicks.putAll(ticks);
        threads.sort((a, b) -> Double.compare((Double) b[1], (Double) a[1]));
        sb.append("\nCPU total ").append(Math.round(total)).append('%');
        for (int i = 0; i < Math.min(4, threads.size()); i++) {
            sb.append('\n').append(String.format(Locale.ROOT, "%-15s %3d%%", threads.get(i)[0], Math.round((Double) threads.get(i)[1])));
        }
        return sb.toString();
    }

    private static String readLine(String path) {
        try (BufferedReader r = new BufferedReader(new FileReader(path))) {
            String s = r.readLine();
            return s == null ? null : s.replace('\0', ' ');
        } catch (Exception e) {
            return null;
        }
    }
}
