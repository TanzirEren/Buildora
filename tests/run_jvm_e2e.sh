#!/bin/bash
# Engine-level scenarios for the runtime choice (Auto / ART / JVM) with the REAL BuildEngine: aapt2, ECJ, R8/D8, apksig.
# The "JVM" is the sandbox JVM (JVM_HOME) - not the Android JRE. Needs the same env as run_apt_tests.sh plus JVM_HOME, M2.
set -u
: "${JVM_HOME:?}"; : "${TC:?}"; : "${ECJ_JAR:?}"; : "${R8_JAR:?}"; : "${JSON_JAR:?}"; : "${M2:?}"
cd "$(dirname "$0")/.."
W=${WORK:-/tmp/jvm-e2e}; rm -rf "$W"; mkdir -p "$W/api" "$W/cls"
S=app/src/main/java
E="java -cp $ECJ_JAR org.eclipse.jdt.internal.compiler.batch.Main -1.8 -proc:none -nowarn -encoding UTF-8 -bootclasspath $TC/android.jar"
find $S/javax -name '*.java' > "$W/api.txt"
$E -classpath $TC/lambda-stubs.jar -d "$W/api" @"$W/api.txt" 2>&1 | grep -v Picked
$E -classpath $TC/lambda-stubs.jar:$R8_JAR:$ECJ_JAR:$JSON_JAR:"$W/api" -sourcepath $S -d "$W/cls" tests/AptBuildHarness.java 2>&1 | grep -v Picked
python3 scripts/build_jvmhost_jar.py "$W/host.jar" >/dev/null || exit 2
CP="$W/cls:$W/api:$ECJ_JAR:$R8_JAR:$JSON_JAR"
LIM="java.base,java.xml,java.logging,java.naming,java.sql,java.management,jdk.unsupported"
pass=0; fail=0
ok() { if [ "$2" = 1 ]; then pass=$((pass+1)); else fail=$((fail+1)); echo "FAIL: $1"; fi; }
has() { grep -q -- "$1" "$2" && echo 1 || echo 0; }
nothas() { grep -q -- "$1" "$2" && echo 0 || echo 1; }
# run <name> <kind> <fresh:1|0> <props...>   (project and work dir are kept per name)
run() { local n=$1 kind=$2 fresh=$3; shift 3
  if [ "$fresh" = 1 ]; then rm -rf "$W/p-$n" "$W/w-$n"; python3 tests/apt/make_project.py "$kind" "$W/p-$n"; fi
  java --limit-modules $LIM "$@" -cp "$CP" AptBuildHarness "$W/p-$n" debug "$W/w-$n" "$M2" offline > "$W/$n.log" 2>&1; echo $? > "$W/$n.rc"; }
JV="-Djvm.home=$JVM_HOME -Djvm.host=$W/host.jar -Djvm.ecj=$ECJ_JAR"

run jvm autovalue 1 $JV -Djvm.mode=jvm -Djvm.limit=1
ok "JVM mode (Android-like modules): build succeeds" $([ "$(cat $W/jvm.rc)" = 0 ] && echo 1 || echo 0)
ok "JVM mode: log names the JVM runtime" $(has "Annotation processing runs on the JVM (OpenJDK" $W/jvm.log)
ok "JVM mode: AutoValue ran (generated class compiled)" $(has "AutoValue_Person" $W/jvm.log)
ok "JVM mode: no ART line" $(nothas "runs on ART" $W/jvm.log)
ok "JVM mode: no dexing of processors" $(nothas "dexing processor" $W/jvm.log)
ok "JVM mode: APK produced" $([ -n "$(find $W/p-jvm -name '*.apk' 2>/dev/null)" ] || grep -q "APK" $W/jvm.log && echo 1 || echo 0)

run jvmfull autovalue 1 $JV -Djvm.mode=jvm
ok "JVM mode (full JDK modules incl. jdk.compiler): build succeeds" $([ "$(cat $W/jvmfull.rc)" = 0 ] && echo 1 || echo 0)

run art autovalue 1 -Djvm.mode=art $JV
ok "ART mode: succeeds, log says ART isolated" $([ "$(cat $W/art.rc)" = 0 ] && [ "$(has 'runs on ART' $W/art.log)" = 1 ] && echo 1 || echo 0)
ok "ART mode: JVM never used even though installed" $(nothas "on the JVM" $W/art.log)

run auto autovalue 1 $JV -Djvm.mode=auto -Djvm.limit=1
ok "Auto + ready JVM: uses the JVM" $([ "$(cat $W/auto.rc)" = 0 ] && [ "$(has 'runs on the JVM' $W/auto.log)" = 1 ] && echo 1 || echo 0)

run autonojvm autovalue 1 -Djvm.mode=auto
ok "Auto + no JVM: builds on ART and says why" $([ "$(cat $W/autonojvm.rc)" = 0 ] && [ "$(has 'JVM not used: the JVM runtime is not installed' $W/autonojvm.log)" = 1 ] && echo 1 || echo 0)

run autobad autovalue 1 -Djvm.mode=auto -Djvm.home=$JVM_HOME -Djvm.host=/nope/host.jar -Djvm.ecj=$ECJ_JAR
ok "Auto + self-test failed (host jar missing): builds on ART and says why" $([ "$(cat $W/autobad.rc)" = 0 ] && [ "$(has 'JVM not used' $W/autobad.log)" = 1 ] && [ "$(has 'compiler jar' $W/autobad.log)" = 1 ] && echo 1 || echo 0)

