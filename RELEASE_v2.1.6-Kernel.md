## Tag

```
v2.1.6
```

## Release title

```
Buildora v2.1.6 "Kernel" — optional JVM runtime (preview) with a Test JVM button
```

## Release notes (paste into the description box)

```md
# Buildora v2.1.6 — Kernel 🧠

First step towards running build tools on a real Java VM. **Your builds do not change in this release.**

## ☕ JVM runtime (preview)
- **Settings → JVM runtime (preview)**: download an Android-built **OpenJDK 17.0.19** JRE (≈ 26 MB download, ≈ 150 MB installed; arm64, arm32 and x86_64)
- Download is verified with a pinned **SHA-256** and installed atomically (a failed install leaves nothing behind)
- **Test JVM**: runs `java -version`, shows exit code, output, ABI, free memory, the exact command and the ELF type of `bin/java`, with **Copy**
- **JVM memory limit** (Auto / 512 / 768 / 1024 / 1536 MB) and **Remove JVM runtime**
- Archives are unpacked with a built-in xz decoder; paths that try to leave the target folder are rejected

## ⚠️ Known limitations
- Annotation processors still run on ART in the separate `:apt` process. Running them on the JVM is the next step and is **not** in this release
- The runtime has **no `javac`** (`jdk.compiler` is not part of this build); newer Java language levels and Kotlin are not available yet
- Not verified on a device yet: please press **Test JVM** and send the report
- Needs about 400 MB free storage while installing

## 🐞 Found a bug?
Tap **Test JVM → Copy** and open an issue with your Android version and device.
```
