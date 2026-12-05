package com.tenix.buildora.jvm;

import com.tenix.buildora.build.CompilerProtocol;
import com.tenix.buildora.build.JavaCompilerRunner;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Runs ECJ and the annotation processors on a real JVM in a separate process:
 * {@code java <JvmOptions> -cp <host jar>:<ECJ jar> com.tenix.buildora.jvm.JvmCompileMain <args file> <result file>}.
 * The java home is a parameter, so the same code is tested with the sandbox JVM and runs with the Android JRE on the phone.
 * Pure Java (ProcessBuilder through {@link JvmProcess}).
 *
 * The host jar comes first on the class path: it carries the patched {@code JavacCompatFactory} that must win over the
 * ECJ jar. It does not contain the JSR 269 API: the runtime's own {@code java.compiler} module provides it.
 */
public final class JvmCompiler implements JavaCompilerRunner {

    public static final String MAIN = "com.tenix.buildora.jvm.JvmCompileMain";
    

    private final JvmRuntime runtime;
    private final File hostJar, ecjJar, workDir;
    private final JvmOptions options;
    private final long availableBytes;
    private final List<String> extraJvmArgs = new ArrayList<>();
    private int maxOutput = 2 * 1024 * 1024;

    public JvmCompiler(JvmRuntime runtime, File hostJar, File ecjJar, File workDir, JvmOptions options, long availableBytes) {
        this.runtime = runtime;
        this.hostJar = hostJar;
        this.ecjJar = ecjJar;
        this.workDir = workDir;
        this.options = options == null ? new JvmOptions() : options;
        this.availableBytes = availableBytes;
    }

    /** Extra JVM arguments placed after the standard options (tests use this for --limit-modules). */
    public JvmCompiler jvmArgs(String... a) { for (String s : a) extraJvmArgs.add(s); return this; }

    public int heapMb() { return options.heapMb > 0 ? options.heapMb : JvmOptions.autoHeapMb(availableBytes); }

    public String classPath() { return hostJar.getPath() + File.pathSeparator + ecjJar.getPath(); }

    /** The exact command line (also what the log shows when the JVM fails). */
    public List<String> command(File argsFile, File resultFile) {
        List<String> a = new ArrayList<>(extraJvmArgs);
        a.add("-cp");
        a.add(classPath());
        a.add(MAIN);
        a.add(argsFile.getPath());
        a.add(resultFile.getPath());
        return runtime.command(options, availableBytes, a);
    }

    public Map<String, String> environment() { return runtime.environment(); }

    /** For the log: "OpenJDK 17.0.19". */
    public String label() {
        String v = runtime.releaseValue("JAVA_VERSION");
        return "OpenJDK " + (v == null ? "?" : v);
    }

    /** null when everything needed exists, otherwise why the JVM cannot be started. */
    public String problem() {
        if (!runtime.isInstalled()) return "the JVM runtime is not installed (bin/java, lib/server/libjvm.so or lib/modules is missing)";
        if (hostJar == null || !hostJar.isFile()) return "the Buildora compiler jar for the JVM is missing: " + hostJar;
        if (ecjJar == null || !ecjJar.isFile()) return "the ECJ jar for the JVM is missing: " + ecjJar;
        return null;
    }

