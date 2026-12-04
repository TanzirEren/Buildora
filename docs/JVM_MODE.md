# JVM mode: Phase 0 findings

**Goal:** run annotation processors (later a newer compiler, Kotlin) on a real JVM on the phone, with the current ART path as fallback.

## Runtime candidates (checked 2026-12-04)

| Source | Version | Android ELF? | Modules | Verdict |
|---|---|---|---|---|
| PojavLauncherTeam/android-openjdk-build-multiarch `jre17-ec28559` ("JRE17 for Android") | 17.0.0 (Aug 2021) | yes (`/system/bin/linker64`, bionic) | **has `jdk.compiler` (javac)**, 163 MB unpacked, 38 MB download | usable, old, unpatched; keep as the Phase 2 candidate |
| same repo `jre17-ca01427` | 17 (2022) | **no, iOS build** | | rejected |
| **AngelAuraMC/angelauramc-openjdk-build `download_jre17`** | **17.0.19 (Mar 2026)** | **yes**, NDK clang 18, `NEEDED libc.so libdl.so libm.so libz.so` | java.base, java.compiler, java.xml, java.logging, java.sql, java.naming, java.management, jdk.unsupported, jdk.zipfs, ... **no jdk.compiler** | **chosen for Phase 1** (current, small: 26 MB / 121 MB) |
| same fork `download_jre21`, `download_jre25` | 21.0.1 / 25 | yes | same trimmed set | later option |

- License: OpenJDK GPLv2 + Classpath Exception. Separate process, so MIT of Buildora is unaffected. Notices added.
- Layout: `bin/java` (12 KB launcher, no RPATH), `lib/libjli.so`, `lib/server/libjvm.so` (C1+C2 server VM), `lib/modules`.
  It **needs `LD_LIBRARY_PATH=<home>/lib:<home>/lib/server`**; `JAVA_HOME` is set too. `-Djava.io.tmpdir` must point into the app (no `/tmp` on Android).
- Delivery: **download on demand** from the upstream release, pinned by SHA-256 (no re-hosting needed, nothing added to the APK).
  Android has no xz decoder, so xz-java (0BSD) is bundled. A copy in Buildora's own Release can be added later if upstream removes the file.
- Tested here: catalog, options, tar.xz extraction (long names, symlinks, exec bits, traversal and truncation rejection), checksum and atomic install,
  layout checks on the **real arm64 archive** (checksum, ELF machine 183), probe against a real desktop JVM, timeout/kill/cancel, signal exit codes, real OutOfMemoryError with `-Xmx16m`.
- **Not tested (impossible here):** executing the ARM binaries. Whether Android 13 lets the app start `bin/java` and whether the VM boots is what **Test JVM** answers.
