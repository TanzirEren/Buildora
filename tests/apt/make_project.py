#!/usr/bin/env python3
"""Creates a small Buildora test project for the desktop harness: make_project.py <kind> <dir>
kinds: autovalue (AutoValue 1.8.2 + AutoService fixture), plain (no processors), badcode (compile error in user code)"""
import json, os, sys
kind, root = sys.argv[1], sys.argv[2]
pkg = "com.example.t"
def w(path, text):
    p = os.path.join(root, path); os.makedirs(os.path.dirname(p), exist_ok=True); open(p, "w").write(text)
cfg = {"appName": "T", "package": pkg, "versionName": "1.0", "versionCode": 1, "minSdk": 21, "targetSdk": 34,
       "dependencies": [], "buildTypes": [], "flavors": [], "modules": []}
if kind == "autovalue":
    cfg["dependencies"] = ["com.google.auto.value:auto-value-annotations:1.8.2"]
    cfg["annotationProcessing"] = {"enabled": True, "timeoutSec": 120, "isolate": True, "incremental": True,
                                   "processors": [{"coord": "com.google.auto.value:auto-value:1.8.2", "enabled": True}], "options": {}}
w("buildora.json", json.dumps(cfg))
w("app/src/main/AndroidManifest.xml", '<?xml version="1.0" encoding="utf-8"?>\n<manifest xmlns:android="http://schemas.android.com/apk/res/android" package="%s">\n'
  '<application android:label="T"><activity android:name=".MainActivity" android:exported="true"><intent-filter>'
  '<action android:name="android.intent.action.MAIN"/><category android:name="android.intent.category.LAUNCHER"/></intent-filter></activity></application></manifest>\n' % pkg)
w("app/src/main/res/values/strings.xml", '<resources><string name="app_name">T</string></resources>\n')
extra = ""
if kind == "autovalue":
    w("app/src/main/java/com/example/t/Person.java", "package com.example.t;\nimport com.google.auto.value.AutoValue;\n@AutoValue\npublic abstract class Person {\n"
      "  public abstract String name();\n  public abstract int age();\n  public static Person of(String n, int a) { return new AutoValue_Person(n, a); }\n}\n")
    extra = "Person.of(\"Ada\", 36).toString()"
elif kind == "badcode":
    extra = "undefinedSymbol()"
else:
    extra = "\"plain\""
w("app/src/main/java/com/example/t/MainActivity.java", "package com.example.t;\nimport android.app.Activity;\nimport android.os.Bundle;\nimport android.widget.TextView;\n"
  "public class MainActivity extends Activity {\n  @Override protected void onCreate(Bundle b) {\n    super.onCreate(b);\n"
  "    TextView t = new TextView(this);\n    t.setText(%s);\n    setContentView(t);\n  }\n}\n" % extra)
