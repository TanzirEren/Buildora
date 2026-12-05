package com.tenix.buildora.build;

import java.io.File;
import java.io.IOException;

/** Everything the build engine needs from its surroundings (Android app or a desktop test harness). */
public interface BuildEnv {
    File aapt2();
    File androidJar();
    File lambdaStubs();
    /** Jar with the JSR 269 API classes for the compile class path of annotation-processing builds, or null. */
    default File jsr269Api() { return null; }
    File m2Dir();
    File dexCacheDir();
    /** Extract bundled tools if needed. */
    void prepare() throws IOException;
    String aapt2Version();

    boolean incremental();
    boolean cleanIntermediates();
    boolean autoVersion();
    boolean dexRelease();
    boolean verifySignature();
    /** Debug builds report crashes to Buildora. */
    default boolean crashReports() { return true; }
    /** Detect libraries from imports / layout tags and add them automatically. */
    default boolean autoLibraries() { return true; }
    /** Global switch for annotation processing (the per-project switch is in the project's configuration). */
    default boolean annotationProcessing() { return true; }
    /** Offline builds: dependencies come from the local cache only. */
    default boolean offline() { return false; }
    /** true on Android: processor jars are dexed and loaded with a DexClassLoader. */
    default boolean dexProcessors() { return false; }
    /** A compiler that runs in a separate process (annotation processing), or null when not available. */
    default JavaCompilerRunner isolatedCompiler(File workDir) { return null; }
    /** Which runtime runs annotation processors: Auto, ART or JVM (the "Runtime for annotation processing" setting). */
    default com.tenix.buildora.jvm.JvmPolicy.Mode jvmMode() { return com.tenix.buildora.jvm.JvmPolicy.Mode.ART; }
    /** Facts about the optional JVM runtime (installed, self-test result). May run the self-test once and cache it. */
    default com.tenix.buildora.jvm.JvmPolicy.Status jvmStatus() { return com.tenix.buildora.jvm.JvmPolicy.Status.notInstalled(); }
    /** A compiler that runs on the JVM runtime (separate process), or null when there is none. */
    default JavaCompilerRunner jvmCompiler(File workDir) { return null; }
    /** The JVM could not be started during a build: forget a cached "self-test passed". */
    default void jvmFailed(String reason) { }
    /** Alignment for native libraries: 4096 or 16384 (16 KB page size devices). */
    int nativeAlign();

    /** keyId: "" = the key selected in Settings, "debug" = Buildora debug key, otherwise a keystore id. */
    Signer.Key signingKey(String keyId) throws Exception;
}
