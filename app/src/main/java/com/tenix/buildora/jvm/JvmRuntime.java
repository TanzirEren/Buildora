package com.tenix.buildora.jvm;

import com.tenix.buildora.core.FileUtil;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * An installed Java runtime (a "java home" folder) that Buildora starts as a separate process, the same way it
 * runs aapt2. Pure Java: the java home is a parameter, so the same code is tested on a desktop JVM.
 *
 * Layout checked: bin/java, lib/server/libjvm.so, lib/modules. On Android the launcher needs LD_LIBRARY_PATH
 * (lib and lib/server) because the build has no RPATH.
 */
public final class JvmRuntime {

    public static final String INFO_FILE = "buildora-runtime.txt";

    private final File home;

    public JvmRuntime(File home) { this.home = home; }

    public File home() { return home; }
    public File java() { return new File(home, "bin/java"); }

    public boolean isInstalled() {
        return java().isFile() && new File(home, "lib/server/libjvm.so").isFile() && new File(home, "lib/modules").isFile();
    }

    /** Key/value info written at install time (id, version, sha256), empty when unknown. */
    public Map<String, String> info() {
        Map<String, String> m = new LinkedHashMap<>();
        File f = new File(home, INFO_FILE);
        if (!f.isFile()) return m;
        try {
            for (String l : FileUtil.readText(f).split("\n")) {
                int i = l.indexOf('=');
                if (i > 0) m.put(l.substring(0, i).trim(), l.substring(i + 1).trim());
            }
        } catch (IOException ignored) { }
        return m;
    }

    /** Value of JAVA_VERSION in the runtime's "release" file, or null. */
    public String releaseValue(String key) {
        File f = new File(home, "release");
        if (!f.isFile()) return null;
        try {
            for (String l : FileUtil.readText(f).split("\n")) {
                if (l.startsWith(key + "=")) return l.substring(key.length() + 1).replace("\"", "").trim();
            }
        } catch (IOException ignored) { }
        return null;
    }

    public boolean hasModule(String module) {
        String mods = releaseValue("MODULES");
        if (mods == null) return false;
        for (String m : mods.split("\\s+")) if (m.equals(module)) return true;
        return false;
    }

    // ------------------------------------------------------------------ process

    public Map<String, String> environment() {
        Map<String, String> env = new LinkedHashMap<>();
        String ld = new File(home, "lib").getPath() + File.pathSeparator + new File(home, "lib/server").getPath();
        env.put("LD_LIBRARY_PATH", ld);
        env.put("JAVA_HOME", home.getPath());
        return env;
    }

    /** java [jvm options] [java args]; the caller supplies the main class / -jar / -version etc. in javaArgs. */
    public List<String> command(JvmOptions o, long availableBytes, List<String> javaArgs) {
        List<String> c = new ArrayList<>();
        c.add(java().getPath());
        c.addAll(o.args(availableBytes));
        c.addAll(javaArgs);
        return c;
    }

    /** The self-test: {@code java <options> -version}, plus the VM settings. */
    public Probe probe(JvmOptions o, long availableBytes, long timeoutMs) {
        Probe pr = new Probe();
        if (!isInstalled()) { pr.problem = "Runtime is not installed (bin/java, lib/server/libjvm.so or lib/modules is missing)"; return pr; }
        prepareExecutable();
        List<String> args = new ArrayList<>();
        args.add("-XshowSettings:vm");
        args.add("-version");
        JvmProcess.Result r = JvmProcess.run(command(o, availableBytes, args), environment(), home, timeoutMs, null, 64 * 1024);
        pr.command = join(command(o, availableBytes, args));
        pr.exit = r.exit;
        pr.output = r.output;
        pr.millis = r.millis;
        pr.timedOut = r.timedOut;
        pr.startError = r.startError;
        pr.ok = r.startError == null && !r.timedOut && r.exit == 0 && r.output.toLowerCase().contains("version");
        if (r.startError != null) pr.problem = "Cannot start bin/java: " + r.startError;
        else if (r.timedOut) pr.problem = "java -version did not finish in " + (timeoutMs / 1000) + " s";
        else if (r.exit != 0) pr.problem = "java exited with code " + r.exit + (r.killedBySignal() ? " (killed by signal " + (r.exit - 128) + ")" : "");
        else if (!pr.ok) pr.problem = "java -version printed no version";
        return pr;
    }

