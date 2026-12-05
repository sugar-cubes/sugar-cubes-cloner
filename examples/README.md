# Examples

Deep copies of Java objects with [Sugar Cubes Cloner](https://sugar-cubes.github.io/sugar-cubes-cloner/) in typical
tasks. Every example has a test and is built with the library, so it works with the current version.

```kotlin
implementation("io.github.sugar-cubes:sugar-cubes-cloner:2.3.0")
```

| Task | Example | What it shows |
|---|---|---|
| Undo, snapshots | [`Editor`](src/main/java/com/acme/examples/undo/Editor.java) | `Cloners.clone()` of a document with records and lists before every change, no code in the document classes |
| A new entity from a template | [`Orders`](src/main/java/com/acme/examples/template/Orders.java) | `fieldValue` for the identifier, the version and the creation time, `CopyAction.ORIGINAL` for another entity |
| Objects holding services | [`Jobs`](src/main/java/com/acme/examples/services/Jobs.java) | an executor shared by `Predicates.subclass`, loggers shared by default, `UncopyableObjectException` without the configuration |
| Defensive copies | [`ProductCache`](src/main/java/com/acme/examples/cache/ProductCache.java) | a cache which returns copies, so callers cannot change the cached objects |

Run them: `./gradlew :examples:test`. The migration from the library cloning (`com.rits.cloning`) is checked by
[`CloningMigrationTest`](../jdk16/src/test/java/io/github/sugarcubes/cloner/migration/CloningMigrationTest.java), see
[Migrating from cloning](https://sugar-cubes.github.io/sugar-cubes-cloner/migration/).
