package probe;

import java.lang.reflect.*;
import java.util.*;
import javax.annotation.processing.*;
import javax.lang.model.SourceVersion;
import javax.lang.model.element.*;
import javax.lang.model.util.*;
import javax.tools.Diagnostic;

/**
 * Buildora device probe. Reproduces, step by step, what Room's JavacAnnotationBox does with annotation classes that
 * were loaded from DEX, and prints every result as a note. Add this jar as an annotation processor (and as a library
 * if you want the ECJ part), build, and send the "ARTPROBE" lines of the build log.
 */
@SupportedAnnotationTypes("*")
public class ArtProbeProcessor extends AbstractProcessor {
    private boolean done;

    @Override public SourceVersion getSupportedSourceVersion() { return SourceVersion.latestSupported(); }

    private void say(String s) { processingEnv.getMessager().printMessage(Diagnostic.Kind.NOTE, "ARTPROBE " + s); }

    private static String show(Object o) {
        if (o == null) return "NULL";
        if (o.getClass().isArray()) return o.getClass().getSimpleName() + "(len=" + Array.getLength(o) + ")";
        return o.getClass().getSimpleName() + ":" + o;
    }

    @Override public boolean process(Set<? extends TypeElement> annotations, RoundEnvironment env) {
        if (done) return false;
        done = true;
        say("runtime=" + System.getProperty("java.vm.name") + " " + System.getProperty("java.vm.version") + " api=" + android());
        say("loader=" + getClass().getClassLoader().getClass().getName());
        try { reflection(); } catch (Throwable t) { say("reflection step THREW " + t); }
        try { proxy(); } catch (Throwable t) { say("proxy step THREW " + t); }
        try { ecj(env); } catch (Throwable t) { say("ecj step THREW " + t); }
        return false;
    }

    private static String android() {
        try { return String.valueOf(Class.forName("android.os.Build$VERSION").getField("SDK_INT").get(null)); } catch (Throwable t) { return "?"; }
    }

    /** 1. Plain reflection on an annotation class that came from DEX. */
    private void reflection() {
        Class<?> e = E.class;
        say("E.isAnnotation=" + e.isAnnotation() + " Inner.isAnnotation=" + Inner.class.isAnnotation());
        Method[] ms = e.getDeclaredMethods();
        say("E.getDeclaredMethods count=" + (ms == null ? "NULL" : ms.length));
        for (Method m : ms) {
            Class<?> rt = m.getReturnType();
            String comp = rt.isArray() ? " component=" + rt.getComponentType().getSimpleName() + " componentIsAnnotation=" + rt.getComponentType().isAnnotation() : "";
            Object dv;
            try { dv = m.getDefaultValue(); } catch (Throwable t) { dv = "THREW " + t; }
            say("  method " + m.getName() + " returns " + rt.getSimpleName() + " isArray=" + rt.isArray() + comp + "  getDefaultValue=" + show(dv));
        }
        say("Array.newInstance(Inner,0)=" + show(Array.newInstance(Inner.class, 0)));
    }

    /** 2. The same Proxy pattern Room uses: one proxy implementing the annotation AND a getter interface. */
    private void proxy() {
        final Map<String, Object> map = new HashMap<>();
        for (Method m : E.class.getDeclaredMethods()) {
            Class<?> rt = m.getReturnType();
            Object v;
            if (rt == String.class) v = "tbl";
            else if (rt == boolean.class) v = Boolean.FALSE;
            else if (rt.isArray()) v = Array.newInstance(rt.getComponentType(), 0);
            else v = null;
            map.put(m.getName(), v);
        }
        Object p = Proxy.newProxyInstance(Getter.class.getClassLoader(), new Class<?>[]{E.class, Getter.class}, new InvocationHandler() {
            @Override public Object invoke(Object proxy, Method method, Object[] args) {
                if (method.getName().equals("getArr")) return (Object[]) map.get(args[0]);
                return map.get(method.getName());
            }
        });
        say("proxy created: " + (p instanceof E) + "/" + (p instanceof Getter));
        say("proxy.tableName()=" + show(((E) p).tableName()));
        Inner[] viaAnnotation = ((E) p).indices();
        say("proxy.indices() (as annotation method)=" + show(viaAnnotation));
        Object[] viaGetter = ((Getter) p).getArr("indices");
        say("proxy.getArr(\"indices\") (Room's getAsAnnotationBoxArray)=" + show(viaGetter));
    }

    /** 3. ECJ's side: the same values as the compiler model sees them (needs a class annotated with @probe.E). */
    private void ecj(RoundEnvironment env) {
        Elements el = processingEnv.getElementUtils();
        TypeElement et = el.getTypeElement("probe.E");
        say("ECJ sees probe.E on the compile class path: " + (et != null));
        if (et == null) { say("(add the probe jar under Libraries and annotate a class with @probe.E to run the ECJ part)"); return; }
        int found = 0;
        for (Element root : env.getRootElements()) {
            for (AnnotationMirror am : root.getAnnotationMirrors()) {
                if (!am.getAnnotationType().toString().equals("probe.E")) continue;
                found++;
                say("class " + root + " has @probe.E, explicit values=" + am.getElementValues().size());
                for (ExecutableElement m : ElementFilter.methodsIn(am.getAnnotationType().asElement().getEnclosedElements())) {
                    AnnotationValue dv = m.getDefaultValue();
                    say("  " + m.getSimpleName() + " default=" + (dv == null ? "NULL" : dv.toString()) + " explicit=" + am.getElementValues().containsKey(m));
                    AnnotationValue v = am.getElementValues().containsKey(m) ? am.getElementValues().get(m) : dv;
                    final String name = m.getSimpleName().toString();
                    String kind = v == null ? "NULL-VALUE" : v.accept(new SimpleAnnotationValueVisitor8<String, Void>("not-dispatched") {
                        @Override public String visitArray(List<? extends AnnotationValue> vals, Void p) { return "visitArray(size=" + vals.size() + ")"; }
                        @Override public String visitString(String s, Void p) { return "visitString"; }
                        @Override public String visitBoolean(boolean b, Void p) { return "visitBoolean"; }
                    }, null);
                    say("  " + name + " visitor -> " + kind);
                }
                try {
                    E e = root.getAnnotation(E.class);
                    say("  root.getAnnotation(E.class)=" + (e == null ? "NULL" : "ok indices=" + show(e.indices()) + " primaryKeys=" + show(e.primaryKeys())));
                } catch (Throwable t) { say("  root.getAnnotation(E.class) THREW " + t); }
            }
        }
        if (found == 0) say("no class annotated with @probe.E in this round");
    }
}
