package q;
import java.util.*; import javax.annotation.processing.*; import javax.lang.model.SourceVersion; import javax.lang.model.element.*; import javax.tools.Diagnostic;
/** Reports how package elements print, like Glide's  appModule.getEnclosingElement().toString(). */
@SupportedAnnotationTypes("p.Hello")
public class PkgProc extends AbstractProcessor {
  boolean done;
  @Override public SourceVersion getSupportedSourceVersion() { return SourceVersion.latestSupported(); }
  @Override public boolean process(Set<? extends TypeElement> a, RoundEnvironment env) {
    if (done || a.isEmpty()) return false; done = true;
    TypeElement te = processingEnv.getElementUtils().getTypeElement("demo.Foo");
    Diagnostic.Kind k = Diagnostic.Kind.NOTE;
    processingEnv.getMessager().printMessage(k, "enclosing=[" + te.getEnclosingElement() + "]");
    processingEnv.getMessager().printMessage(k, "packageOf=[" + processingEnv.getElementUtils().getPackageOf(te) + "]");
    processingEnv.getMessager().printMessage(k, "getPackageElement=[" + processingEnv.getElementUtils().getPackageElement("demo") + "]");
    processingEnv.getMessager().printMessage(k, "javaUtil=[" + processingEnv.getElementUtils().getPackageElement("java.util") + "]");
    for (Element root : env.getRootElements()) processingEnv.getMessager().printMessage(k, "rootEnclosing[" + root + "]=[" + root.getEnclosingElement() + "]");
    processingEnv.getMessager().printMessage(k, "qualified=[" + ((PackageElement) te.getEnclosingElement()).getQualifiedName() + "] kind=" + te.getEnclosingElement().getKind()
        + " sameAsPackageOf=" + te.getEnclosingElement().equals(processingEnv.getElementUtils().getPackageOf(te)));
    return false;
  }
}
