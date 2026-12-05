import com.tenix.buildora.build.CompilerProtocol;
import com.tenix.buildora.build.JavaCompilerRunner;
import com.tenix.buildora.core.FileUtil;
import com.tenix.buildora.jvm.*;
import com.tenix.buildora.jvm.JvmPolicy.Mode;

import java.io.File;
import java.util.*;

/**
 * Phase 1 tests: JvmPolicy (Auto/ART/JVM x installed/missing/self-test failed), JvmCompiler (command, environment, java home
 * parameter, result protocol, timeout, kill, cancel, crash, out-of-memory, start failure) with fake and REAL runtimes.
 * Real runtime = the sandbox JVM (JVM_HOME); it is NOT the Android JRE (ARM binaries cannot run here).
 * Env: JVM_HOME, HOST_JAR (buildora-jvmhost.jar), ECJ_JAR, WORK.
 */
public class JvmCompilerTest {
    static int ok, bad;
    static void check(String name, boolean c) { if (c) ok++; else { bad++; System.out.println("FAIL: " + name); } }
    static File work(String n) { File f = new File(System.getenv("WORK"), n); FileUtil.deleteRecursive(f); f.mkdirs(); return f; }
    static void write(File f, String s, boolean exec) throws Exception { f.getParentFile().mkdirs(); FileUtil.writeText(f, s); if (exec) f.setExecutable(true, false); }

    static File fake(String name, String script) throws Exception {
        File d = work(name);
        write(new File(d, "bin/java"), script, true);
        write(new File(d, "lib/server/libjvm.so"), "x", false);
        write(new File(d, "lib/modules"), "x", false);
        write(new File(d, "release"), "JAVA_VERSION=\"17.0.19\"\nOS_ARCH=\"aarch64\"\nMODULES=\"java.base java.compiler\"\n", false);
        return d;
    }

    static File host, ecj;
    static JvmCompiler jc(File home, File dir, int heap) {
        JvmOptions o = new JvmOptions(); o.heapMb = heap;
        return new JvmCompiler(new JvmRuntime(home), host, ecj, dir, o, 2L << 30);
    }

    static JavaCompilerRunner.Result runFake(String name, String script, long timeout, JavaCompilerRunner.Cancel cancel) throws Exception {
        File home = fake(name, "#!/bin/bash\n" + script + "\n");
        File w = work(name + "-w");
        return jc(home, w, 300).run(new String[]{"-1.8", "x.java"}, timeout, cancel);
    }

    public static void main(String[] a) throws Exception {
        host = new File(System.getenv("HOST_JAR")); ecj = new File(System.getenv("ECJ_JAR"));
        File realHome = new File(System.getenv("JVM_HOME"));
        policy();
        protocol();
        command(realHome);
        fakeRuntimes();
        realJvm(realHome);
        arrayModel(realHome);
        System.out.println("jvm compiler tests: " + ok + " passed, " + bad + " failed");
        System.exit(bad == 0 ? 0 : 1);
    }

