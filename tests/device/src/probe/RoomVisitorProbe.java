package probe;

import java.lang.annotation.Annotation;
import java.lang.reflect.*;
import java.util.*;
import javax.annotation.processing.*;
import javax.lang.model.SourceVersion;
import javax.lang.model.element.*;
import javax.tools.Diagnostic;

/**
 * Buildora device probe 4: drives Room's private AnnotationListVisitor directly on the phone and prints which call
 * returns null. Options: -Aprobe.annotation=<annotation class> (default androidx.room.Entity),
 * -Aprobe.member=<member name> (default indices). Output lines start with ARTPROBE4.
 */
@SupportedAnnotationTypes("*")
@SupportedOptions({"probe.annotation", "probe.member"})
public class RoomVisitorProbe extends AbstractProcessor {
    private boolean done;

    @Override public SourceVersion getSupportedSourceVersion() { return SourceVersion.latestSupported(); }

    private void say(String s) { processingEnv.getMessager().printMessage(Diagnostic.Kind.NOTE, "ARTPROBE4 " + s); }

    private static String show(Object o) {
        if (o == null) return "NULL";
        if (o.getClass().isArray()) return o.getClass().getSimpleName() + "(len=" + Array.getLength(o) + ")";
        return o.getClass().getName();
    }

    private static Throwable root(Throwable t) { while (t.getCause() != null && t.getCause() != t) t = t.getCause(); return t; }

    @Override public boolean process(Set<? extends TypeElement> annotations, RoundEnvironment env) {
        if (done) return false;
        String name = processingEnv.getOptions().get("probe.annotation");
        if (name == null) name = "androidx.room.Entity";
        String member = processingEnv.getOptions().get("probe.member");
        if (member == null) member = "indices";
        AnnotationMirror mirror = null;
        for (Element root : env.getRootElements())
            for (AnnotationMirror am : root.getAnnotationMirrors())
                if (am.getAnnotationType().toString().equals(name)) mirror = am;
        if (mirror == null) return false;
        done = true;
        ClassLoader cl = getClass().getClassLoader();
        try {
            Class<? extends Annotation> annotation = Class.forName(name, true, cl).asSubclass(Annotation.class);
            Method am = annotation.getDeclaredMethod(member);
            Class<?> component = am.getReturnType().getComponentType();
            say("member " + member + " returns " + am.getReturnType().getSimpleName() + " component=" + component);
            Class<?> envCls = Class.forName("androidx.room.compiler.processing.javac.JavacProcessingEnv", true, cl);
            Class<?> cfgCls = Class.forName("androidx.room.compiler.processing.XProcessingEnvConfig", true, cl);
            Object cfg = cfgCls.getField("Companion").get(null);
            cfg = cfg.getClass().getMethod("getDEFAULT").invoke(cfg);
            Constructor<?> ec = envCls.getDeclaredConstructors()[0];
            ec.setAccessible(true);
            Object roomEnv = ec.newInstance(processingEnv, cfg);

            Class<?> vis = Class.forName("androidx.room.compiler.processing.javac.AnnotationListVisitor", true, cl);
            say("visitor class " + vis.getName() + " super=" + vis.getSuperclass().getName() + " loader=" + vis.getClassLoader().getClass().getSimpleName()
                    + " superLoader=" + vis.getSuperclass().getClassLoader().getClass().getSimpleName());
            for (Method m : vis.getDeclaredMethods())
                say("  declared " + m.getName() + Arrays.toString(m.getParameterTypes()) + " -> " + m.getReturnType().getSimpleName()
                        + " bridge=" + m.isBridge() + " synthetic=" + m.isSynthetic());
            Constructor<?> vc = vis.getDeclaredConstructors()[0];
            vc.setAccessible(true);
            Object visitor = vc.newInstance(roomEnv, component);
            say("visitor created: " + show(visitor));

            AnnotationValue value = null;
            for (Map.Entry<? extends ExecutableElement, ? extends AnnotationValue> e : processingEnv.getElementUtils().getElementValuesWithDefaults(mirror).entrySet())
                if (e.getKey().getSimpleName().contentEquals(member)) value = e.getValue();
            say("annotation value = " + value + " (" + (value == null ? "none" : value.getClass().getName()) + ")");

            AnnotationValueVisitorLike v = new AnnotationValueVisitorLike(visitor);
            say("1. value.accept(visitor, null) [what ECJ + Room do] = " + show(v.viaAccept(value)));
            say("2. visitor.visit(value)         [Room's call]        = " + show(v.viaVisit(value)));
            Method typed = vis.getDeclaredMethod("visitArray", List.class, Void.class);
            typed.setAccessible(true);
            say("3. typed visitArray(emptyList, null)                 = " + show(typed.invoke(visitor, new ArrayList<AnnotationValue>(), null)));
            Method bridge = vis.getDeclaredMethod("visitArray", List.class, Object.class);
            bridge.setAccessible(true);
            say("4. bridge visitArray(emptyList, null)                = " + show(bridge.invoke(visitor, new ArrayList<AnnotationValue>(), null)));
            Method base = javax.lang.model.util.SimpleAnnotationValueVisitor6.class.getDeclaredMethod("visitArray", List.class, Object.class);
            say("5. base SimpleAnnotationValueVisitor6.visitArray(...)  = " + show(base.invoke(visitor, new ArrayList<AnnotationValue>(), null)) + " (invokes the override if virtual dispatch works)");
            // javax interface dispatch from Java: same visitor typed as the interface
            javax.lang.model.element.AnnotationValueVisitor<Object, Object> iface = (javax.lang.model.element.AnnotationValueVisitor<Object, Object>) visitor;
            say("6. interface call iface.visitArray(emptyList, null)    = " + show(iface.visitArray(new ArrayList<AnnotationValue>(), null)));
            say("7. value.accept(iface, null)                           = " + show(value.accept(iface, null)));
        } catch (Throwable t) {
            Throwable r = root(t);
            say("PROBE FAILED: " + t + (r != t ? " / root " + r : ""));
            StackTraceElement[] st = r.getStackTrace();
            for (int i = 0; i < st.length && i < 8; i++) say("    at " + st[i]);
        }
        return false;
    }

    /** Small helper so the probe does not need compile-time access to Room's classes. */
    private static final class AnnotationValueVisitorLike {
        private final Object visitor;
        AnnotationValueVisitorLike(Object visitor) { this.visitor = visitor; }
        @SuppressWarnings("unchecked")
        Object viaAccept(AnnotationValue v) { return v.accept((javax.lang.model.element.AnnotationValueVisitor<Object, Object>) visitor, null); }
        @SuppressWarnings("unchecked")
        Object viaVisit(AnnotationValue v) {
            return ((javax.lang.model.util.AbstractAnnotationValueVisitor6<Object, Object>) visitor).visit(v);
        }
    }
}
