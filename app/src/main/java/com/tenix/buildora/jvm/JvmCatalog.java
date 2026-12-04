package com.tenix.buildora.jvm;

import java.util.ArrayList;
import java.util.List;

/**
 * Known downloadable Java runtimes. Every entry is an Android-built OpenJDK JRE (bionic libc, /system/bin/linker64),
 * pinned by SHA-256 so a changed or tampered file is rejected. Pure Java.
 *
 * Source: AngelAuraMC/angelauramc-openjdk-build, release tag "download_jre17" (OpenJDK 17.0.19, built 2026-03-03
 * with the Android NDK). License: GPLv2 with Classpath Exception (see THIRD_PARTY_NOTICES.md).
 * This JRE has java.base, java.compiler (JSR 269 API), java.xml, java.logging, java.sql ... but NO jdk.compiler (javac).
 */
public final class JvmCatalog {

    public static final class Entry {
        public final String id, abi, javaVersion, url, sha256, source;
        public final long size;
        public final boolean hasJavac;

        Entry(String id, String abi, String javaVersion, String url, String sha256, long size, boolean hasJavac, String source) {
            this.id = id; this.abi = abi; this.javaVersion = javaVersion; this.url = url;
            this.sha256 = sha256; this.size = size; this.hasJavac = hasJavac; this.source = source;
        }
    }

    private static final String BASE = "https://github.com/AngelAuraMC/angelauramc-openjdk-build/releases/download/download_jre17/";
    private static final String SRC = "AngelAuraMC/angelauramc-openjdk-build download_jre17";

    private static final List<Entry> ALL = new ArrayList<>();
    static {
        ALL.add(new Entry("jre17-arm64", "arm64-v8a", "17.0.19", BASE + "jre17-android-arm64.tar.xz",
                "e162c860fe05ee4a4e4af7606437419879f6c748386a7b09fa77d10db6a64091", 26900804L, false, SRC));
        ALL.add(new Entry("jre17-arm", "armeabi-v7a", "17.0.19", BASE + "jre17-android-arm.tar.xz",
                "4a9134f1ebf6340dd855805d351712462cddab6f3c2684da7e7da10ccf06648d", 25001168L, false, SRC));
        ALL.add(new Entry("jre17-x86_64", "x86_64", "17.0.19", BASE + "jre17-android-x86_64.tar.xz",
                "893e27d2aed8b40407f29fe939e2a0f193e5d55f72892a303db634b0808a2b61", 27780012L, false, SRC));
    }

    private JvmCatalog() { }

    public static List<Entry> all() { return new ArrayList<>(ALL); }

    /** First catalog entry matching the device's ABI list (most preferred first); null when none matches. */
    public static Entry forAbis(String[] supportedAbis) {
        if (supportedAbis == null) return null;
        for (String abi : supportedAbis) for (Entry e : ALL) if (e.abi.equals(abi)) return e;
        return null;
    }
}