    // ------------------------------------------------------------------ selection / fallback matrix
    static void policy() {
        JvmPolicy.Status none = JvmPolicy.Status.notInstalled();
        JvmPolicy.Status good = JvmPolicy.Status.ready("OpenJDK 17.0.19");
        JvmPolicy.Status failed = JvmPolicy.Status.failed("OpenJDK 17.0.19", "the self-test failed (exit code 1)");
        JvmPolicy.Status untested = new JvmPolicy.Status(); untested.installed = true; untested.label = "OpenJDK 17.0.19";

        // AUTO
        JvmPolicy.Decision d = JvmPolicy.decide(Mode.AUTO, good);
        check("auto + ready -> JVM", d.useJvm && !d.fail && d.log.equals("Annotation processing runs on the JVM (OpenJDK 17.0.19)"));
        d = JvmPolicy.decide(Mode.AUTO, none);
        check("auto + not installed -> ART with reason", !d.useJvm && !d.fail && d.reason.contains("not installed"));
        d = JvmPolicy.decide(Mode.AUTO, failed);
        check("auto + self-test failed -> ART with the reason", !d.useJvm && !d.fail && d.reason.contains("self-test failed"));
        d = JvmPolicy.decide(Mode.AUTO, untested);
        check("auto + not yet tested -> ART (never trust an untested runtime)", !d.useJvm && !d.fail);
        // ART
        for (JvmPolicy.Status s : new JvmPolicy.Status[]{none, good, failed, untested}) {
            d = JvmPolicy.decide(Mode.ART, s);
            check("ART never uses the JVM (" + s.problem + ")", !d.useJvm && !d.fail && d.reason == null);
        }
        // JVM
        d = JvmPolicy.decide(Mode.JVM, good);
        check("JVM + ready -> JVM", d.useJvm && !d.fail);
        d = JvmPolicy.decide(Mode.JVM, none);
        check("JVM + not installed -> clear failure, no fallback", d.fail && !d.useJvm && d.error.contains("not installed") && d.error.contains("Auto"));
        d = JvmPolicy.decide(Mode.JVM, failed);
        check("JVM + self-test failed -> failure names the problem", d.fail && d.error.contains("self-test failed") && !d.error.contains(".."));
        d = JvmPolicy.decide(Mode.JVM, untested);
        check("JVM + untested -> failure", d.fail);
        check("null mode / null status are safe", !JvmPolicy.decide(null, null).useJvm && !JvmPolicy.decide(null, null).fail);
        // start failure during a build
        d = JvmPolicy.afterStartFailure(Mode.AUTO, "cannot start bin/java", "OpenJDK 17");
        check("start failure in Auto -> fallback line", !d.fail && d.log.contains("using ART"));
        d = JvmPolicy.afterStartFailure(Mode.JVM, "cannot start bin/java", "OpenJDK 17");
        check("start failure in JVM mode -> fail", d.fail && d.error.contains("cannot start bin/java"));
        check("mode index mapping", Mode.fromIndex(0) == Mode.AUTO && Mode.fromIndex(1) == Mode.ART && Mode.fromIndex(2) == Mode.JVM && Mode.fromIndex(99) == Mode.AUTO);
        check("labels match modes", JvmPolicy.LABELS.length == Mode.values().length);
        // self-test cache key changes with every reinstall / new jar
        Map<String, String> i1 = new HashMap<>(); i1.put("id", "jre17-arm64"); i1.put("installed", "2026-12-01"); i1.put("sha256", "abc"); i1.put("version", "17");
        Map<String, String> i2 = new HashMap<>(i1); i2.put("installed", "2026-12-02");
        check("cache key differs after reinstall", !JvmPolicy.cacheKey(i1, "17.0.19", "h1").equals(JvmPolicy.cacheKey(i2, "17.0.19", "h1")));
        check("cache key differs with a new host jar", !JvmPolicy.cacheKey(i1, "17.0.19", "h1").equals(JvmPolicy.cacheKey(i1, "17.0.19", "h2")));
        check("cache key stable", JvmPolicy.cacheKey(i1, "17.0.19", "h1").equals(JvmPolicy.cacheKey(new HashMap<>(i1), "17.0.19", "h1")));
        check("OOM detection", JvmPolicy.isOutOfMemory("java.lang.OutOfMemoryError: Java heap space") && JvmPolicy.isOutOfMemory("GC overhead limit exceeded") && !JvmPolicy.isOutOfMemory("boom"));
        check("memory hint names the limit and the setting", JvmPolicy.memoryHint(560).contains("560 MB") && JvmPolicy.memoryHint(560).contains("JVM memory limit"));
    }

