#!/bin/bash
# Phase 1 tests for JvmPolicy / JvmCompiler on a desktop JVM. Needs: JVM_HOME (a java home used as the "runtime"), ECJ_JAR, ANDROID_JAR.
# Builds buildora-jvmhost.jar from our sources first (scripts/build_jvmhost_jar.py), like the Gradle task does.
set -e
: "${JVM_HOME:?set JVM_HOME}"; : "${ECJ_JAR:?set ECJ_JAR}"; : "${ANDROID_JAR:?set ANDROID_JAR}"
W=${WORK:-/tmp/jvmc-tests}; rm -rf "$W"; mkdir -p "$W/cls"
cd "$(dirname "$0")/.."
S=app/src/main/java
E="java -cp $ECJ_JAR org.eclipse.jdt.internal.compiler.batch.Main -1.8 -proc:none -nowarn -encoding UTF-8"
python3 scripts/build_jvmhost_jar.py "$W/buildora-jvmhost.jar"
# the jvm package + protocol must stay Android-API-26 clean and free of ECJ: compile against android.jar only
$E -bootclasspath "$ANDROID_JAR" -sourcepath $S -d "$W/cls" $S/com/tenix/buildora/jvm/JvmPolicy.java $S/com/tenix/buildora/jvm/JvmCompiler.java \
   $S/com/tenix/buildora/jvm/JvmRuntime.java $S/com/tenix/buildora/jvm/JvmProcess.java $S/com/tenix/buildora/build/CompilerProtocol.java 2>&1 | grep -v "^Picked up" || true
# JvmCompileMain needs ECJ's BatchCompiler through CompilerWorker (it is in the host jar, not in this set); the tests only reference its constants
$E -cp "$ECJ_JAR" -sourcepath $S -d "$W/cls" $S/com/tenix/buildora/jvm/JvmCompileMain.java 2>&1 | grep -v "^Picked up" || true
$E -cp "$W/cls:$W/buildora-jvmhost.jar" -d "$W/cls" tests/JvmCompilerTest.java 2>&1 | grep -v "^Picked up" || true
WORK="$W/run" HOST_JAR="$W/buildora-jvmhost.jar" java -cp "$W/cls:$W/buildora-jvmhost.jar:$ECJ_JAR" JvmCompilerTest
