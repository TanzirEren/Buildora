#!/bin/bash
# Phase 0 JVM-runtime tests on a desktop JVM. Needs: ECJ_JAR, ANDROID_JAR (API-level check of the jvm package), tar, xz, python3.
# Optional: JRE_ARCHIVE=<jre17-android-arm64.tar.xz> runs the checks on the REAL Android archive (it cannot be executed here).
set -e
: "${ECJ_JAR:?set ECJ_JAR}"; : "${ANDROID_JAR:?set ANDROID_JAR}"
W=${WORK:-/tmp/jvm-tests}; rm -rf "$W"; mkdir -p "$W/cls"
cd "$(dirname "$0")/.."
S=app/src/main/java
java -cp "$ECJ_JAR" org.eclipse.jdt.internal.compiler.batch.Main -1.8 -proc:none -nowarn -encoding UTF-8 -bootclasspath "$ANDROID_JAR" \
    -sourcepath $S -d "$W/cls" $S/com/tenix/buildora/jvm/*.java $S/com/tenix/buildora/core/FileUtil.java 2>&1 | grep -v "^Picked up" || true
java -cp "$ECJ_JAR" org.eclipse.jdt.internal.compiler.batch.Main -1.8 -proc:none -nowarn -encoding UTF-8 -cp "$W/cls" -d "$W/cls" tests/JvmTest.java 2>&1 | grep -v "^Picked up" || true
java -Dwork="$W/run" -cp "$W/cls" JvmTest
