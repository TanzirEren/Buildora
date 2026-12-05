package com.tenix.buildora.jvm;

import java.util.Map;

/**
 * Which runtime runs annotation processors: the choice (Auto / ART / JVM) and the facts about the JVM runtime
 * give one {@link Decision}. Pure Java, no I/O: the whole fallback matrix is unit-tested.
 *
 * Rules: Auto uses the JVM only when it is installed AND its self-test passed, otherwise ART. ART never uses the JVM.
 * JVM forces it and fails with a clear message instead of silently falling back.
 * A fallback is only ever caused by the JVM being unusable, never by errors in the user's code.
 */
public final class JvmPolicy {

    public enum Mode {
        AUTO, ART, JVM;

        public static Mode fromIndex(int i) { return i == 1 ? ART : i == 2 ? JVM : AUTO; }
        public int index() { return ordinal(); }
    }

    public static final String[] LABELS = {
            "Auto (JVM when ready, otherwise ART)",
            "ART only (never use the JVM)",
            "JVM only (fail if it is not ready)"};

    /** What is known about the JVM runtime right now. */
    public static final class Status {
        public boolean installed;
        /** null = the self-test has not been run; true / false = result. */
        public Boolean selfTestOk;
        /** Why it is not usable (self-test output, "not installed" ...), or null. */
        public String problem;
        /** For the log, for example "OpenJDK 17.0.19". */
        public String label = "JVM";

        public static Status notInstalled() { Status s = new Status(); s.problem = "the JVM runtime is not installed"; return s; }
        public static Status ready(String label) { Status s = new Status(); s.installed = true; s.selfTestOk = Boolean.TRUE; s.label = label; return s; }
        public static Status failed(String label, String problem) { Status s = new Status(); s.installed = true; s.selfTestOk = Boolean.FALSE; s.label = label; s.problem = problem; return s; }
    }

    public static final class Decision {
        public boolean useJvm;
        /** The build cannot go on (mode JVM but the runtime is not usable). */
        public boolean fail;
        /** One line for the build log: which runtime is used (and why, when it is a fallback). */
        public String log;
        /** The error message when {@link #fail} is set. */
        public String error;
        public String label = "";
        /** Why the JVM is not used although it could have been (Auto): null when ART was chosen on purpose. */
        public String reason;
    }

    private JvmPolicy() { }

    public static Decision decide(Mode mode, Status s) {
        Decision d = new Decision();
        if (mode == null) mode = Mode.AUTO;
        if (s == null) s = Status.notInstalled();
        d.label = s.label;
        if (mode == Mode.ART) {
            return d;
        }
        boolean usable = s.installed && Boolean.TRUE.equals(s.selfTestOk);
        if (usable) {
            d.useJvm = true;
            d.log = "Annotation processing runs on the JVM (" + s.label + ")";
            return d;
        }
        String why = s.problem == null ? (s.installed ? "the JVM self-test has not passed" : "the JVM runtime is not installed") : s.problem;
        why = stripDot(why);
        if (mode == Mode.JVM) {
            d.fail = true;
            d.error = "Annotation processing is set to \"JVM only\", but " + why + ".\n"
                    + (s.installed ? "Run \"Test JVM\" in Settings to see why, or" : "Download the runtime in Settings \u2192 JVM runtime, or")
                    + " set \"Runtime for annotation processing\" to Auto.";
            return d;
        }
        d.reason = why;
        return d;
    }

    /** ART because the JVM failed to start during this build. */
    public static Decision art(String reason) {
        Decision d = new Decision();
        d.reason = reason;
        return d;
    }

    /** The decision after the JVM could not be started in the middle of a build. */
    public static Decision afterStartFailure(Mode mode, String reason, String label) {
        Decision d = new Decision();
        d.label = label;
        String why = stripDot(reason == null || reason.isEmpty() ? "the JVM could not be started" : reason);
        if (mode == Mode.JVM) {
            d.fail = true;
            d.error = "The JVM could not be started: " + why + "\nSet \"Runtime for annotation processing\" to Auto to use ART when the JVM is not available.";
        } else {
            d.log = "The JVM could not be started (" + why + "): using ART instead";
        }
        return d;
    }

    private static String stripDot(String s) {
        s = s.trim();
        while (s.endsWith(".")) s = s.substring(0, s.length() - 1).trim();
        return s;
    }

    // ------------------------------------------------------------------ self-test cache

    /** Identifies one installation: a self-test result is valid only for the same key (re-test after a reinstall). */
    public static String cacheKey(Map<String, String> info, String javaVersion, String hostSignature) {
        StringBuilder sb = new StringBuilder();
        sb.append(info.get("id")).append('|').append(info.get("version")).append('|').append(info.get("sha256")).append('|')
                .append(info.get("installed")).append('|').append(javaVersion).append('|').append(hostSignature);
        return sb.toString();
    }

    // ------------------------------------------------------------------ out of memory

    public static boolean isOutOfMemory(String text) {
        return text != null && (text.contains("OutOfMemoryError") || text.contains("GC overhead limit exceeded")
                || text.contains("Terminating due to java.lang.OutOfMemoryError"));
    }

    public static String memoryHint(int heapMb) {
        return "The JVM ran out of memory (limit " + heapMb + " MB). Raise \"JVM memory limit\" in Settings \u2192 JVM runtime "
                + "(your phone needs enough free RAM), close other apps, or switch \"Runtime for annotation processing\" to ART.";
    }
}
