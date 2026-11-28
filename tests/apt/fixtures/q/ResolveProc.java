package q;
import java.util.*; import javax.annotation.processing.*; import javax.lang.model.SourceVersion; import javax.lang.model.element.*; import javax.lang.model.util.*; import javax.tools.Diagnostic;
/** Inspects a class from the compile class path that mentions javax.lang.model types (like Glide's processor does with its own library). */
@SupportedAnnotationTypes("p.Hello")
public class ResolveProc extends AbstractProcessor {
  boolean done;
  @Override public SourceVersion getSupportedSourceVersion() { return SourceVersion.latestSupported(); }
  @Override public boolean process(Set<? extends TypeElement> a, RoundEnvironment env) {
    if (done || a.isEmpty()) return false; done = true;
    Elements el = processingEnv.getElementUtils();
    TypeElement te = el.getTypeElement("p.HelloProcessor");
    int n = el.getAllMembers(te).size();
    for (ExecutableElement m : ElementFilter.methodsIn(te.getEnclosedElements())) n += m.getParameters().size();
    processingEnv.getMessager().printMessage(Diagnostic.Kind.NOTE, "resolved p.HelloProcessor members=" + n);
    return false;
  }
}
