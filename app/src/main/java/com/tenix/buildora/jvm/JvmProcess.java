package com.tenix.buildora.jvm;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.util.List;
import java.util.Map;

/** Runs one external process with a timeout, cancel flag and bounded output. Pure Java (ProcessBuilder). */
public final class JvmProcess {

    public interface Cancel { boolean isCancelled(); }

    public static final class Result {
        public int exit = -1;
        public String output = "";
        public boolean timedOut, cancelled;
        /** The process could not be started at all (missing file, no exec permission, bad ELF). */
        public String startError;
        public long millis;
        /** Killed by a signal (exit code 128+n on Linux): 137 usually means SIGKILL = out of memory kill. */
        public boolean killedBySignal() { return exit > 128 && exit < 160; }
    }

    private JvmProcess() { }

    public static Result run(List<String> cmd, Map<String, String> env, File dir, long timeoutMs, Cancel cancel, int maxOutput) {
        final Result r = new Result();
        long t0 = System.currentTimeMillis();
        ProcessBuilder pb = new ProcessBuilder(cmd);
        pb.redirectErrorStream(true);
        if (dir != null) pb.directory(dir);
        if (env != null) pb.environment().putAll(env);
        final Process p;
        try { p = pb.start(); }
        catch (IOException e) { r.startError = String.valueOf(e.getMessage()); r.millis = System.currentTimeMillis() - t0; return r; }
        final ByteArrayOutputStream buf = new ByteArrayOutputStream();
        final int cap = maxOutput <= 0 ? 4 * 1024 * 1024 : maxOutput;
        Thread rd = new Thread(new Runnable() {
            @Override public void run() {
                byte[] b = new byte[8192];
                try (InputStream in = p.getInputStream()) {
                    int n;
                    while ((n = in.read(b)) > 0) synchronized (buf) { if (buf.size() < cap) buf.write(b, 0, Math.min(n, cap - buf.size())); }
                } catch (IOException ignored) { }
            }
        }, "proc-out");
        rd.setDaemon(true);
        rd.start();
        long end = timeoutMs > 0 ? t0 + timeoutMs : Long.MAX_VALUE;
        try {
            while (true) {
                try { r.exit = p.exitValue(); break; } catch (IllegalThreadStateException running) { /* still running */ }
                if (cancel != null && cancel.isCancelled()) { r.cancelled = true; break; }
                if (System.currentTimeMillis() > end) { r.timedOut = true; break; }
                Thread.sleep(40);
            }
        } catch (InterruptedException e) {
            r.cancelled = true;
        }
        if (r.cancelled || r.timedOut) {
            p.destroyForcibly();
            try { p.waitFor(); } catch (InterruptedException ignored) { }
        }
        try { rd.join(1500); } catch (InterruptedException ignored) { }
        synchronized (buf) { r.output = new String(buf.toByteArray(), java.nio.charset.StandardCharsets.UTF_8); }
        r.millis = System.currentTimeMillis() - t0;
        return r;
    }
}
