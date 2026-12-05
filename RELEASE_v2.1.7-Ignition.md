## Tag

```
v2.1.7
```

## Release title

```
Buildora v2.1.7 "Ignition" — annotation processors on a real JVM (with automatic ART fallback)
```

## Release notes (paste into the description box)

```md
# Buildora v2.1.7 — Ignition 🔥

Annotation processors can now run on a **real Java VM** (the optional JVM runtime from v2.1.6) instead of ART. ART stays as the automatic fallback.

## ☕ What's new
- **Settings → Runtime for annotation processing:** **Auto** (default) · **ART only** · **JVM only**
  - Auto uses the JVM only when it is installed *and* its self-test passed, otherwise ART
  - JVM only fails with a clear message if the JVM is not ready (no silent fallback)
- The build log states the runtime and the reason, e.g. `Annotation processing runs on the JVM (OpenJDK 17.0.19)`
- Processors load from their original jars (no dexing), use the JVM memory limit and the processor timeout, and are killed on timeout or cancel
- Out-of-memory is reported with a hint to raise **JVM memory limit**
- Works with **Offline builds** (the compiler jars ship inside the app)
- **Test JVM** also runs a compiler self-test (Buildora jar + ECJ + `java.compiler` on your runtime)
- Compile errors in your own code never cause a fallback; only a JVM that cannot start does

## ⚠️ Known limitations
- Verified with real AutoValue / AutoService / Guava / JavaPoet processors on a desktop JVM, **not yet on a phone**
- **Room 2.6.1 is not verified on the JVM path yet** (it failed on ART); Dagger and Glide are not re-verified on the JVM path
- Hilt, KSP, kapt, Kotlin sources and Gradle plugins are still **not** supported
- The runtime has no `javac`; newer Java language levels need a later release
- Needs enough free RAM: raise **JVM memory limit** if a build reports out of memory

## 🐞 Found a bug?
Settings → **Test JVM → Copy**, then the build log, and open an issue with your Android version and device.
```
