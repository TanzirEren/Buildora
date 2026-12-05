package arr;
import java.lang.annotation.*;
@Retention(RetentionPolicy.CLASS)
public @interface Fk { Class<?> parent(); String[] parentColumns(); String[] childColumns(); int onDelete() default 1; }
