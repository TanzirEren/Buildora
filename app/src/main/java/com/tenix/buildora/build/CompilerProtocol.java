package com.tenix.buildora.build;

import com.tenix.buildora.core.FileUtil;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * The file protocol between the build and a compiler running in another process (the ":apt" Android process
 * or a JVM): an argument file (one ECJ argument per line) in, a result file out.
 * No ECJ and no Android classes, so it is part of the small jar that runs on the JVM.
 */
public final class CompilerProtocol {

    private CompilerProtocol() { }

    /** Reads an argument file: one argument per line. */
    public static String[] readArgs(File f) throws IOException {
        List<String> out = new ArrayList<>();
        for (String l : FileUtil.readText(f).split("\n", -1)) if (!l.isEmpty()) out.add(l);
        return out.toArray(new String[0]);
    }

    public static void writeArgs(File f, String[] argv) throws IOException {
        StringBuilder sb = new StringBuilder();
        for (String a : argv) sb.append(a).append('\n');
        FileUtil.writeText(f, sb.toString());
    }

    /** Result file: first line ok|fail|crash, then the compiler output (or the crash text). */
    public static void writeResult(File f, JavaCompilerRunner.Result r) throws IOException {
        String head = r.crash != null ? "crash" : r.ok ? "ok" : "fail";
        FileUtil.writeText(f, head + "\n" + (r.crash != null ? r.crash + "\n" : "") + r.output);
    }

    /** Writes the result file atomically (temporary file + rename), so a reader never sees half a result. */
    public static void writeResultAtomic(File f, JavaCompilerRunner.Result r) throws IOException {
        File tmp = new File(f.getPath() + ".tmp");
        writeResult(tmp, r);
        f.delete();
        if (!tmp.renameTo(f)) { writeResult(f, r); tmp.delete(); }
    }

    public static JavaCompilerRunner.Result readResult(File f) throws IOException {
        JavaCompilerRunner.Result r = new JavaCompilerRunner.Result();
        String t = FileUtil.readText(f);
        int nl = t.indexOf('\n');
        String head = nl < 0 ? t : t.substring(0, nl);
        String rest = nl < 0 ? "" : t.substring(nl + 1);
        if (head.equals("ok")) { r.ok = true; r.output = rest; }
        else if (head.equals("crash")) { r.crash = rest; r.output = ""; }
        else r.output = rest;
        return r;
    }
}
