#!/usr/bin/env python3
"""
Builds buildora-jvmhost.jar the same way Gradle's `jvmHostJar` task does: compiles the explicit source list that is
declared in app/build.gradle (jvmHostSources) against an ECJ jar and the JDK, and zips the classes.
Used by the desktop tests (the sandbox cannot run Gradle). The jar contains NO javax.* classes.

Usage: ECJ_JAR=<ecj jar> python3 scripts/build_jvmhost_jar.py <output.jar>
"""
import os, re, subprocess, sys, tempfile, zipfile

ecj = os.environ["ECJ_JAR"]
out_jar = sys.argv[1]
root = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..")
gradle = open(os.path.join(root, "app/build.gradle")).read()
block = re.search(r"def jvmHostSources = \[(.*?)\]", gradle, re.S).group(1)
files = [os.path.join(root, "app/src/main/java", f) for f in re.findall(r"'([^']+\.java)'", block)]
for f in files:
    if not os.path.isfile(f): sys.exit("missing source: " + f)
tmp = tempfile.mkdtemp()
cmd = ["java", "-cp", ecj, "org.eclipse.jdt.internal.compiler.batch.Main", "-1.8", "-proc:none", "-nowarn", "-encoding", "UTF-8",
       "-classpath", ecj, "-d", tmp] + files
r = subprocess.run(cmd, capture_output=True, text=True)
text = (r.stdout + r.stderr).replace("Picked up", "")
if "ERROR" in text: sys.exit(text)
names = sorted(os.path.join(d, f)[len(tmp) + 1:] for d, _, fs in os.walk(tmp) for f in fs)
bad = [n for n in names if n.startswith("javax/")]
if bad: sys.exit("host jar must not contain javax classes: " + str(bad))
with zipfile.ZipFile(out_jar, "w", zipfile.ZIP_DEFLATED) as z:
    for n in names:
        zi = zipfile.ZipInfo(n, (2020, 1, 1, 0, 0, 0)); zi.compress_type = zipfile.ZIP_DEFLATED
        z.writestr(zi, open(os.path.join(tmp, n), "rb").read())
print("wrote", out_jar, len(names), "classes", os.path.getsize(out_jar), "bytes")
