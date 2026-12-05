package com.tenix.buildora.build;

import org.eclipse.jdt.core.compiler.CompilationProgress;
import org.eclipse.jdt.core.compiler.batch.BatchCompiler;

import java.io.PrintWriter;
import java.io.StringWriter;

/** Runs ECJ in the current process on a thread with a big stack (deeply nested expressions). */
public final class CompilerWorker implements JavaCompilerRunner {

    private static final long STACK = 512L * 1024 * 1024;
    private final long stack;

    public CompilerWorker() { this(STACK); }

    /** @param stackBytes stack size of the compiler thread (a JVM needs less than ART: 128 MB is plenty) */
    public CompilerWorker(long stackBytes) { this.stack = stackBytes > 0 ? stackBytes : STACK; }

    @Override public Result run(final String[] argv, final long timeoutMs, final Cancel cancel) {
        final Result r = new Result();
        final StringWriter sw = new StringWriter();
        final Throwable[] fail = new Throwable[1];
        Thread t = new Thread(null, new Runnable() {
            @Override public void run() {
                try {
                    PrintWriter pw = new PrintWriter(sw, true);
                    r.ok = BatchCompiler.compile(argv, pw, pw, new CompilationProgress() {
                        @Override public void begin(int remainingWork) { }
                        @Override public void done() { }
                        @Override public boolean isCanceled() { return cancel != null && cancel.isCancelled(); }
                        @Override public void setTaskName(String name) { }
                        @Override public void worked(int workIncrement, int remainingWork) { }
                    });
                } catch (Throwable e) {
                    fail[0] = e;
                }
            }
        }, "ecj", stack);
        t.setDaemon(true);
        t.start();
        try {
            t.join(timeoutMs > 0 ? timeoutMs : 0);
        } catch (InterruptedException e) {
            r.cancelled = true;
            return r;
        }
        if (t.isAlive()) {                      // cannot kill a thread safely: report and let the caller decide
            r.timedOut = true;
            r.output = sw.toString();
            return r;
        }
        r.output = sw.toString();
        if (fail[0] != null) {
            StringWriter ew = new StringWriter();
            fail[0].printStackTrace(new PrintWriter(ew));
            r.crash = fail[0] + "\n" + ew;
            r.ok = false;
        }
        if (cancel != null && cancel.isCancelled()) r.cancelled = true;
        return r;
    }

    // ------------------------------------------------------------------ file protocol (see CompilerProtocol)

    public static String[] readArgs(java.io.File f) throws java.io.IOException { return CompilerProtocol.readArgs(f); }
    public static void writeArgs(java.io.File f, String[] argv) throws java.io.IOException { CompilerProtocol.writeArgs(f, argv); }
    public static void writeResult(java.io.File f, Result r) throws java.io.IOException { CompilerProtocol.writeResult(f, r); }
    public static Result readResult(java.io.File f) throws java.io.IOException { return CompilerProtocol.readResult(f); }
}
