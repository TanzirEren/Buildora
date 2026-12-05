package arr;
import java.io.*;
import java.util.*;
import javax.annotation.processing.*;
import javax.lang.model.SourceVersion;
import javax.lang.model.element.*;
import javax.lang.model.type.*;
import javax.tools.Diagnostic;

/** Prints what the annotation model returns for annotation-array members (the shape Room's box() depends on). */
@SupportedAnnotationTypes("arr.Ent")
public class ArrProbe extends AbstractProcessor {
    @Override public SourceVersion getSupportedSourceVersion() { return SourceVersion.latestSupported(); }
    static String fmt(Object v) {
        if (v instanceof AnnotationValue) return fmt(((AnnotationValue) v).getValue());
        if (v instanceof List) { StringBuilder sb = new StringBuilder("["); for (Object o : (List<?>) v) { if (sb.length() > 1) sb.append(','); sb.append(fmt(o)); } return sb.append(']').toString(); }
        if (v instanceof AnnotationMirror) {
            AnnotationMirror m = (AnnotationMirror) v; StringBuilder sb = new StringBuilder("@" + m.getAnnotationType().asElement().getSimpleName() + "(");
            TreeMap<String, String> t = new TreeMap<>();
            for (Map.Entry<? extends ExecutableElement, ? extends AnnotationValue> e : m.getElementValues().entrySet()) t.put(e.getKey().getSimpleName().toString(), fmt(e.getValue()));
            for (Map.Entry<String, String> e : t.entrySet()) { if (sb.charAt(sb.length() - 1) != '(') sb.append(','); sb.append(e.getKey()).append('=').append(e.getValue()); }
            return sb.append(')').toString();
        }
        return String.valueOf(v);
    }
    @Override public boolean process(Set<? extends TypeElement> annos, RoundEnvironment env) {
        StringBuilder out = new StringBuilder();
        List<Element> els = new ArrayList<>(env.getElementsAnnotatedWith(processingEnv.getElementUtils().getTypeElement("arr.Ent")));
        Collections.sort(els, new Comparator<Element>() { public int compare(Element a, Element b) { return a.getSimpleName().toString().compareTo(b.getSimpleName().toString()); } });
        for (Element el : els) {
            String n = el.getSimpleName().toString();
            for (AnnotationMirror m : el.getAnnotationMirrors()) {
                TreeMap<String, String> exp = new TreeMap<>(), dfl = new TreeMap<>();
                for (Map.Entry<? extends ExecutableElement, ? extends AnnotationValue> e : m.getElementValues().entrySet()) exp.put(e.getKey().getSimpleName().toString(), fmt(e.getValue()));
                for (Map.Entry<? extends ExecutableElement, ? extends AnnotationValue> e : processingEnv.getElementUtils().getElementValuesWithDefaults(m).entrySet()) dfl.put(e.getKey().getSimpleName().toString(), fmt(e.getValue()));
                out.append(n).append(" explicit=").append(exp).append('\n');
                out.append(n).append(" withDefaults=").append(dfl).append('\n');
                // value class of an array member (a List of AnnotationValue per the spec)
                AnnotationValue iv = dfl.containsKey("indices") ? processingEnv.getElementUtils().getElementValuesWithDefaults(m).entrySet().iterator().next().getValue() : null;
                for (Map.Entry<? extends ExecutableElement, ? extends AnnotationValue> e : processingEnv.getElementUtils().getElementValuesWithDefaults(m).entrySet())
                    if (e.getKey().getSimpleName().contentEquals("indices")) out.append(n).append(" indices.valueClassIsList=").append(e.getValue().getValue() instanceof List).append('\n');
            }
            Ent a = el.getAnnotation(Ent.class);
            if (a == null) { out.append(n).append(" getAnnotation=null\n"); continue; }
            StringBuilder p = new StringBuilder();
            In[] ix = a.indices(); Fk[] fk = null; String[] tg = a.tags();
            p.append("indices=").append(ix == null ? "NULL" : String.valueOf(ix.length));
            if (ix != null) for (In i : ix) p.append(" in(").append(i.name()).append(',').append(Arrays.toString(i.cols())).append(',').append(i.unique()).append(')');
            try { fk = a.foreignKeys(); p.append(" fks=").append(fk == null ? "NULL" : String.valueOf(fk.length)); }
            catch (MirroredTypeException e) { p.append(" fks=MirroredTypeException"); }
            catch (MirroredTypesException e) { p.append(" fks=MirroredTypesException"); }
            p.append(" tags=").append(tg == null ? "NULL" : Arrays.toString(tg));
            p.append(" single=").append(a.single() == null ? "NULL" : a.single().name());
            out.append(n).append(" getAnnotation ").append(p).append('\n');
        }
        if (out.length() > 0) {
            String f = processingEnv.getOptions().get("probe.out");
            try (Writer w = new FileWriter(f, true)) { w.write(out.toString()); } catch (IOException e) { processingEnv.getMessager().printMessage(Diagnostic.Kind.ERROR, "probe write: " + e); }
        }
        return false;
    }
}
