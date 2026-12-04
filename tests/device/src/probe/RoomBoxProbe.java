package probe;

import java.lang.annotation.Annotation;
import java.lang.reflect.*;
import java.util.*;
import javax.annotation.processing.*;
import javax.lang.model.SourceVersion;
import javax.lang.model.element.*;
import javax.tools.Diagnostic;

/**
 * Buildora device probe 3: calls ROOM'S OWN code (JavacAnnotationBoxKt.box + the proxy it builds) on the phone and
 * prints which step returns null. Needs room-compiler-processing on the processor path (add androidx.room:room-compiler:2.6.1).
 * Output lines start with ARTPROBE3. Option: -Aprobe.annotation=<annotation class> (default androidx.room.Entity).
 */
@SupportedAnnotationTypes("*")
@SupportedOptions("probe.annotation")
public class RoomBoxProbe extends AbstractProcessor {
    private boolean done;

    @Override public SourceVersion getSupportedSourceVersion() { return SourceVersion.latestSupported(); }

    private void say(String s) { processingEnv.getMessager().printMessage(Diagnostic.Kind.NOTE, "ARTPROBE3 " + s); }

    private static String show(Object o) {
        if (o == null) return "NULL";
        if (o.getClass().isArray()) return o.getClass().getSimpleName() + "(len=" + Array.getLength(o) + ")";
        return o.getClass().getName() + ":" + o;
    }

    private static Throwable root(Throwable t) { while (t.getCause() != null && t.getCause() != t) t = t.getCause(); return t; }

    @Override public boolean process(Set<? extends TypeElement> annotations, RoundEnvironment env) {
        if (done) return false;
        String name = processingEnv.getOptions().get("probe.annotation");
        if (name == null) name = "androidx.room.Entity";
        Element target = null;
        AnnotationMirror mirror = null;
        for (Element root : env.getRootElements())
            for (AnnotationMirror am : root.getAnnotationMirrors())
                if (am.getAnnotationType().toString().equals(name)) { target = root; mirror = am; }
        if (mirror == null) return false;
        done = true;
        ClassLoader cl = getClass().getClassLoader();
        try {
            Class<? extends Annotation> annotation = Class.forName(name, true, cl).asSubclass(Annotation.class);
            Class<?> envCls = Class.forName("androidx.room.compiler.processing.javac.JavacProcessingEnv", true, cl);
            Class<?> cfgCls = Class.forName("androidx.room.compiler.processing.XProcessingEnvConfig", true, cl);
            Class<?> boxKt = Class.forName("androidx.room.compiler.processing.javac.JavacAnnotationBoxKt", true, cl);
            say("classes found: JavacProcessingEnv, XProcessingEnvConfig, JavacAnnotationBoxKt (target " + target + ")");
            Object cfg = cfgCls.getField("Companion").get(null);
            cfg = cfg.getClass().getMethod("getDEFAULT").invoke(cfg);
            Constructor<?> ctor = envCls.getDeclaredConstructors()[0];
            ctor.setAccessible(true);
            Object roomEnv = ctor.newInstance(processingEnv, cfg);
            say("JavacProcessingEnv created: " + roomEnv.getClass().getSimpleName());
            Method boxM = null;
            for (Method m : boxKt.getDeclaredMethods()) if (m.getName().equals("box")) boxM = m;
            say("box method: " + (boxM == null ? "NOT FOUND" : boxM.toString()));
            boxM.setAccessible(true);
            Object box = boxM.invoke(null, mirror, roomEnv, annotation);
            say("box() returned " + show(box));
            Object value = box.getClass().getMethod("getValue").invoke(box);
            say("box.value (annotation proxy) = " + show(value));
            for (Method m : annotation.getDeclaredMethods()) {
                Object v;
                try { v = m.invoke(value); } catch (Throwable t) { v = "THREW " + root(t); }
                say("  value." + m.getName() + "() = " + show(v));
            }
            Method gab = box.getClass().getMethod("getAsAnnotationBoxArray", String.class);
            for (String n : new String[]{"indices", "foreignKeys"}) {
                Object v;
                try { v = gab.invoke(box, n); } catch (Throwable t) { v = "THREW " + root(t); }
                say("box.getAsAnnotationBoxArray(\"" + n + "\") = " + show(v));
            }
            Field f = box.getClass().getDeclaredField("classGetter");
            f.setAccessible(true);
            Object getter = f.get(box);
            say("classGetter = " + getter.getClass().getName() + " handler=" + Proxy.getInvocationHandler(getter).getClass().getName());
            StringBuilder ifs = new StringBuilder();
            for (Class<?> i : getter.getClass().getInterfaces()) ifs.append(i.getName()).append(' ');
            say("proxy interfaces: " + ifs);
            Class<?> cg = Class.forName("androidx.room.compiler.processing.javac.JavacClassGetter", true, cl);
            for (Method m : cg.getDeclaredMethods()) say("  JavacClassGetter." + m.getName() + " returns " + m.getReturnType().getSimpleName());
            Method direct = cg.getMethod("getAsAnnotationBoxArray", String.class);
            Object dv;
            try { dv = direct.invoke(getter, "indices"); } catch (Throwable t) { dv = "THREW " + root(t); }
            say("direct JavacClassGetter.getAsAnnotationBoxArray(\"indices\") = " + show(dv));
            Method gt = cg.getMethod("getAsTypeList", String.class);
            say("(sanity) direct getAsTypeList(\"indices\") = " + show(safe(gt, getter, "indices")));
        } catch (Throwable t) {
            Throwable r = root(t);
            say("PROBE FAILED: " + t + (r != t ? " / root " + r : ""));
            StackTraceElement[] st = r.getStackTrace();
            for (int i = 0; i < st.length && i < 8; i++) say("    at " + st[i]);
        }
        return false;
    }

    private static Object safe(Method m, Object o, Object arg) {
        try { return m.invoke(o, arg); } catch (Throwable t) { return "THREW " + root(t); }
    }
}
