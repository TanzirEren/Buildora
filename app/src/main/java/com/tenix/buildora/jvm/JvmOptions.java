package com.tenix.buildora.jvm;

import java.util.ArrayList;
import java.util.List;

/** JVM command-line options for build tools on a phone. Pure Java. */
public final class JvmOptions {
    /** Max heap in MB; 0 = choose from the available memory (see {@link #autoHeapMb}). */
    public int heapMb = 0;
    public int stackMb = 16;
    /** C1 only: smaller, steadier on phones, plenty fast for builds that last seconds to minutes. */
    public boolean c1Only = true;
    public String tmpDir;

    public static int autoHeapMb(long availableBytes) {
        long mb = availableBytes / (1024 * 1024) / 2;
        return (int) Math.max(256, Math.min(1536, mb));
    }

    public List<String> args(long availableBytes) {
        List<String> a = new ArrayList<>();
        int heap = heapMb > 0 ? heapMb : autoHeapMb(availableBytes);
        a.add("-Xmx" + heap + "m");
        a.add("-Xss" + Math.max(1, stackMb) + "m");
        a.add("-XX:+UseSerialGC");
        a.add("-XX:-UsePerfData");
        if (c1Only) a.add("-XX:TieredStopAtLevel=1");
        a.add("-Dfile.encoding=UTF-8");
        a.add("-Djava.awt.headless=true");
        if (tmpDir != null) a.add("-Djava.io.tmpdir=" + tmpDir);
        return a;
    }
}