    public static final class Probe {
        public boolean ok, timedOut;
        public int exit = -1;
        public String output = "", problem, startError, command = "";
        public long millis;
    }

    /** chmod +x on launchers and shared libraries (zip/tar permissions are not always kept). */
    public void prepareExecutable() {
        File[] bin = new File(home, "bin").listFiles();
        if (bin != null) for (File f : bin) if (f.isFile()) f.setExecutable(true, false);
        chmodTree(new File(home, "lib"));
    }

    private static void chmodTree(File d) {
        File[] kids = d.listFiles();
        if (kids == null) return;
        for (File f : kids) {
            if (f.isDirectory()) chmodTree(f);
            else if (f.getName().endsWith(".so") || f.getName().equals("jspawnhelper") || f.getName().equals("jexec")) {
                f.setReadable(true, false);
                f.setExecutable(true, false);
            }
        }
    }

    // ------------------------------------------------------------------ install / remove

    /**
     * Verifies the archive's SHA-256 (when given), extracts it next to {@code home}, checks the layout and swaps it in.
     * A failed or partial install never leaves a half-written runtime behind.
     */
    public static JvmRuntime install(File archive, File home, String expectedSha256, String id, String version,
                                     TarExtract.Progress progress) throws IOException {
        if (expectedSha256 != null && !expectedSha256.isEmpty()) {
            String got = sha256(archive);
            if (!got.equalsIgnoreCase(expectedSha256))
                throw new IOException("Checksum mismatch: the download is not the expected runtime (expected "
                        + expectedSha256.substring(0, 12) + "…, got " + got.substring(0, 12) + "…)");
        }
        File tmp = new File(home.getPath() + ".installing");
        FileUtil.deleteRecursive(tmp);
        try {
            TarExtract.extract(archive, tmp, progress);
            File root = tmp;
            if (!new File(root, "bin/java").isFile()) {                    // archives that have one top folder
                File[] kids = tmp.listFiles();
                if (kids != null && kids.length == 1 && kids[0].isDirectory() && new File(kids[0], "bin/java").isFile()) root = kids[0];
            }
            JvmRuntime rt = new JvmRuntime(root);
            if (!rt.isInstalled()) throw new IOException("The archive is not a Java runtime (bin/java, lib/server/libjvm.so or lib/modules missing)");
            rt.prepareExecutable();
            FileUtil.writeText(new File(root, INFO_FILE), "id=" + id + "\nversion=" + version + "\nsha256=" + (expectedSha256 == null ? "" : expectedSha256)
                    + "\ninstalled=" + System.currentTimeMillis() + "\n");
            FileUtil.deleteRecursive(home);
            if (!root.renameTo(home)) throw new IOException("Cannot move the runtime to " + home);
            FileUtil.deleteRecursive(tmp);
        } catch (IOException | RuntimeException e) {
            FileUtil.deleteRecursive(tmp);
            throw e;
        }
        JvmRuntime done = new JvmRuntime(home);
        done.prepareExecutable();
        return done;
    }

    public void remove() { FileUtil.deleteRecursive(home); }

    public static String sha256(File f) throws IOException {
        try (InputStream in = new FileInputStream(f)) {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] b = new byte[65536];
            int n;
            while ((n = in.read(b)) > 0) md.update(b, 0, n);
            StringBuilder sb = new StringBuilder();
            for (byte x : md.digest()) sb.append(String.format("%02x", x));
            return sb.toString();
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IOException(e);
        }
    }

    public static String join(List<String> l) {
        StringBuilder sb = new StringBuilder();
        for (String s : l) { if (sb.length() > 0) sb.append(' '); sb.append(s); }
        return sb.toString();
    }
}
