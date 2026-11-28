package probe;
import java.lang.annotation.*;
/** Mirrors the shape of Room's @Entity: arrays of annotations, empty-array defaults, strings, booleans. */
@Retention(RetentionPolicy.CLASS) @Target(ElementType.TYPE)
public @interface E { String tableName() default ""; Inner[] indices() default {}; String[] primaryKeys() default {}; boolean inherit() default false; }
