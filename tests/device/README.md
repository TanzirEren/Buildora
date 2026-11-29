# Device probes

`art-probe.jar` holds two diagnostic annotation processors. They print `ARTPROBE` / `ARTPROBE2` lines into the build log.

## Probe 1: reflection on DEX-loaded annotations (mirrors Room's annotation box)
1. Libraries -> Import .jar -> `art-probe.jar` (compile side, so `@probe.E` can be used).
2. Annotation processors -> + -> `app/libs/art-probe.jar`.
3. Add `@probe.E(tableName = "users") public class Foo {}` and run. Send the `ARTPROBE` lines (Full log).

## Probe 2: the REAL Room annotation
1. Keep the probe jar as a processor entry; also add `androidx.room:room-common:2.6.1` as a processor entry
   (so `androidx.room.Entity` can be loaded) and the Room library `androidx.room:room-runtime:2.6.1` under Libraries.
2. Add a class annotated `@Entity(tableName = "users")` (with an `@PrimaryKey` field) and run.
3. Send the `ARTPROBE2` lines. Option `-Aprobe.annotation=<class>` inspects another annotation.

Sources: `src/probe/*.java`.
