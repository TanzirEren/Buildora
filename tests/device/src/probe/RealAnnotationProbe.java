package probe;

import java.lang.annotation.Annotation;
import java.lang.reflect.*;
import java.util.*;
import javax.annotation.processing.*;
import javax.lang.model.SourceVersion;
import javax.lang.model.element.*;
import javax.lang.model.util.*;
import javax.tools.Diagnostic;

/**
 * Buildora device probe 2: inspects a REAL annotation (default androidx.room.Entity) the way Room's annotation box does,
 * for every class that carries it. The annotation class must be loadable on the processor path
 * (add androidx.room:room-common:2.6.1 as an annotation processor entry). Option: -Aprobe.annotation=<class name>.
 * Output lines start with ARTPROBE2.
 */
@SupportedAnnotationTypes("*")
@SupportedOptions("probe.annotation")
public class RealAnnotationProbe extends AbstractProcessor {
    private boolean done;

    @Override public SourceVersion getSupportedSourceVersion() { return SourceVersion.latestSupported(); }

    private void say(String s) { processingEnv.getMessager().printMessage(Diagnostic.Kind.NOTE, "ARTPROBE2 " + s); }

    private static String show(Object o) {
        if (o == null) return "NULL";
        if (o.getClass().isArray()) return o.getClass().getSimpleName() + "(len=" + Array.getLength(o) + ")";
        return o.getClass().getSimpleName() + ":" + o;
    }

    @Override public boolean process(Set<? extends TypeElement> annotations, RoundEnvironment env) {
        if (done) return false;
        String name = processingEnv.getOptions().get("probe.annotation");
        if (name == null) name = "androidx.room.Entity";
        // run in the round that really contains the annotated classes
        List<Element> annotated = new ArrayList<>();
        for (Element root : env.getRootElements())
            for (AnnotationMirror am : root.getAnnotationMirrors())
                if (am.getAnnotationType().toString().equals(name)) annotated.add(root);
        if (annotated.isEmpty()) return false;
        done = true;
        say("annotation=" + name + " classes=" + annotated);
        Class<?> cl;
        try { cl = Class.forName(name, true, getClass().getClassLoader()); }
        catch (Throwable t) { say("CANNOT LOAD " + name + ": " + t + "  (add androidx.room:room-common:2.6.1 as an annotation processor entry)"); return false; }
        say("loaded " + cl.getName() + " from " + cl.getClassLoader().getClass().getSimpleName() + " isAnnotation=" + cl.isAnnotation());
        for (Element root : annotated) {
            try { inspect(root, cl, name); } catch (Throwable t) { say("inspect(" + root + ") THREW " + t); }
        }
        return false;
    }

    private void inspect(Element root, Class<?> cl, String name) {
        AnnotationMirror mirror = null;
        for (AnnotationMirror am : root.getAnnotationMirrors()) if (am.getAnnotationType().toString().equals(name)) mirror = am;
        say("class " + root + " explicit values=" + mirror.getElementValues().size());
        Elements el = processingEnv.getElementUtils();
        Method[] methods = cl.getDeclaredMethods();
        say("declaredMethods=" + methods.length);
        Map<? extends ExecutableElement, ? extends AnnotationValue> withDefaults = el.getElementValuesWithDefaults(mirror);
        for (Method m : methods) {
            Class<?> rt = m.getReturnType();
            String comp = rt.isArray() ? " comp=" + rt.getComponentType().getSimpleName() + (rt.getComponentType().isAnnotation() ? "(annotation)" : rt.getComponentType().isEnum() ? "(enum)" : "") : "";
            Object rd;
            try { rd = m.getDefaultValue(); } catch (Throwable t) { rd = "THREW " + t; }
            ExecutableElement ee = null;
            for (Element e : mirror.getAnnotationType().asElement().getEnclosedElements())
                if (e instanceof ExecutableElement && e.getSimpleName().contentEquals(m.getName())) ee = (ExecutableElement) e;
            AnnotationValue ecjDefault = ee == null ? null : ee.getDefaultValue();
            AnnotationValue viaMap = null;
            for (Map.Entry<? extends ExecutableElement, ? extends AnnotationValue> en : withDefaults.entrySet())
                if (en.getKey().getSimpleName().contentEquals(m.getName())) viaMap = en.getValue();
            say("  " + m.getName() + ": returns " + rt.getSimpleName() + comp + " | reflect default=" + show(rd) + " | ECJ default=" + (ecjDefault == null ? "NULL" : ecjDefault.toString())
                    + " | withDefaults=" + (viaMap == null ? "MISSING" : viaMap.toString()) + " | visitor=" + kind(viaMap));
        }
        // ECJ's own annotation proxy
        try {
            @SuppressWarnings("unchecked") Annotation proxy = root.getAnnotation((Class<? extends Annotation>) cl);
            if (proxy == null) say("root.getAnnotation(cl)=NULL");
            else for (Method m : methods) {
                Object v;
                try { v = m.invoke(proxy); } catch (Throwable t) { v = "THREW " + t; }
                say("  getAnnotation()." + m.getName() + "()=" + show(v));
            }
        } catch (Throwable t) { say("root.getAnnotation(cl) THREW " + t); }
    }

    private String kind(AnnotationValue v) {
        if (v == null) return "none";
        return v.accept(new SimpleAnnotationValueVisitor8<String, Void>("NOT-DISPATCHED(" + v.getClass().getSimpleName() + ")") {
            @Override public String visitArray(List<? extends AnnotationValue> vals, Void p) {
                StringBuilder sb = new StringBuilder("array[" + vals.size() + "]");
                for (AnnotationValue x : vals) sb.append(" ").append(kind(x));
                return sb.toString();
            }
            @Override public String visitAnnotation(AnnotationMirror a, Void p) { return "annotation"; }
            @Override public String visitString(String s, Void p) { return "string"; }
            @Override public String visitBoolean(boolean b, Void p) { return "boolean"; }
            @Override public String visitInt(int i, Void p) { return "int"; }
            @Override public String visitType(javax.lang.model.type.TypeMirror t, Void p) { return "type"; }
            @Override public String visitEnumConstant(VariableElement c, Void p) { return "enum"; }
        }, null);
    }
}
