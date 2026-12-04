import com.tenix.buildora.core.FileUtil;
import com.tenix.buildora.jvm.*;

import java.io.*;
import java.util.*;

/** Phase 0 tests: catalog, options, tar.xz extraction, install/verify, probe, process kill/timeout, OOM. Desktop JVM only. */
public class JvmTest {
    static int ok, bad;
    static void check(String name, boolean c) { if (c) ok++; else { bad++; System.out.println("FAIL: " + name); } }

    static File tmp(String n) { File f = new File(System.getProperty("work", "/tmp/jvm-tests"), n); FileUtil.deleteRecursive(f); f.mkdirs(); return f; }
    static void sh(String... c) throws Exception {
        Process p = new ProcessBuilder(c).redirectErrorStream(true).start();
        byte[] o = FileUtil.readAll(p.getInputStream());
        if (p.waitFor() != 0) throw new RuntimeException(String.join(" ", c) + "\n" + new String(o));
    }
    static void write(File f, String s, boolean exec) throws Exception { f.getParentFile().mkdirs(); FileUtil.writeText(f, s); if (exec) f.setExecutable(true, false); }

    /** Fake runtime tree with a shell script as bin/java. */
    static File fakeRuntime(File dir, String script) throws Exception {
        write(new File(dir, "bin/java"), script, true);
        write(new File(dir, "lib/server/libjvm.so"), "x", false);
        write(new File(dir, "lib/modules"), "x", false);
        write(new File(dir, "release"), "JAVA_VERSION=\"17.0.19\"\nOS_ARCH=\"aarch64\"\nMODULES=\"java.base java.compiler java.xml\"\n", false);
        return dir;
    }

    static File tarXz(File srcDir, File out, String... extra) throws Exception {
        List<String> c = new ArrayList<>(Arrays.asList("tar", "-C", srcDir.getPath(), "-cJf", out.getPath()));
        c.addAll(Arrays.asList(extra.length == 0 ? new String[]{"."} : extra));
        sh(c.toArray(new String[0]));
        return out;
    }