run jvmnone autovalue 1 -Djvm.mode=jvm
ok "JVM mode + no runtime: build FAILS with a clear message, no silent fallback" $([ "$(cat $W/jvmnone.rc)" != 0 ] && [ "$(has 'JVM only' $W/jvmnone.log)" = 1 ] && [ "$(nothas 'runs on ART' $W/jvmnone.log)" = 1 ] && echo 1 || echo 0)

run jvmbad autovalue 1 -Djvm.mode=jvm -Djvm.home=$JVM_HOME -Djvm.host=/nope/host.jar -Djvm.ecj=$ECJ_JAR
ok "JVM mode + self-test failed: fails and names the problem" $([ "$(cat $W/jvmbad.rc)" != 0 ] && [ "$(has 'compiler jar' $W/jvmbad.log)" = 1 ] && echo 1 || echo 0)

run unav autovalue 1 $JV -Djvm.mode=auto -Djvm.limit=1 -Djvm.unavailable=1
ok "Auto + JVM start failure during the build: falls back to ART, build succeeds" $([ "$(cat $W/unav.rc)" = 0 ] && [ "$(has 'using ART instead' $W/unav.log)" = 1 ] && [ "$(has 'runs on ART' $W/unav.log)" = 1 ] && echo 1 || echo 0)
ok "start-failure fallback names the reason" $(has "simulated start failure" $W/unav.log)

run unavjvm autovalue 1 $JV -Djvm.mode=jvm -Djvm.limit=1 -Djvm.unavailable=1
ok "JVM mode + start failure: fails, never falls back" $([ "$(cat $W/unavjvm.rc)" != 0 ] && [ "$(nothas 'runs on ART' $W/unavjvm.log)" = 1 ] && echo 1 || echo 0)

run bad badcode 1 $JV -Djvm.mode=auto -Djvm.limit=1
ok "compile error in user code on the JVM: build fails with the error" $([ "$(cat $W/bad.rc)" != 0 ] && [ "$(has 'undefinedSymbol' $W/bad.log)" = 1 ] && echo 1 || echo 0)
ok "compile error in user code is NOT a reason to fall back to ART" $([ "$(nothas 'using ART' $W/bad.log)" = 1 ] && [ "$(nothas 'runs on ART' $W/bad.log)" = 1 ] && echo 1 || echo 0)

run plain plain 1 $JV -Djvm.mode=auto -Djvm.limit=1
ok "project without processors: builds, no runtime line, JVM not touched" $([ "$(cat $W/plain.rc)" = 0 ] && [ "$(nothas 'Annotation processing runs' $W/plain.log)" = 1 ] && echo 1 || echo 0)

# cache separation: same project and work dir, JVM then ART then JVM. A source is touched before each run so the
# top-level "nothing changed" shortcut does not hide the apt state; the apt state must NOT be shared between runtimes.
touch_src() { echo "// $RANDOM" >> "$W/p-sep/app/src/main/java/com/example/t/MainActivity.java"; }
run sep autovalue 1 $JV -Djvm.mode=jvm -Djvm.limit=1
touch_src; run sep autovalue 0 $JV -Djvm.mode=jvm -Djvm.limit=1; cp $W/sep.log $W/sep2.log
# The line "Annotation processing: running over all sources (...)" is only printed when the previous apt state was ACCEPTED
# (same fingerprint); a state rejected because the runtime/processors changed gives no such line.
ok "same runtime again: the apt state is accepted (reused)" $([ "$(cat $W/sep.rc)" = 0 ] && [ "$(has 'Annotation processing: running over all sources' $W/sep2.log)" = 1 ] && echo 1 || echo 0)
touch_src; run sep autovalue 0 $JV -Djvm.mode=art; cp $W/sep.log $W/sep3.log
ok "switching JVM -> ART: builds on ART with a full compile" $([ "$(cat $W/sep.rc)" = 0 ] && [ "$(has 'runs on ART' $W/sep3.log)" = 1 ] && [ "$(has 'compiling 4 of 4 files (full)' $W/sep3.log)" = 1 ] && echo 1 || echo 0)
ok "switching JVM -> ART: the JVM's apt state is rejected (fingerprint includes the runtime)" $(nothas "Annotation processing: running over all sources" $W/sep3.log)
touch_src; run sep autovalue 0 $JV -Djvm.mode=jvm -Djvm.limit=1; cp $W/sep.log $W/sep4.log
ok "switching ART -> JVM: builds on the JVM and rejects the ART state" $([ "$(cat $W/sep.rc)" = 0 ] && [ "$(has 'runs on the JVM' $W/sep4.log)" = 1 ] && [ "$(nothas 'Annotation processing: running over all sources' $W/sep4.log)" = 1 ] && echo 1 || echo 0)
touch_src; run sep autovalue 0 $JV -Djvm.mode=jvm -Djvm.limit=1; cp $W/sep.log $W/sep5.log
ok "JVM -> JVM after the switch: state accepted again" $([ "$(has 'Annotation processing: running over all sources' $W/sep5.log)" = 1 ] && echo 1 || echo 0)

echo "jvm e2e: $pass passed, $fail failed"
[ $fail = 0 ]
