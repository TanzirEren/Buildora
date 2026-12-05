package arr;
import java.lang.annotation.*;
/** Shaped like Room's @Entity: arrays of annotations with {} defaults, plus a String[] and a nested annotation. */
@Retention(RetentionPolicy.CLASS) @Target(ElementType.TYPE)
public @interface Ent {
    In[] indices() default {};
    Fk[] foreignKeys() default {};
    String[] tags() default {};
    String table() default "";
    In single() default @In(name = "dflt");
}
