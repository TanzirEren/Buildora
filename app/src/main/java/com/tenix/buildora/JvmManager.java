package com.tenix.buildora;

import android.app.ActivityManager;
import android.content.Context;
import android.os.Build;

import com.tenix.buildora.core.FileUtil;
import com.tenix.buildora.core.Net;
import com.tenix.buildora.core.Prefs;
import com.tenix.buildora.build.Toolchain;
import com.tenix.buildora.jvm.JvmCatalog;
import com.tenix.buildora.jvm.JvmCompiler;
import com.tenix.buildora.jvm.JvmPolicy;
import com.tenix.buildora.jvm.JvmOptions;
import com.tenix.buildora.jvm.JvmRuntime;
import com.tenix.buildora.jvm.TarExtract;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;

/** Android glue for the optional JVM runtime: where it lives, download/install, memory options and the "Test JVM" report. */
public final class JvmManager {

    public static final int[] HEAP_MB = {0, 512, 768, 1024, 1536};
    public static final String[] HEAP_LABELS = {"Auto (half of free memory, 256-1536 MB)", "512 MB", "768 MB", "1024 MB", "1536 MB"};

    public interface Progress { void onStage(String stage, long done, long total); }

    private JvmManager() { }

    public static JvmCatalog.Entry entry() { return JvmCatalog.forAbis(Build.SUPPORTED_ABIS); }

    public static File home(Context c, JvmCatalog.Entry e) { return new File(new File(c.getFilesDir(), "jvm"), e.id); }

    /** The installed runtime for this device, or null. */
    public static JvmRuntime installed(Context c) {
        JvmCatalog.Entry e = entry();
        if (e == null) return null;
        JvmRuntime rt = new JvmRuntime(home(c, e));
        return rt.isInstalled() ? rt : null;
    }

    public static JvmOptions options(Context c) {
        JvmOptions o = new JvmOptions();
        int idx = Math.max(0, Math.min(HEAP_MB.length - 1, Prefs.num(c, Prefs.JVM_HEAP, 0)));
        o.heapMb = HEAP_MB[idx];
        File tmp = new File(c.getCacheDir(), "jvm-tmp");
        tmp.mkdirs();
        o.tmpDir = tmp.getPath();
        return o;
    }

    public static JvmPolicy.Mode mode(Context c) { return JvmPolicy.Mode.fromIndex(Prefs.num(c, Prefs.APT_RUNTIME, 0)); }

    /** A compiler that runs annotation processing on the installed runtime, or null when none is installed. */
    public static JvmCompiler compiler(Context c, File workDir) {
        JvmRuntime rt = installed(c);
        if (rt == null) return null;
        return new JvmCompiler(rt, Toolchain.jvmHostJar(c), Toolchain.ecjJar(c), workDir, options(c), availMem(c));
    }

    /** Identifies this installation plus our jars: a cached self-test result is only valid for the same key. */
    private static String cacheKey(Context c, JvmRuntime rt) {
        File h = Toolchain.jvmHostJar(c), e = Toolchain.ecjJar(c);
        return JvmPolicy.cacheKey(rt.info(), rt.releaseValue("JAVA_VERSION"), h.length() + ":" + h.lastModified() + ":" + e.length());
    }

    /**
     * What the build needs to know: installed? self-test passed? The self-test (starts our compiler class on the
     * runtime, about a second) runs once per installation and is cached; reinstalling or a new Buildora jar re-tests.
     * Blocking: call from the build thread.
     */
    public static JvmPolicy.Status status(Context c) {
        JvmRuntime rt = installed(c);
        if (rt == null) return JvmPolicy.Status.notInstalled();
        String v = rt.releaseValue("JAVA_VERSION");
        String label = "OpenJDK " + (v == null ? "?" : v);
        String key = cacheKey(c, rt);
        String cached = Prefs.str(c, Prefs.JVM_SELFTEST, "");
        if (cached.startsWith(key + "=")) {
            String r = cached.substring(key.length() + 1);
            return r.equals("ok") ? JvmPolicy.Status.ready(label) : JvmPolicy.Status.failed(label, r);
        }
        JvmCompiler jc = compiler(c, new File(c.getCacheDir(), "jvm-selftest"));
        JvmRuntime.Probe pr = jc == null ? null : jc.selfTest(60000);
        boolean ok = pr != null && pr.ok;
        String problem = ok ? null : (pr == null ? "the JVM runtime is not installed" : pr.problem);
        Prefs.put(c, Prefs.JVM_SELFTEST, key + "=" + (ok ? "ok" : problem == null ? "failed" : problem.replace('\n', ' ')));
        return ok ? JvmPolicy.Status.ready(label) : JvmPolicy.Status.failed(label, problem);
    }

    /** The JVM failed to start during a build: the next build tests it again instead of trusting an old "ok". */
    public static void forgetSelfTest(Context c) { Prefs.put(c, Prefs.JVM_SELFTEST, ""); }

    public static long availMem(Context c) {
        ActivityManager.MemoryInfo mi = new ActivityManager.MemoryInfo();
        ((ActivityManager) c.getSystemService(Context.ACTIVITY_SERVICE)).getMemoryInfo(mi);
        return mi.availMem;
    }

    public static long totalMem(Context c) {
        ActivityManager.MemoryInfo mi = new ActivityManager.MemoryInfo();
        ((ActivityManager) c.getSystemService(Context.ACTIVITY_SERVICE)).getMemoryInfo(mi);
        return mi.totalMem;
    }

