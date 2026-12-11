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
| A new JPA entity from a loaded one | [`Invoices`](src/main/java/com/acme/examples/jpa/Invoices.java) | a detached invoice of Hibernate copied with its lines into new entities: `fieldValue` for the identifiers and the versions, `CopyAction.ORIGINAL` for the customer, copiers which replace the collections of Hibernate by collections of the JDK; the test persists the copy in H2 |
| Records with mutable components | [`Playlists`](src/main/java/com/acme/examples/records/Playlists.java) | a snapshot of a record which holds a list, an array and mutable objects: the copy does not change with the original, the record is created by its canonical constructor |
| Data classes of Kotlin | [`Orders`](kotlin/src/main/kotlin/com/acme/examples/kotlin/Orders.kt) | `copy()` of a data class shares its mutable lists and maps, a deep clone does not; `copy()` of the clone changes the properties |
| Objects holding services | [`Jobs`](src/main/java/com/acme/examples/services/Jobs.java) | an executor shared by `Predicates.subclass`, loggers shared by default, `UncopyableObjectException` without the configuration |
| Defensive copies | [`ProductCache`](src/main/java/com/acme/examples/cache/ProductCache.java) | a cache which returns copies, so callers cannot change the cached objects |

Run them: `./gradlew :examples:test :examples:kotlin:test`. The migration from the library cloning (`com.rits.cloning`) is checked by
[`CloningMigrationTest`](../jdk16/src/test/java/io/github/sugarcubes/cloner/migration/CloningMigrationTest.java), see
[Migrating from cloning](https://sugar-cubes.github.io/sugar-cubes-cloner/migration/).
