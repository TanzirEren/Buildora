# Buildora v2.1.7 "Ignition": ডিভাইস টেস্ট গাইড (বাংলা)

লক্ষ্য: annotation processor এখন ফোনের JVM-এ চলছে কিনা, আর Room কাজ করছে কিনা দেখা।
প্রতিটি ধাপে নিচের **হুবহু লাইনগুলো** কপি করে পাঠাবেন।

## ধাপ ০: ইনস্টল
1. v2.1.7 APK পুরোনোটার উপর install করুন (প্রজেক্ট ও key থেকে যাবে)।
2. Settings → About এ `2.1.7 Ignition` দেখুন।

## ধাপ ১: Test JVM
1. Settings → JVM runtime → **Test JVM** চাপুন, তারপর **Copy**।
2. পাঠাবেন: পুরো রিপোর্ট। বিশেষ করে এই লাইনগুলো:
   - `result: OK`
   - `compiler self-test: OK` (না হলে `compiler self-test: FAIL - ...` পুরোটা)
   - `ecj: Eclipse Compiler for Java...` লাইন, `exit code` ও `time`
   - `runtime for annotation processing: AUTO`

## ধাপ ২: মেমোরি
1. Settings → **JVM memory limit** = **768 MB** করুন (ফোনে ৩.৪৭ GB RAM, অন্য অ্যাপ বন্ধ রাখুন)। না হলে 1024 MB।

## ধাপ ৩: AutoValue (আগে কাজ করত)
1. AutoValue/AutoService প্রজেক্ট খুলে **▶ Run** (Runtime = Auto)।
2. পাঠাবেন:
   - `Annotation processing runs on the JVM (OpenJDK 17.0.19)` লাইন
   - `Annotation processors: N found in M jars` লাইন
   - `Java: compiling ...` লাইন, শেষের `BUILD SUCCESSFUL in ... s`
   - কোনো `FAIL` বা `error` থাকলে পুরো লগ

## ধাপ ৪: Room (সবচেয়ে গুরুত্বপূর্ণ)
1. Room 2.6.1 প্রজেক্টে Runtime = **JVM only** করুন (Settings → Runtime for annotation processing)।
2. **▶ Run** চাপুন।
3. পাঠাবেন:
   - runtime লাইন (`...runs on the JVM (...)`)
   - processor তালিকা (room-compiler, kotlin, javapoet ... কয়টা jar)
   - সফল হলে `BUILD SUCCESSFUL in ... s` + generated ফাইলের নাম (`..._Impl`)
   - ব্যর্থ হলে **পুরো error ও stack trace** (বিশেষ করে `NullPointerException` ... `extractIndices` থাকলে সেটা, অথবা `out of memory` হিন্ট)
4. ব্যর্থ হলে Copy all দিয়ে পুরোটা পাঠান।

## ধাপ ৫: তুলনা (ART)
1. Runtime = **ART only** করে একই Room প্রজেক্ট Run করুন।
2. পাঠাবেন: `Annotation processing runs on ART (isolated process)` লাইন ও ফলাফল (আগের মতো NPE আসার কথা)।

## ধাপ ৬: Dagger / Glide (থাকলে)
1. Runtime = **Auto** করে Dagger 2.50 এবং Glide প্রজেক্ট Run করুন।
2. পাঠাবেন: runtime লাইন, `BUILD SUCCESSFUL` বা error, সময়।

## ধাপ ৭: Fallback টেস্ট
1. Settings → **Remove JVM runtime**।
2. Runtime = **Auto** → AutoValue প্রজেক্ট Run। আশা: বিল্ড সফল।
   পাঠাবেন: `Annotation processing runs on ART (isolated process); JVM not used: the JVM runtime is not installed`
3. Runtime = **JVM only** → Run। আশা: বিল্ড ব্যর্থ, বার্তা: `Annotation processing is set to "JVM only", but ...`
4. আবার Download করে ইনস্টল করে নিন, Runtime = Auto।

## ধাপ ৮: Cancel ও Timeout
1. Room বিল্ড শুরু করে **Cancel** চাপুন। আশা: দ্রুত থামবে। পাঠাবেন: কত সেকেন্ডে থামল।
2. কোনো বিল্ডে out of memory এলে পাঠাবেন: `Annotation processing ran out of memory on the JVM` লাইন ও আপনার memory limit।

## কী পাঠাবেন (সারসংক্ষেপ)
- Test JVM রিপোর্ট (ধাপ ১)
- ধাপ ৩, ৪, ৫, ৬: runtime লাইন + processor তালিকা + `BUILD SUCCESSFUL in ... s` বা পুরো error
- `FAIL`, `crash`, `out of memory`, `died` শব্দ থাকা যেকোনো লাইন
- ফোনের মডেল (Samsung SM-A035F) ও Android সংস্করণ
