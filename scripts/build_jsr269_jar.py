#!/usr/bin/env python3
"""
Builds app/src/main/assets/jsr269-api.jar: the real JSR 269 API (javax.annotation.processing, javax.lang.model,
javax.tools) compiled from app/src/main/java/javax at Java 8 level.

Why: Android has no JSR 269 classes. The API is compiled INTO the app (so ECJ's annotation engine and processors can
run), and this jar puts the same classes on the ECJ *compile* class path of projects that use annotation processing, so
that ECJ can resolve library classes that mention them (for example a processor jar that is also on the class path).

Usage: ECJ_JAR=<ecj batch jar> ANDROID_JAR=<android.jar> LAMBDA_STUBS=<core-lambda-stubs.jar> python3 scripts/build_jsr269_jar.py
"""
import os, subprocess, sys, tempfile, zipfile

ecj = os.environ["ECJ_JAR"]; android = os.environ["ANDROID_JAR"]; stubs = os.environ.get("LAMBDA_STUBS", "")
src = "app/src/main/java/javax"
files = [os.path.join(r, f) for r, _, fs in os.walk(src) for f in fs if f.endswith(".java") and f != "package-info.java"]
out = tempfile.mkdtemp()
cmd = ["java", "-cp", ecj, "org.eclipse.jdt.internal.compiler.batch.Main", "-1.8", "-proc:none", "-nowarn", "-encoding", "UTF-8",
       "-bootclasspath", android] + (["-classpath", stubs] if stubs else []) + ["-d", out] + files
r = subprocess.run(cmd, capture_output=True, text=True)
if "ERROR" in r.stdout + r.stderr:
    sys.exit(r.stdout + r.stderr)
dest = "app/src/main/assets/jsr269-api.jar"
os.makedirs(os.path.dirname(dest), exist_ok=True)
names = sorted(os.path.join(r, f)[len(out) + 1:] for r, _, fs in os.walk(out) for f in fs)
with zipfile.ZipFile(dest, "w", zipfile.ZIP_DEFLATED) as z:
    for n in names:                                   # fixed timestamps: the jar is reproducible
        zi = zipfile.ZipInfo(n, (2020, 1, 1, 0, 0, 0)); zi.compress_type = zipfile.ZIP_DEFLATED
        z.writestr(zi, open(os.path.join(out, n), "rb").read())
print("wrote", dest, len(names), "classes", os.path.getsize(dest), "bytes")