    // ------------------------------------------------------------------ file protocol
    static void protocol() throws Exception {
        File d = work("proto");
        JavaCompilerRunner.Result r = new JavaCompilerRunner.Result(); r.ok = true; r.output = "warn: a\n\tb\n";
        File f = new File(d, "r1"); CompilerProtocol.writeResultAtomic(f, r);
        JavaCompilerRunner.Result x = CompilerProtocol.readResult(f);
        check("result ok round trip", x.ok && x.crash == null && x.output.equals("warn: a\n\tb\n") && !new File(d, "r1.tmp").exists());
        r = new JavaCompilerRunner.Result(); r.output = "1 problem";
        CompilerProtocol.writeResult(f, r);
        x = CompilerProtocol.readResult(f);
        check("result fail round trip", !x.ok && x.crash == null && x.output.equals("1 problem"));
        r = new JavaCompilerRunner.Result(); r.crash = "java.lang.StackOverflowError\n\tat x";
        CompilerProtocol.writeResult(f, r);
        x = CompilerProtocol.readResult(f);
        check("result crash round trip", !x.ok && x.crash.startsWith("java.lang.StackOverflowError") && x.crash.contains("at x"));
        String[] argv = {"-1.8", "-A=a b", "-d", "/tmp/with space/\u00e4\u00f6", "Src.java"};
        File af = new File(d, "args"); CompilerProtocol.writeArgs(af, argv);
        check("args round trip incl. spaces and non-ASCII", Arrays.equals(argv, CompilerProtocol.readArgs(af)));
    }

    // ------------------------------------------------------------------ command / environment / java home
    static void command(File realHome) throws Exception {
        File home = fake("cmd-home", "#!/bin/bash\nexit 0\n");
        File w = work("cmd-w");
        JvmCompiler c = jc(home, w, 640).jvmArgs("--limit-modules", "java.base");
        List<String> cmd = c.command(new File(w, "req"), new File(w, "res"));
        check("command starts with the java home's bin/java", cmd.get(0).equals(new File(home, "bin/java").getPath()));
        check("command has -Xmx from the heap choice", cmd.contains("-Xmx640m") && c.heapMb() == 640);
        int cp = cmd.indexOf("-cp"), main = cmd.indexOf(JvmCompiler.MAIN);
        check("-cp is followed by host jar BEFORE the ECJ jar", cp > 0 && cmd.get(cp + 1).equals(host.getPath() + File.pathSeparator + ecj.getPath()));
        check("main class then request then result", main == cp + 2 && cmd.get(main + 1).endsWith("req") && cmd.get(main + 2).endsWith("res") && main + 3 == cmd.size());
        check("extra JVM args come before -cp", cmd.indexOf("--limit-modules") > 0 && cmd.indexOf("--limit-modules") < cp);
        check("no jsr269 jar on the JVM class path", !c.classPath().contains("jsr269"));
        Map<String, String> env = c.environment();
        check("environment: JAVA_HOME and LD_LIBRARY_PATH from the runtime", env.get("JAVA_HOME").equals(home.getPath())
                && env.get("LD_LIBRARY_PATH").contains(new File(home, "lib/server").getPath()));
        check("label shows the runtime version", c.label().equals("OpenJDK 17.0.19"));
        JvmCompiler other = jc(realHome, w, 0);
        check("java home is a parameter (other home, other command)", other.command(new File("a"), new File("b")).get(0).startsWith(realHome.getPath()));
        check("auto heap used when 0", other.heapMb() == JvmOptions.autoHeapMb(2L << 30));
        // problems are reported before anything is started
        check("missing host jar -> problem", new JvmCompiler(new JvmRuntime(home), new File("/nope/h.jar"), ecj, w, null, 1L << 30).problem().contains("compiler jar"));
        check("missing ECJ jar -> problem", new JvmCompiler(new JvmRuntime(home), host, new File("/nope/e.jar"), w, null, 1L << 30).problem().contains("ECJ jar"));
        check("not installed runtime -> problem", new JvmCompiler(new JvmRuntime(new File("/nope/jre")), host, ecj, w, null, 1L << 30).problem().contains("not installed"));
        JavaCompilerRunner.Result r = new JvmCompiler(new JvmRuntime(new File("/nope/jre")), host, ecj, w, null, 1L << 30).run(new String[]{"x"}, 1000, null);
        check("run() with a missing runtime is 'unavailable' (so Auto can fall back)", r.unavailable && r.hint != null);
    }

