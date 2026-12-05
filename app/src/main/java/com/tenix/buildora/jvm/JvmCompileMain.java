package com.tenix.buildora.jvm;

import com.tenix.buildora.build.CompilerProtocol;
import com.tenix.buildora.build.CompilerWorker;
import com.tenix.buildora.build.JavaCompilerRunner;

import java.io.File;
import java.io.PrintWriter;
import java.io.StringWriter;

/**
 * Entry point that runs on a real JVM (not part of the Android app's own code path).
 * {@code JvmCompileMain <args file> <result file>}: reads the same ECJ argument file as the ":apt" process,
 * runs ECJ (which drives the annotation processors through ProcessorHost, writing its AptReport events
 * to the file named in the arguments) and writes the result file.
 * {@code JvmCompileMain --selftest}: checks that ECJ and the JSR 269 API load, prints {@link #SELFTEST_OK}.
 *
 * Android-free. Built into buildora-jvmhost.jar, which does not contain the javax.* shim: the JVM provides java.compiler.
 */
public final class JvmCompileMain {

    public static final String STARTED_SUFFIX = ".started";
    public static final String STARTED_LINE = "BUILDORA-JVM-STARTED";
    public static final String SELFTEST_OK = "BUILDORA-JVM-SELFTEST OK";
    /** 128 MB: ECJ needs a big stack for deeply nested expressions; a JVM does not need ART's 512 MB. */
    private static final long STACK = 128L * 1024 * 1024;

    private JvmCompileMain() { }

    public static void main(String[] a) {
        if (a.length >= 1 && a[0].equals("--selftest")) { selfTest(); return; }
        if (a.length < 2) {
            System.err.println("usage: JvmCompileMain <args file> <result file> | --selftest");
            System.exit(64);
            return;
        }
        File req = new File(a[0]), res = new File(a[1]);
        System.out.println(STARTED_LINE);
        System.out.flush();
        try { new File(res.getPath() + STARTED_SUFFIX).createNewFile(); } catch (Throwable ignored) { }
        JavaCompilerRunner.Result r;
        try {
            r = new CompilerWorker(STACK).run(CompilerProtocol.readArgs(req), 0, null);
        } catch (Throwable t) {
            r = new JavaCompilerRunner.Result();
            r.ok = false;
            r.crash = trace(t);
        }
        try {
            CompilerProtocol.writeResultAtomic(res, r);
        } catch (Throwable t) {
            System.err.println("cannot write the result file: " + t);
            System.exit(2);
        }
        System.exit(0);          // processors may leave non-daemon threads behind
    }

    private static void selfTest() {
        StringBuilder sb = new StringBuilder();
        boolean ok = true;
        sb.append("java.version=").append(System.getProperty("java.version")).append('\n');
        sb.append("java.vm.name=").append(System.getProperty("java.vm.name")).append('\n');
        String[] need = {"javax.annotation.processing.Processor", "javax.lang.model.SourceVersion", "javax.tools.Diagnostic",
                "org.eclipse.jdt.core.compiler.batch.BatchCompiler", "org.eclipse.jdt.internal.compiler.apt.model.JavacCompatFactory",
                "com.tenix.buildora.apt.ProcessorHost"};
        for (String n : need) {
            try { Class.forName(n, false, JvmCompileMain.class.getClassLoader()); sb.append("class ").append(n).append(": ok\n"); }
            catch (Throwable t) { ok = false; sb.append("class ").append(n).append(": MISSING ").append(t).append('\n'); }
        }
        try {
            StringWriter sw = new StringWriter();
            PrintWriter pw = new PrintWriter(sw, true);
            Class<?> bc = Class.forName("org.eclipse.jdt.core.compiler.batch.BatchCompiler");
            bc.getMethod("compile", String[].class, PrintWriter.class, PrintWriter.class, Class.forName("org.eclipse.jdt.core.compiler.CompilationProgress"))
                    .invoke(null, new String[]{"-version"}, pw, pw, null);
            String v = sw.toString().trim().replace('\n', ' ');
            sb.append("ecj: ").append(v).append('\n');
            if (v.isEmpty()) ok = false;
        } catch (Throwable t) { ok = false; sb.append("ecj: FAILED ").append(t).append('\n'); }
        sb.append(ok ? SELFTEST_OK : "BUILDORA-JVM-SELFTEST FAIL").append('\n');
        System.out.print(sb);
        System.out.flush();
        System.exit(ok ? 0 : 1);
    }

    private static String trace(Throwable t) {
        StringWriter sw = new StringWriter();
        t.printStackTrace(new PrintWriter(sw));
        return t + "\n" + sw;
    }
}
