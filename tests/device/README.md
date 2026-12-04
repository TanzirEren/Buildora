# Device probes

`art-probe2.jar` (also `art-probe.jar`, same content) holds two diagnostic annotation processors. They print `ARTPROBE` / `ARTPROBE2` lines into the build log.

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

## Probe 3: Room's own annotation-box code on the phone (art-probe3.jar)
Calls `JavacAnnotationBoxKt.box(...)` and the proxy it builds, step by step, and prints which step returns null
(`ARTPROBE3` lines). Needs `androidx.room:room-compiler:2.6.1` as an annotation processor entry (it brings room-common).
`art-probe3.jar` contains probes 1, 2 and 3. On a desktop JVM, Room's real box code (compiled from the androidx sources)
returns an empty array for `indices`; a NULL on the phone points at the dexed (D8) code.

## Probe 4: Room's AnnotationListVisitor driven directly (art-probe4.jar)
Instantiates Room's private `AnnotationListVisitor` on the phone and calls it seven different ways (via ECJ's `accept`,
`visit`, the typed method, the bridge, the base class, the interface) to find which call returns null.
Same setup as probe 3. Output lines: `ARTPROBE4`. `art-probe4.jar` contains probes 1-4.