    // ------------------------------------------------------------------ fake runtimes: exit codes, kill, cancel, start failure
    static void fakeRuntimes() throws Exception {
        JavaCompilerRunner.Result r;
        r = runFake("f-ok", "RES=\"${@: -1}\"; touch \"$RES.started\"; printf 'ok\\nall fine\\n' > \"$RES\"; exit 0", 20000, null);
        check("fake: ok result", r.ok && r.output.equals("all fine\n") && !r.unavailable && !r.died);
        r = runFake("f-fail", "RES=\"${@: -1}\"; touch \"$RES.started\"; printf 'fail\\nX.java:1: error\\n' > \"$RES\"; exit 0", 20000, null);
        check("fake: compile errors are a normal failure (never unavailable, never a reason to fall back)", !r.ok && !r.unavailable && !r.died && r.output.contains("X.java:1: error"));
        r = runFake("f-crash", "RES=\"${@: -1}\"; touch \"$RES.started\"; printf 'crash\\njava.lang.StackOverflowError\\n\\tat x\\n' > \"$RES\"; exit 0", 20000, null);
        check("fake: crash text", !r.ok && r.crash.contains("StackOverflowError") && !r.outOfMemory);
        r = runFake("f-oomres", "RES=\"${@: -1}\"; touch \"$RES.started\"; printf 'crash\\njava.lang.OutOfMemoryError: Java heap space\\n' > \"$RES\"; exit 0", 20000, null);
        check("fake: OutOfMemoryError in the result -> outOfMemory + hint with the -Xmx value", r.outOfMemory && r.hint.contains("300 MB") && r.hint.contains("JVM memory limit"));
        r = runFake("f-137", "RES=\"${@: -1}\"; touch \"$RES.started\"; kill -9 $$", 20000, null);
        check("fake: killed by the system (signal 9) -> died + out of memory hint", r.died && r.outOfMemory && r.hint.contains("300 MB"));
        r = runFake("f-137b", "exit 137", 20000, null);
        check("fake: exit code 137 -> died + out of memory hint", r.died && r.outOfMemory);
        r = runFake("f-oomtext", "RES=\"${@: -1}\"; touch \"$RES.started\"; echo 'Terminating due to java.lang.OutOfMemoryError: Java heap space'; exit 3", 20000, null);
        check("fake: OOM text on the console, no result -> died + outOfMemory", r.died && r.outOfMemory);
        r = runFake("f-seg", "RES=\"${@: -1}\"; touch \"$RES.started\"; kill -11 $$", 20000, null);
        check("fake: other signal (SIGSEGV) -> died, not out of memory, hint names the signal", r.died && !r.outOfMemory && r.hint.contains("signal 11"));
        r = runFake("f-nomain", "echo 'Error: Could not find or load main class com.tenix.buildora.jvm.JvmCompileMain'; exit 1", 20000, null);
        check("fake: JVM never reached our code -> unavailable (fallback) with the JVM's message", r.unavailable && !r.died && r.hint.contains("Could not find or load main class"));
        r = runFake("f-badopt", "echo 'Unrecognized option: -XX:Nope' >&2; exit 1", 20000, null);
        check("fake: bad VM option -> unavailable", r.unavailable && r.hint.contains("Unrecognized option"));
        // start failure: a bin/java that is not executable at all
        File home = fake("f-noexec", "not a program");
        File java = new File(home, "bin/java"); java.setExecutable(false, false);
        JavaCompilerRunner.Result nx = jc(home, work("f-noexec-w"), 300).run(new String[]{"x"}, 5000, null);
        check("not executable bin/java is made executable or reported 'unavailable'", nx.unavailable || nx.died || nx.output != null);
        File bad = fake("f-elf", "\u0000ELF-garbage-not-a-script");
        JavaCompilerRunner.Result bx = jc(bad, work("f-elf-w"), 300).run(new String[]{"x"}, 5000, null);
        check("exec format error -> unavailable (fallback)", bx.unavailable && bx.hint != null);
        // timeout + kill
        File marker = new File(System.getenv("WORK"), "t-alive");
        marker.delete();
        long t0 = System.currentTimeMillis();
        r = runFake("f-slow", "RES=\"${@: -1}\"; touch \"$RES.started\"; sleep 30; touch " + marker.getPath(), 1500, null);
        long took = System.currentTimeMillis() - t0;
        check("timeout: timedOut flag, returns near the limit (" + took + " ms)", r.timedOut && took < 12000);
        Thread.sleep(300);
        check("timeout: the process is killed (never reaches the end of the script)", !marker.exists());
        // cancel
        final boolean[] cancelled = {false};
        new Thread(new Runnable() { public void run() { try { Thread.sleep(700); } catch (InterruptedException e) { } cancelled[0] = true; } }).start();
        t0 = System.currentTimeMillis();
        r = runFake("f-cancel", "RES=\"${@: -1}\"; touch \"$RES.started\"; sleep 30", 60000, new JavaCompilerRunner.Cancel() { public boolean isCancelled() { return cancelled[0]; } });
        took = System.currentTimeMillis() - t0;
        check("cancel: cancelled flag and the process is stopped quickly (" + took + " ms)", r.cancelled && !r.timedOut && took < 10000);
        // the request file the JVM reads is exactly the ECJ argv
        File home2 = fake("f-argv", "#!/bin/bash\nREQ=\"${@: -2:1}\"; RES=\"${@: -1}\"; touch \"$RES.started\"; { echo ok; cat \"$REQ\"; } > \"$RES\"\n");
        r = jc(home2, work("f-argv-w"), 300).run(new String[]{"-1.8", "-d", "out dir", "A.java"}, 20000, null);
        check("the JVM receives the ECJ argv through the request file", r.ok && r.output.equals("-1.8\n-d\nout dir\nA.java\n"));
    }