    @Override public Result run(String[] argv, long timeoutMs, final Cancel cancel) {
        Result r = new Result();
        r.memoryHint = JvmPolicy.memoryHint(heapMb());
        String problem = problem();
        if (problem != null) { r.unavailable = true; r.hint = problem; return r; }
        File req = new File(workDir, "jvm-request.txt");
        File res = new File(workDir, "jvm-result.txt");
        File started = new File(res.getPath() + JvmCompileMain.STARTED_SUFFIX);
        try {
            workDir.mkdirs();
            res.delete();
            started.delete();
            CompilerProtocol.writeArgs(req, argv);
        } catch (IOException e) {
            r.unavailable = true;
            r.hint = "cannot write the request file: " + e.getMessage();
            return r;
        }
        runtime.prepareExecutable();
        List<String> cmd = command(req, res);
        JvmProcess.Result p = JvmProcess.run(cmd, environment(), workDir, timeoutMs, new JvmProcess.Cancel() {
            @Override public boolean isCancelled() { return cancel != null && cancel.isCancelled(); }
        }, maxOutput);
        boolean wasStarted = started.isFile() || res.isFile() || startedMarkerSeen(p);
        started.delete();

        if (p.startError != null) {
            r.unavailable = true;
            r.hint = "cannot start " + runtime.java() + ": " + p.startError;
            return r;
        }
        if (p.cancelled) { r.cancelled = true; return r; }
        if (p.timedOut) { r.timedOut = true; r.output = p.output; return r; }

        if (res.isFile()) {
            try {
                Result x = CompilerProtocol.readResult(res);
                x.memoryHint = r.memoryHint;
                if (x.crash != null && JvmPolicy.isOutOfMemory(x.crash)) {
                    x.outOfMemory = true;
                    x.hint = JvmPolicy.memoryHint(heapMb());
                }
                return x;
            } catch (IOException e) {
                r.died = true;
                r.output = p.output;
                r.hint = "the result file could not be read: " + e.getMessage();
                return r;
            }
        }
        // No result file: the JVM either never ran our code, or died while compiling.
        r.output = p.output;
        if (JvmPolicy.isOutOfMemory(p.output) || p.exit == 137) {
            r.died = true;
            r.outOfMemory = true;
            r.hint = JvmPolicy.memoryHint(heapMb());
            return r;
        }
        if (!wasStarted) {
            // never reached JvmCompileMain: bad option, missing class, broken runtime -> let the caller fall back
            r.unavailable = true;
            String o = p.output == null ? "" : p.output.trim();
            r.hint = "the JVM exited with code " + p.exit + " before the compiler started" + (o.isEmpty() ? "" : ":\n" + trim(o, 800));
            return r;
        }
        r.died = true;
        r.hint = "the JVM stopped unexpectedly (exit code " + p.exit + (p.killedBySignal() ? ", signal " + (p.exit - 128) : "") + ")"
                + (p.output == null || p.output.trim().isEmpty() ? "" : ":\n" + trim(p.output.trim(), 800));
        return r;
    }

    /** JvmCompileMain prints this first line, so a run that printed it did reach our code. */
    private static boolean startedMarkerSeen(JvmProcess.Result p) {
        return p.output != null && p.output.contains(JvmCompileMain.STARTED_LINE);
    }

    private static String trim(String s, int n) { return s.length() <= n ? s : s.substring(0, n) + "\u2026"; }

    // ------------------------------------------------------------------ self-test

    /**
     * Starts {@code JvmCompileMain --selftest}: proves that the JVM, our jar, the ECJ jar and the runtime's
     * {@code java.compiler} module work together (a plain "java -version" cannot show that).
     */
    public JvmRuntime.Probe selfTest(long timeoutMs) {
        JvmRuntime.Probe pr = new JvmRuntime.Probe();
        String problem = problem();
        if (problem != null) { pr.problem = problem; return pr; }
        runtime.prepareExecutable();
        workDir.mkdirs();
        List<String> a = new ArrayList<>(extraJvmArgs);
        a.add("-cp");
        a.add(classPath());
        a.add(MAIN);
        a.add("--selftest");
        List<String> cmd = runtime.command(options, availableBytes, a);
        JvmProcess.Result r = JvmProcess.run(cmd, environment(), workDir, timeoutMs, null, 64 * 1024);
        pr.command = JvmRuntime.join(cmd);
        pr.exit = r.exit;
        pr.output = r.output;
        pr.millis = r.millis;
        pr.timedOut = r.timedOut;
        pr.startError = r.startError;
        pr.ok = r.startError == null && !r.timedOut && r.exit == 0 && r.output.contains(JvmCompileMain.SELFTEST_OK);
        if (r.startError != null) pr.problem = "cannot start bin/java: " + r.startError;
        else if (r.timedOut) pr.problem = "the self-test did not finish in " + (timeoutMs / 1000) + " s";
        else if (!pr.ok) pr.problem = "the self-test failed (exit code " + r.exit + ")" + (r.output.trim().isEmpty() ? "" : ": " + trim(r.output.trim().replace('\n', ' '), 300));
        return pr;
    }
}
