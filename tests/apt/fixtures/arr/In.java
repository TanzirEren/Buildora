package arr;
import java.lang.annotation.*;
@Retention(RetentionPolicy.CLASS)
public @interface In { String name(); String[] cols() default {}; boolean unique() default false; }