    public static void main(String[] a) throws Exception {
        if (a.length > 0 && a[0].equals("oom")) { List<byte[]> l = new ArrayList<>(); while (true) l.add(new byte[1 << 20]); }

        // ---- catalog
        JvmCatalog.Entry e = JvmCatalog.forAbis(new String[]{"arm64-v8a", "armeabi-v7a"});
        check("catalog arm64", e != null && e.id.equals("jre17-arm64") && !e.hasJavac);
        check("catalog prefers first abi", JvmCatalog.forAbis(new String[]{"armeabi-v7a", "arm64-v8a"}).abi.equals("armeabi-v7a"));
        check("catalog unknown abi", JvmCatalog.forAbis(new String[]{"mips"}) == null && JvmCatalog.forAbis(null) == null);
        for (JvmCatalog.Entry x : JvmCatalog.all()) check("sha format " + x.id, x.sha256.matches("[0-9a-f]{64}") && x.url.startsWith("https://") && x.size > 1000000);

        // ---- options
        check("auto heap low", JvmOptions.autoHeapMb(100L << 20) == 256);
        check("auto heap mid", JvmOptions.autoHeapMb(1200L << 20) == 600);
        check("auto heap cap", JvmOptions.autoHeapMb(16L << 30) == 1536);
        JvmOptions o = new JvmOptions(); o.heapMb = 640; o.tmpDir = "/t";
        List<String> args = o.args(0);
        check("opts xmx", args.contains("-Xmx640m") && args.contains("-XX:+UseSerialGC") && args.contains("-Djava.io.tmpdir=/t") && args.contains("-XX:TieredStopAtLevel=1"));
        o.c1Only = false;
        check("opts c2", !o.args(0).contains("-XX:TieredStopAtLevel=1"));

        // ---- tar.xz extraction
        File src = tmp("src");
        write(new File(src, "bin/tool"), "#!/bin/sh\necho hi\n", true);
        write(new File(src, "lib/a.txt"), "A", false);
        StringBuilder deep = new StringBuilder("lib");
        for (int i = 0; i < 12; i++) deep.append("/directory-number-").append(i);
        write(new File(src, deep + "/long.txt"), "LONG", false);
        sh("ln", "-s", "../lib/a.txt", new File(src, "bin/link").getPath());
        File ar = tarXz(src, new File(tmp("ar"), "t.tar.xz"));
        File dst = tmp("dst");
        int n = TarExtract.extract(ar, dst, null);
        check("extract files", new File(dst, "lib/a.txt").isFile() && n >= 3);
        check("extract exec bit", new File(dst, "bin/tool").canExecute() && !new File(dst, "lib/a.txt").canExecute());
        check("extract long path", new File(dst, deep + "/long.txt").isFile() && FileUtil.readText(new File(dst, deep + "/long.txt")).equals("LONG"));
        check("extract symlink as copy", new File(dst, "bin/link").isFile() && FileUtil.readText(new File(dst, "bin/link")).equals("A"));

        // traversal and truncation
        File evil = new File(tmp("evil"), "e.tar");
        sh("python3", "-c", "import tarfile,io;t=tarfile.open('" + evil + "','w');i=tarfile.TarInfo('../escape.txt');i.size=1;t.addfile(i,io.BytesIO(b'x'));t.close()");
        boolean threw = false;
        try { TarExtract.extract(evil, tmp("evil-out"), null); } catch (IOException ex) { threw = ex.getMessage().contains("Unsafe"); }
        check("reject path traversal", threw && !new File(evil.getParentFile(), "escape.txt").exists());
        File evil2 = new File(tmp("evil2"), "l.tar");
        sh("python3", "-c", "import tarfile;t=tarfile.open('" + evil2 + "','w');i=tarfile.TarInfo('x');i.type=tarfile.SYMTYPE;i.linkname='../../etc/passwd';t.addfile(i);t.close()");
        threw = false;
        try { TarExtract.extract(evil2, tmp("evil2-out"), null); } catch (IOException ex) { threw = true; }
        check("reject symlink escape", threw);
        File trunc = new File(tmp("trunc"), "t.tar.xz");
        byte[] all = FileUtil.readAll(new FileInputStream(ar));
        try (FileOutputStream fo = new FileOutputStream(trunc)) { fo.write(all, 0, all.length / 2); }
        threw = false;
        try { TarExtract.extract(trunc, tmp("trunc-out"), null); } catch (IOException ex) { threw = true; }
        check("reject truncated archive", threw);

        // ---- install
        File rtSrc = fakeRuntime(tmp("rtsrc"), "#!/bin/sh\necho 'openjdk version \"17.0.19\"'\n");
        File rtAr = tarXz(rtSrc, new File(tmp("rtar"), "rt.tar.xz"));
        String sha = JvmRuntime.sha256(rtAr);
        File home = new File(tmp("homes"), "jre");
        threw = false;
        try { JvmRuntime.install(rtAr, home, "0".repeat(64), "t", "1", null); } catch (IOException ex) { threw = ex.getMessage().contains("Checksum"); }
        check("install rejects bad checksum", threw && !home.exists() && !new File(home.getPath() + ".installing").exists());
        JvmRuntime rt = JvmRuntime.install(rtAr, home, sha, "t1", "17.0.19", null);
        check("install ok", rt.isInstalled() && rt.java().canExecute() && rt.info().get("id").equals("t1") && rt.info().get("sha256").equals(sha));
        check("release parsing", "17.0.19".equals(rt.releaseValue("JAVA_VERSION")) && rt.hasModule("java.compiler") && !rt.hasModule("jdk.compiler"));
        JvmRuntime again = JvmRuntime.install(rtAr, home, sha, "t2", "17.0.19", null);
        check("reinstall replaces", again.info().get("id").equals("t2"));
        File notRt = tarXz(src, new File(tmp("notrt"), "n.tar.xz"));
        threw = false;
        try { JvmRuntime.install(notRt, new File(tmp("homes2"), "x"), null, "t", "1", null); } catch (IOException ex) { threw = ex.getMessage().contains("not a Java runtime"); }
        check("install rejects non-runtime", threw);
        File wrap = tmp("wrap"); fakeRuntime(new File(wrap, "jdk-17"), "#!/bin/sh\necho ok\n");
        JvmRuntime w = JvmRuntime.install(tarXz(wrap, new File(tmp("wrapar"), "w.tar.xz")), new File(tmp("homes3"), "w"), null, "w", "1", null);
        check("install unwraps top folder", w.isInstalled());
        rt.remove();
        check("remove", !rt.isInstalled() && !home.exists());
        check("env has LD_LIBRARY_PATH", again.environment().get("LD_LIBRARY_PATH").contains("lib/server"));

        // ---- probe on the REAL sandbox JVM (java home is a parameter)
        JvmRuntime real = new JvmRuntime(new File(System.getProperty("java.home")));
        check("sandbox jvm installed layout", real.isInstalled());
        JvmOptions po = new JvmOptions(); po.heapMb = 128; po.tmpDir = tmp("jtmp").getPath();
        JvmRuntime.Probe pr = real.probe(po, 1L << 30, 60000);
        check("probe real java ok", pr.ok && pr.exit == 0 && pr.output.contains("version"));
        check("probe shows heap settings", pr.output.contains("Max. Heap Size") && pr.output.contains("128"));
        check("probe command", pr.command.contains("-Xmx128m") && pr.command.endsWith("-XshowSettings:vm -version"));

        // ---- probe failure modes (fake runtimes)
        JvmRuntime f1 = new JvmRuntime(fakeRuntime(tmp("f1"), "#!/bin/sh\necho boom\nexit 3\n"));
        pr = f1.probe(po, 0, 5000);
        check("probe exit code", !pr.ok && pr.exit == 3 && pr.problem.contains("code 3"));
        JvmRuntime f2 = new JvmRuntime(fakeRuntime(tmp("f2"), "#!/bin/sh\nkill -9 $$\n"));
        pr = f2.probe(po, 0, 5000);
        check("probe killed by signal", !pr.ok && pr.exit == 137 && pr.problem.contains("signal 9"));
        JvmRuntime f3 = new JvmRuntime(fakeRuntime(tmp("f3"), "#!/bin/sh\nsleep 30\n"));
        long t0 = System.currentTimeMillis();
        pr = f3.probe(po, 0, 700);
        check("probe timeout kills", pr.timedOut && !pr.ok && System.currentTimeMillis() - t0 < 5000 && pr.problem.contains("did not finish"));
        JvmRuntime f4 = new JvmRuntime(fakeRuntime(tmp("f4"), "this is not an executable"));
        pr = f4.probe(po, 0, 5000);
        check("probe bad binary", !pr.ok && (pr.startError != null || pr.exit != 0));
        File f5 = tmp("f5"); fakeRuntime(f5, "#!/bin/sh\necho 'openjdk version x'\n"); new File(f5, "bin/java").delete();
        pr = new JvmRuntime(f5).probe(po, 0, 1000);
        check("probe missing java", !pr.ok && pr.problem.contains("not installed"));

        // ---- process: cancel, output cap
        final boolean[] cancel = {false};
        new Thread(() -> { try { Thread.sleep(300); } catch (Exception x) { } cancel[0] = true; }).start();
        JvmProcess.Result r = JvmProcess.run(Arrays.asList("sleep", "30"), null, null, 0, () -> cancel[0], 0);
        check("process cancel", r.cancelled && r.millis < 5000);
        r = JvmProcess.run(Arrays.asList("sh", "-c", "yes | head -c 5000000"), null, null, 10000, null, 1000);
        check("process output cap", r.exit == 0 && r.output.length() == 1000);
        r = JvmProcess.run(Arrays.asList("/nonexistent/java"), null, null, 1000, null, 0);
        check("process start error", r.startError != null);

        // ---- out of memory in a real JVM started with our options
        JvmOptions small = new JvmOptions(); small.heapMb = 16;
        List<String> cmd = real.command(small, 0, Arrays.asList("-cp", System.getProperty("java.class.path"), "JvmTest", "oom"));
        r = JvmProcess.run(cmd, real.environment(), null, 60000, null, 0);
        check("oom reported by JVM", r.exit != 0 && r.output.contains("OutOfMemoryError"));

        // ---- the REAL Android arm64 archive (optional: JRE_ARCHIVE=/path/jre17-android-arm64.tar.xz)
        String realAr = System.getenv("JRE_ARCHIVE");
        if (realAr != null && new File(realAr).isFile()) {
            JvmCatalog.Entry arm = JvmCatalog.forAbis(new String[]{"arm64-v8a"});
            check("real archive sha matches catalog", JvmRuntime.sha256(new File(realAr)).equals(arm.sha256));
            File rh = new File(tmp("realhome"), "jre");
            JvmRuntime inst = JvmRuntime.install(new File(realAr), rh, arm.sha256, arm.id, arm.javaVersion, null);
            check("real runtime layout", inst.isInstalled() && inst.java().canExecute());
            check("real runtime version", "17.0.19".equals(inst.releaseValue("JAVA_VERSION")) && "aarch64".equals(inst.releaseValue("OS_ARCH")));
            check("real runtime has java.compiler, no javac", inst.hasModule("java.compiler") && !inst.hasModule("jdk.compiler"));
            check("real bin/java is arm64 ELF", elf(inst.java()) == 183 && elf(new File(rh, "lib/server/libjvm.so")) == 183);
            check("real symlinks resolved", new File(rh, "legal/java.base/LICENSE").isFile() && new File(rh, "legal/jdk.dynalink/LICENSE").isFile());
            check("real size sane", FileUtil.sizeOf(rh) > 100L << 20 && new File(rh, "lib/modules").length() > 50L << 20);
            JvmRuntime.Probe p = inst.probe(po, 1L << 30, 5000);
            check("real arm64 runtime cannot run here (expected)", !p.ok);
            System.out.println("INFO real archive: exec attempt here -> " + (p.startError != null ? p.startError : "exit " + p.exit));
        } else System.out.println("INFO: JRE_ARCHIVE not set, real-archive checks skipped");

        System.out.println(ok + " checks passed, " + bad + " failed");
        System.exit(bad == 0 ? 0 : 1);
    }

    static int elf(File f) throws IOException {
        try (FileInputStream in = new FileInputStream(f)) { byte[] h = new byte[20]; in.read(h); return (h[18] & 0xff) | ((h[19] & 0xff) << 8); }
    }
}