    // ------------------------------------------------------------------ ECJ annotation model: annotation-array members (what Room's box() reads)
    /**
     * Room 2.6.1 fails on ART with a NullPointerException because its box() returns null for annotation-array members
     * (Index[], ForeignKey[]). This checks the ECJ side of that on a desktop: AnnotationMirror values, defaults and the
     * getAnnotation() proxy for members shaped like Room's @Entity, in process and on the JVM. It is NOT Room itself
     * (Room's jars cannot be downloaded in the sandbox).
     */
    static void arrayModel(File home) throws Exception {
        File w = work("arr"), fx = new File("tests/apt/fixtures/arr").getAbsoluteFile(), cls = new File(w, "cls");
        cls.mkdirs();
        String android = System.getenv("ANDROID_JAR");
        List<String> c = new ArrayList<>(Arrays.asList("-1.8", "-proc:none", "-nowarn", "-d", cls.getPath()));   // the processor needs javax.annotation.processing: JDK, not android.jar
        for (String n : new String[]{"Ent", "In", "Fk", "ArrProbe"}) c.add(new File(fx, n + ".java").getPath());
        check("array probe fixtures compile", new com.tenix.buildora.build.CompilerWorker().run(c.toArray(new String[0]), 60000, null).ok);
        String[] common = {"-1.8", "-nowarn", "-bootclasspath", android, "-classpath", cls.getPath(), "-processor", "arr.ArrProbe", "-processorpath", cls.getPath()};
        Map<String, String> got = new LinkedHashMap<>();
        for (String where : new String[]{"inproc", "jvm", "jvm-limited"}) {
            File out = new File(w, where + ".txt"), classes = new File(w, where + "-out");
            classes.mkdirs();
            List<String> a = new ArrayList<>(Arrays.asList(common));
            a.add("-Aprobe.out=" + out.getPath()); a.add("-d"); a.add(classes.getPath());
            for (String n : new String[]{"A", "B", "C"}) a.add(new File(fx, "src/" + n + ".java").getPath());
            JavaCompilerRunner.Result r;
            if (where.equals("inproc")) r = new com.tenix.buildora.build.CompilerWorker().run(a.toArray(new String[0]), 60000, null);
            else {
                JvmCompiler j = jc(home, new File(w, where + "-work"), 256);
                if (where.equals("jvm-limited")) j.jvmArgs("--limit-modules", "java.base,java.compiler,java.xml,java.desktop,java.logging,java.management,java.naming,java.sql,java.sql.rowset,java.xml.crypto,jdk.crypto.ec,jdk.crypto.cryptoki,jdk.jfr,jdk.unsupported,jdk.zipfs");
                r = j.run(a.toArray(new String[0]), 60000, null);
            }
            check("array probe " + where + " runs: " + r.output + r.hint + r.crash, r.ok && out.isFile());
            got.put(where, out.isFile() ? FileUtil.readText(out) : "");
        }
        String base = got.get("inproc");
        System.out.println("---- annotation-array model as seen by ECJ (in process) ----\n" + base + "----");
        check("array probe: JVM sees exactly what the in-process ECJ sees", base.equals(got.get("jvm")) && base.equals(got.get("jvm-limited")));
        check("array probe: unspecified Index[]/Fk[]/String[] default to EMPTY lists (not null)", base.contains("A withDefaults={foreignKeys=[], indices=[]") && base.contains("tags=[]"));
        check("array probe: a defaulted array member is a java.util.List", base.contains("A indices.valueClassIsList=true"));
        check("array probe: explicit annotation-array members are lists of nested annotations", base.contains("B explicit=") && base.contains("indices=[@In(cols=[c1,c2],name=x,unique=true),@In(name=y)]"));
        check("array probe: getAnnotation() proxy returns non-null arrays with the right length", base.contains("A getAnnotation indices=0 fks=0") && base.contains("B getAnnotation indices=2 in(x,[c1, c2],true) in(y,[],false) fks=0"));
        check("array probe: Class<?> inside a nested array annotation (Fk.parent) is reachable", base.contains("C explicit=") && base.contains("parent=java.lang.String"));
    }