    /** Downloads and installs the runtime for this device. Blocking: call from a worker thread. */
    public static void install(Context c, final Progress p) throws IOException {
        final JvmCatalog.Entry e = entry();
        if (e == null) throw new IOException("No Java runtime is available for this CPU (" + join(Build.SUPPORTED_ABIS) + ")");
        long need = 400L * 1024 * 1024;
        if (c.getFilesDir().getUsableSpace() < need)
            throw new IOException("Not enough free storage: about 400 MB are needed while installing");
        File archive = new File(c.getCacheDir(), e.id + ".tar.xz");
        try {
            if (!Net.download(e.url, archive, new Net.Progress() {
                @Override public void onBytes(long done, long total) { if (p != null) p.onStage("Downloading", done, total > 0 ? total : e.size); }
            })) throw new IOException("Download failed (the file was not found at " + e.url + ")");
            if (p != null) p.onStage("Checking and unpacking", 0, 0);
            JvmRuntime.install(archive, home(c, e), e.sha256, e.id, e.javaVersion, new TarExtract.Progress() {
                @Override public void onBytes(long done, long total) { if (p != null) p.onStage("Unpacking", done, 0); }
            });
        } finally {
            archive.delete();
        }
    }

    public static void remove(Context c) {
        JvmCatalog.Entry e = entry();
        if (e != null) new JvmRuntime(home(c, e)).remove();
        FileUtil.deleteRecursive(new File(c.getCacheDir(), "jvm-tmp"));
    }

    /** Runs the self-test and returns a plain-text report the user can copy and send back. Blocking. */
    public static String test(Context c) {
        StringBuilder sb = new StringBuilder();
        JvmCatalog.Entry e = entry();
        sb.append("BUILDORA-JVM-TEST 1\n");
        sb.append("device: ").append(Build.MANUFACTURER).append(' ').append(Build.MODEL).append('\n');
        sb.append("android: ").append(Build.VERSION.RELEASE).append(" (API ").append(Build.VERSION.SDK_INT).append(")\n");
        sb.append("abis: ").append(join(Build.SUPPORTED_ABIS)).append('\n');
        sb.append("memory: free ").append(FileUtil.human(availMem(c))).append(" of ").append(FileUtil.human(totalMem(c))).append('\n');
        if (e == null) { sb.append("result: FAIL - no runtime for this CPU\n"); return sb.toString(); }
        File home = home(c, e);
        JvmRuntime rt = new JvmRuntime(home);
        sb.append("runtime: ").append(e.id).append(" expected ").append(e.javaVersion).append('\n');
        sb.append("home: ").append(home).append('\n');
        if (!rt.isInstalled()) { sb.append("result: FAIL - runtime is not installed\n"); return sb.toString(); }
        sb.append("info: ").append(rt.info()).append('\n');
        sb.append("release: ").append(rt.releaseValue("JAVA_VERSION")).append(" / ").append(rt.releaseValue("OS_ARCH")).append(" / javac module: ")
                .append(rt.hasModule("jdk.compiler")).append('\n');
        File java = rt.java();
        sb.append("bin/java: ").append(java.length()).append(" bytes, canExecute=").append(java.canExecute()).append(", ELF machine=")
                .append(elfMachine(java)).append(" (183 = arm64, 40 = arm32, 62 = x86_64)\n");
        JvmOptions o = options(c);
        JvmRuntime.Probe pr = rt.probe(o, availMem(c), 60000);
        sb.append("command: ").append(pr.command).append('\n');
        sb.append("exit code: ").append(pr.exit).append("   time: ").append(pr.millis).append(" ms\n");
        sb.append("output:\n").append(pr.output.trim()).append('\n');
        sb.append(pr.ok ? "result: OK\n" : "result: FAIL - " + pr.problem + "\n");
        // Phase 1: our compiler entry point + ECJ + the runtime's java.compiler on this runtime
        JvmCompiler jc = compiler(c, new File(c.getCacheDir(), "jvm-selftest"));
        if (jc != null) {
            sb.append("--- compiler self-test (Buildora jar + ECJ + java.compiler) ---\n");
            sb.append("host jar: ").append(Toolchain.jvmHostJar(c).length()).append(" bytes, ECJ jar: ").append(Toolchain.ecjJar(c).length()).append(" bytes\n");
            JvmRuntime.Probe st = jc.selfTest(60000);
            sb.append("command: ").append(st.command).append('\n');
            sb.append("exit code: ").append(st.exit).append("   time: ").append(st.millis).append(" ms\n");
            sb.append("output:\n").append(st.output.trim()).append('\n');
            sb.append(st.ok ? "compiler self-test: OK\n" : "compiler self-test: FAIL - " + st.problem + "\n");
            Prefs.put(c, Prefs.JVM_SELFTEST, "");          // the next build re-tests with fresh data
        }
        sb.append("runtime for annotation processing: ").append(mode(c).name()).append('\n');
        return sb.toString();
    }

    private static int elfMachine(File f) {
        try (FileInputStream in = new FileInputStream(f)) {
            byte[] h = new byte[20];
            if (in.read(h) < 20 || h[0] != 0x7f || h[1] != 'E') return -1;
            return (h[18] & 0xff) | ((h[19] & 0xff) << 8);
        } catch (IOException e) { return -2; }
    }

    private static String join(String[] a) {
        StringBuilder sb = new StringBuilder();
        for (String s : a) { if (sb.length() > 0) sb.append(','); sb.append(s); }
        return sb.toString();
    }
}
