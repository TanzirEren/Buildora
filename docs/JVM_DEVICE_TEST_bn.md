# JVM ডিভাইস টেস্ট (বাংলা)

1. Buildora v2.1.6 ইনস্টল করুন (আগের ভার্সনের ওপর)। স্টোরেজে অন্তত ৪০০ MB ফাঁকা রাখুন, ওয়াই-ফাই চালু করুন।
2. **Settings → JVM runtime (preview) → Download JVM runtime** চাপুন। প্রায় ২৬ MB নামবে, তারপর "Unpacking" দেখাবে। শেষে "JVM runtime installed" লেখা আসবে।
3. **Test JVM** চাপুন। কয়েক সেকেন্ড পর রিপোর্ট আসবে। **Copy** চেপে পুরোটা আমাকে পাঠান।
4. সফল হলে রিপোর্টে এই লাইনগুলো থাকবে: `exit code: 0`, `openjdk version "17.0.19"`, `Max. Heap Size`, `result: OK`।
5. ব্যর্থ হলে `result: FAIL - ...` লাইনটি এবং `exit code`, `ELF machine`, `canExecute` লাইন আমার দরকার। এগুলোই বলে দেবে সমস্যা কোথায়।
6. ঐচ্ছিক: **JVM memory limit** বদলে (যেমন 512 MB) আবার Test JVM চালিয়ে দেখুন `-Xmx` লাইন বদলাচ্ছে কিনা।

পাঠানোর লাইন (রিপোর্টের শুরু): `BUILDORA-JVM-TEST 1`, `device:`, `android:`, `abis:`, `memory:`, `bin/java:`, `command:`, `exit code:`, `result:`।