    // ------------------------------------------------------------------ real JVM (the sandbox JVM, not the Android JRE)
    static void realJvm(File home) throws Exception {
        for (boolean limit : new boolean[]{true, false}) {
            String tag = limit ? "limited modules (like the Android JRE: no jdk.compiler)" : "full JDK modules";
            File w = work("real-" + limit);
            JvmCompiler c = jc(home, w, 256);
            if (limit) c.jvmArgs("--limit-modules", "java.base,java.compiler,java.xml,java.desktop,java.logging,java.management,java.naming,java.sql,java.sql.rowset,java.xml.crypto,jdk.crypto.ec,jdk.crypto.cryptoki,jdk.jfr,jdk.unsupported,jdk.zipfs");
            JvmRuntime.Probe st = c.selfTest(60000);
            check("real: self-test passes, " + tag + ": " + st.problem, st.ok && st.output.contains("ecj:") && st.output.contains("JavacCompatFactory: ok") && st.output.contains(JvmCompileMain.SELFTEST_OK));
            // plain compile
            File src = new File(w, "src/A.java"); write(src, "public class A { int f() { return 1; } }\n", false);
            JavaCompilerRunner.Result r = c.run(new String[]{"-1.8", "-proc:none", "-nowarn", "-d", new File(w, "out").getPath(), src.getPath()}, 60000, null);
            check("real: compiles a class, " + tag + ": " + r.output + r.hint, r.ok && new File(w, "out/A.class").isFile());
            write(src, "public class A { int f() { return nope; } }\n", false);
            r = c.run(new String[]{"-1.8", "-proc:none", "-nowarn", "-d", new File(w, "out2").getPath(), src.getPath()}, 60000, null);
            check("real: compile error is a normal failure with the message, " + tag, !r.ok && !r.unavailable && !r.died && r.crash == null && r.output.contains("nope cannot be resolved"));
            // the ECJ crash path: a bad argument
            r = c.run(new String[]{"-d"}, 60000, null);
            check("real: bad arguments do not hang or fall back, " + tag, !r.unavailable && !r.timedOut);
        }
        // real out-of-memory: a real -Xmx limit, a source with a huge number of constants
        File w = work("real-oom");
        StringBuilder sb = new StringBuilder("public class Big {\n");
        for (int i = 0; i < 18000; i++) sb.append("  public static final String S").append(i).append(" = \"value-").append(i).append("-xxxxxxxxxxxxxxxxxxxxxxxx\";\n");
        write(new File(w, "src/Big.java"), sb.append("}\n").toString(), false);
        JvmCompiler small = jc(home, w, 16);
        JavaCompilerRunner.Result r = small.run(new String[]{"-1.8", "-proc:none", "-nowarn", "-d", new File(w, "out").getPath(), new File(w, "src/Big.java").getPath()}, 60000, null);
        check("real: -Xmx16m -> out of memory is reported with the memory hint (crash=" + (r.crash == null ? null : r.crash.split("\n")[0]) + ")",
                r.outOfMemory && r.hint != null && r.hint.contains("16 MB") && !r.unavailable && r.memoryHint != null);
        // the same with a bigger heap works (the hint is not a false alarm)
        JavaCompilerRunner.Result big = jc(home, w, 512).run(new String[]{"-1.8", "-proc:none", "-nowarn", "-d", new File(w, "out3").getPath(), new File(w, "src/Big.java").getPath()}, 120000, null);
        check("real: -Xmx512m compiles the same source: " + big.output + big.crash, big.ok);
        // real timeout + kill of a real JVM
        File w2 = work("real-timeout");
        JvmCompiler k = jc(home, w2, 256);
        // a JVM that is busy: ECJ on the big source with a tiny timeout
        long t0 = System.currentTimeMillis();
        JavaCompilerRunner.Result to = k.run(new String[]{"-1.8", "-proc:none", "-nowarn", "-d", new File(w2, "o").getPath(), new File(w, "src/Big.java").getPath()}, 300, null);
        long took = System.currentTimeMillis() - t0;
        check("real: timeout kills the JVM and returns (" + took + " ms)", to.timedOut && took < 15000);
        // start failure of a real runtime: unknown VM option
        JvmOptions o = new JvmOptions(); o.heapMb = 256;
        JvmCompiler badOpt = new JvmCompiler(new JvmRuntime(home), host, ecj, work("real-badopt"), o, 1L << 30).jvmArgs("-XX:+ThisOptionDoesNotExist");
        JavaCompilerRunner.Result bo = badOpt.run(new String[]{"-1.8"}, 30000, null);
        check("real: bad VM option -> unavailable with the JVM's own message", bo.unavailable && bo.hint.contains("ThisOptionDoesNotExist"));
        // cancel a real JVM
        final boolean[] stop = {false};
        new Thread(new Runnable() { public void run() { try { Thread.sleep(400); } catch (InterruptedException e) { } stop[0] = true; } }).start();
        t0 = System.currentTimeMillis();
        JavaCompilerRunner.Result cx = jc(home, work("real-cancel"), 256).run(new String[]{"-1.8", "-proc:none", "-nowarn", "-d", new File(w2, "o2").getPath(), new File(w, "src/Big.java").getPath()}, 120000,
                new JavaCompilerRunner.Cancel() { public boolean isCancelled() { return stop[0]; } });
        check("real: cancel stops a real JVM (" + (System.currentTimeMillis() - t0) + " ms)", cx.cancelled && System.currentTimeMillis() - t0 < 15000);
        // self-test failure modes
        JvmCompiler noHost = new JvmCompiler(new JvmRuntime(home), new File("/nope/h.jar"), ecj, work("st-nohost"), o, 1L << 30);
        check("self-test without the host jar fails with a reason", !noHost.selfTest(5000).ok && noHost.selfTest(5000).problem.contains("compiler jar"));
        JvmCompiler wrongCp = new JvmCompiler(new JvmRuntime(home), host, host, work("st-noecj"), o, 1L << 30);   // ECJ jar missing on purpose: host twice
        JvmRuntime.Probe wp = wrongCp.selfTest(30000);
        check("self-test without ECJ classes fails and names the missing class", !wp.ok && wp.output.contains("MISSING"));
    }
}
