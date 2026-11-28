# ART probe (device diagnostic)

`art-probe.jar` is an annotation processor that reproduces, on the phone, the reflection Room's annotation boxes use
(annotation classes loaded from DEX, `getDeclaredMethods`, `getDefaultValue`, `Proxy` with two interfaces, ECJ annotation
values). It prints every result as `ARTPROBE ...` lines in the build log. On a desktop JVM all steps succeed
(see the expected output in the project notes); a difference on the phone points at the Room crash.

1. Libraries -> Import .jar -> `art-probe.jar` (compile side, so `@probe.E` can be used).
2. Annotation processors -> + -> local path of the same jar (for example `app/libs/art-probe.jar`).
3. Add `@probe.E(tableName = "users") public class Foo {}` (package any) and press Run.
4. Open Full log and send all lines containing `ARTPROBE`.

Sources: `src/probe/*.java`.
