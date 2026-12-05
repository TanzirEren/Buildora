# Third-party notices

## Java Compiler API (javax.annotation.processing, javax.lang.model, javax.tools)

Located in `app/src/main/java/javax/`. These are the real OpenJDK 17 `java.compiler` module sources
(GPL v2 with the Classpath Exception), shipped because Android does not provide the JSR 269 API
that annotation processors and ECJ's annotation-processing engine are written against.

Changes for Android (everything else is unmodified):
- `javax.tools.ToolProvider`: no module system / system compiler on Android; the methods return `null`.
- `javax.lang.model.SourceVersion`: `latestSupported()` is `RELEASE_8` (Buildora compiles at Java 8 level).
- `javax.tools.StandardJavaFileManager`: private interface helpers became package-visible statics
  (Java 8 source level); `var` / diamond-on-anonymous-class removed in `ElementScanner14`.
- `module-info.java` removed; `javax.annotation.processing.Generated` removed (Android's android.jar already provides it).

Licensed under GPLv2 + Classpath Exception: linking these classes into Buildora does not
change the MIT license of Buildora's own code.

## xz-java (bundled)

`app/src/main/java/org/tukaani/xz/` is the unmodified `org.tukaani.xz` package of XZ for Java 1.10
(https://tukaani.org/xz/java.html, https://github.com/tukaani-project/xz-java), 0BSD licensed (public-domain-equivalent).
It decodes the `.tar.xz` runtime archive, because Android has no xz decoder.

## OpenJDK runtime (downloaded on demand, not bundled in the APK)

Settings -> JVM runtime downloads an Android build of OpenJDK 17 from
https://github.com/AngelAuraMC/angelauramc-openjdk-build (release `download_jre17`, OpenJDK 17.0.19, built with the Android NDK).
OpenJDK is licensed under the GNU General Public License version 2 with the Classpath Exception; the full texts are inside the
downloaded runtime (`legal/`). The runtime runs as a separate process (like `aapt2`), it is not linked into Buildora, and Buildora's
own MIT license is unaffected. The files are verified against a pinned SHA-256 (see `JvmCatalog.java`) before they are installed.
Source code of that build: the repository above and https://github.com/openjdk/jdk17u.

## Eclipse Compiler for Java (ECJ) as a plain jar, and Buildora's JVM compiler jar (v2.1.7)
The APK now also carries `assets/jvm/ecj.jar`: the same ECJ 3.26.0 (EPL-2.0, https://www.eclipse.org/jdt/core/) that the app already
used, as a normal jar so it can run on the downloaded JVM runtime. `assets/jvm/buildora-jvmhost.jar` is built from Buildora's own
sources (MIT) plus the patched ECJ internal class `JavacCompatFactory` (EPL-2.0, see the file header). Neither jar contains the
`javax.*` (JSR 269) API: on the JVM that comes from the runtime's own `java.compiler` module (OpenJDK, GPLv2 + Classpath Exception).

## Others
ECJ (EPL-2.0), R8/D8 (BSD-3), apksig (Apache-2.0), JGit (EDL), SLF4J (MIT), AndroidX (Apache-2.0).
