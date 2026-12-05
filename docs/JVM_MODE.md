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

---

# JVM mode: Phase 1 (v2.1.7 "Ignition"): annotation processors on the JVM

## Design
- `jvm/JvmCompiler implements JavaCompilerRunner` starts `java <JvmOptions> -cp buildora-jvmhost.jar:ecj.jar com.tenix.buildora.jvm.JvmCompileMain <request> <result>`
  as a separate process (`JvmProcess`: timeout, kill, cancel, bounded output). The java home is a constructor parameter, the environment
  (`LD_LIBRARY_PATH`, `JAVA_HOME`) comes from `JvmRuntime`.
- `JvmCompileMain` reads the **same ECJ argument file** as the `:apt` process (`CompilerProtocol`), runs ECJ on a 128 MB-stack thread
  and writes the result file atomically; `ProcessorHost` writes the same `AptReport` event file as before, so logs, incremental state
  and crash attribution are shared by both runtimes. It writes a `.started` marker first, so "the JVM never reached our code"
  (bad option, missing class: `unavailable`, fall back) is told apart from "the JVM died while compiling" (`died`).
- `buildora-jvmhost.jar` is built by Gradle (`compileJvmHost` → `jvmHostJar` → `jvmAssets`, source list `jvmHostSources` in `app/build.gradle`)
  and contains no `javax.*`: the runtime's own `java.compiler` is used. `JavacCompatFactory` comes before ECJ on the class path.
  `scripts/build_jvmhost_jar.py` builds the same jar for the desktop tests.
- **ECJ stays 3.26.0** (what `JavacCompatFactory` patches). It is shipped as `assets/jvm/ecj.jar` (a real jar; the one in the APK is dex),
  so JVM builds work offline. A newer ECJ was not tried: it would need a re-check of the patched internal class.
- Processors load from their **original jars** (`dexProcessors=false`, `URLClassLoader` path of `AptLoaders`); no jsr269 jar on the JVM class path.
  The apt fingerprint contains `rt=jvm|art`, so the two runtimes never share incremental state.

## Selection (`JvmPolicy`, pure Java, unit-tested)
| Setting | JVM ready | JVM not installed | JVM installed, self-test failed | JVM start fails during the build |
|---|---|---|---|---|
| Auto | JVM | ART, reason logged | ART, reason logged | ART, reason logged |
| ART only | ART | ART | ART | n/a |
| JVM only | JVM | build fails, clear message | build fails, names the problem | build fails |
The self-test (`JvmCompileMain --selftest`: loads ECJ, `JavacCompatFactory`, `ProcessorHost`, JSR 269 from the runtime and runs `ecj -version`) is cached per
installation (id, version, SHA, install time, Java version, our jar size/time), so a reinstall or a new Buildora jar re-tests. A start failure during a build clears the cache.
A fallback is only ever caused by the JVM being unusable. Compile errors in user code never cause one.

## Memory
`-Xmx` = the JVM memory limit setting (Auto = half of free RAM, 256 to 1536 MB). Out of memory is detected from exit code 137, an `OutOfMemoryError` in the
result/console, or a processor crash message, and the log suggests raising the limit or switching to ART.

## Tested (sandbox, x86-64 JDK 21 as the "runtime")
- `tests/run_apt_tests.sh`: 107 checks in process; with `APT_JVM_HOME` set, the **same 107 checks again with every processor run on a JVM child process**, with the Android runtime's module list (`APT_JVM_LIMIT=1`, no `jdk.compiler`) and with the full JDK modules.
- `tests/run_jvmc_tests.sh`: 81 checks (policy matrix, command/classpath/env, protocol, fake runtimes for exit 137 / signals / bad options / exec format error / timeout kill / cancel, real JVM self-test, real compile, real `-Xmx16m` out-of-memory, annotation-array model probe).
- `tests/run_jvm_e2e.sh`: 25 scenarios with the real `BuildEngine` (aapt2, ECJ, R8/D8, apksig): JVM / ART / Auto, every fallback case, forced-JVM failure, user compile error is not a fallback reason, projects without processors, cache separation between runtimes.
- `tests/run_jvm_tests.sh`: 47 checks (Phase 0) still pass, including the real arm64 archive.

## NOT tested
- Executing anything on the real Android JRE / ARM (impossible in the sandbox). Whether `JvmCompileMain` runs on it is answered by **Test JVM** on the phone.
- The Gradle tasks (`compileJvmHost`, `jvmHostJar`, `jvmAssets`) were not run (no Maven in the sandbox); the same source list was compiled with ECJ. GitHub Actions is the first real run.
- **Room 2.6.1, Dagger 2.50, Glide, Hilt:** their jars are not available in the sandbox (Maven and Google Maven are blocked; GitHub, npm, PyPI and apt carry none of them). Only AutoValue, AutoService, Guava, JavaPoet, escapevelocity and auto-common were run.
- ECJ 3.26.0 itself: the sandbox could only get a newer ECJ (npm), which all desktop tests used.

## Room: what is known
Room 2.6.1 fails on ART with `NullPointerException` in `EntityProcessor.extractIndices`. A probe processor with members shaped like `@Entity` (`Index[]`, `ForeignKey[]`, `String[]`, a nested annotation default)
shows that ECJ's annotation model returns correct values (empty lists for `{}` defaults, nested annotations, correct `getAnnotation()` arrays), identically in process and on the JVM. That does **not** prove Room works (Room's own box() code was not run),
but it gives no sign of a bug in ECJ's model, which fits the earlier diagnosis of an ART/D8-specific problem. The JVM path is the real test: send the device log.

