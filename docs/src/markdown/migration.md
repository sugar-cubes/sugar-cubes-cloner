---
title: "Migrating from cloning (com.rits.cloning)"
description: "Replace the library cloning (io.github.kostaskougios:cloning, formerly uk.com.robust-it:cloning) by Sugar Cubes Cloner: every method of its Cloner and its equivalent."
---

# Migrating from cloning

The library [cloning](https://github.com/kostaskougios/cloning) (`io.github.kostaskougios:cloning`, formerly
`uk.com.robust-it:cloning`, the package `com.rits.cloning`) deep clones objects by their fields, as this cloner does.
This page replaces its API method by method; each line is checked by `CloningMigrationTest` (module `jdk16`) against
cloning 1.13.0: both libraries give the same clone.

## Dependency

=== "Maven"

    ```xml
    <!-- instead of io.github.kostaskougios:cloning or uk.com.robust-it:cloning -->
    <dependency>
        <groupId>io.github.sugar-cubes</groupId>
        <artifactId>sugar-cubes-cloner</artifactId>
        <version>${cloner.version}</version>
    </dependency>
    ```

=== "Gradle"

    ```kotlin
    // instead of io.github.kostaskougios:cloning or uk.com.robust-it:cloning
    implementation("io.github.sugar-cubes:sugar-cubes-cloner:${cloner.version}")
    ```

## API

`com.rits.cloning.Cloner` is configured by its methods; a cloner of this library is configured by the builder and
then does not change:

```java
// cloning
Cloner cloner = new Cloner();
cloner.dontClone(DataSource.class);
cloner.nullInsteadOfClone(Cache.class);
Order clone = cloner.deepClone(order);

// Sugar Cubes Cloner
Cloner cloner = Cloners.builder()
    .typeAction(DataSource.class, CopyAction.ORIGINAL)
    .typeAction(Cache.class, CopyAction.CLEAR)
    .build();
Order clone = cloner.clone(order);
```

| cloning                                              | Sugar Cubes Cloner                                                              |
|------------------------------------------------------|---------------------------------------------------------------------------------|
| `new Cloner()`, `Cloner.standard()`, `Cloner.shared()` | `Cloners.builder()` ... `.build()`, or `Cloners.defaults()` without configuration |
| `cloner.deepClone(o)`                                | `cloner.clone(o)`, or `Cloners.clone(o)` without configuration                  |
| `cloner.shallowClone(o)`                             | `Cloners.builder().shallow(o.getClass()).build().clone(o)`                      |
| `dontClone(A.class)`, `registerImmutable(A.class)`   | `typeAction(A.class, CopyAction.ORIGINAL)`: exactly the class, as in cloning    |
| `dontCloneInstanceOf(A.class)`                       | `typeAction(Predicates.subclass(A.class), CopyAction.ORIGINAL)`                 |
| `nullInsteadOfClone(A.class)`                        | `typeAction(A.class, CopyAction.CLEAR)`                                         |
| `nullInsteadOfCloneFieldAnnotation(M.class)`         | `fieldAction(Predicates.annotatedWith(M.class), CopyAction.CLEAR)`              |
| `setNullTransient(true)`                             | `fieldAction(field -> Modifier.isTransient(field.getModifiers()), CopyAction.CLEAR)` |
| `registerConstant(object)`                           | `singleton(object)`                                                             |
| `registerConstant(A.class, "FIELD")`                 | `singleton(A.class, "FIELD")`                                                   |
| `registerStaticFields(A.class)`                      | `constants(A.class)` for `static final` fields, `singleton(A.class, "field")` for the others |
| `deepCloneDontCloneInstances(o, a, b)`               | `Cloners.builder().singleton(a).singleton(b).build().clone(o)`                  |
| `registerFastCloner(A.class, fastCloner)`            | `copier(A.class, copier)`, see [custom copiers](configuration.md#custom-copiers) |
| `@Immutable`                                         | `@TypePolicy(CopyAction.ORIGINAL)`                                              |
| `@Immutable(subClass = true)`                        | `@TypePolicy(value = CopyAction.ORIGINAL, applyToSubtypes = true)`              |
| `CloningException`                                   | `ClonerException`                                                               |

A fast cloner returns the clone; a copier registers it before copying anything else, so references back to the
object get the clone:

```java
// cloning
cloner.registerFastCloner(Options.class, (original, deepCloner, clones) -> {
    Options copy = new Options();
    copy.values = new ArrayList<>(((Options) original).values);
    return copy;
});

// Sugar Cubes Cloner
Cloners.builder()
    .copier(Options.class, (Options original, CopyContext context) -> {
        Options copy = context.register(new Options());
        copy.values = new ArrayList<>(original.values);
        return copy;
    })
    .build();
```

## What changes

Checked by the same test on JDK 16 and 25, and on the early access build of JDK 28:

- **Records** are created by their canonical constructors from copied components. cloning 1.13.0 fails on them:
  `Can not set final ... field`.
- **Capturing lambdas** are created again with the copies of the captured values; cloning fails on them.
- **Live objects** (threads, executors, open files, sockets, JDBC connections) are not copied: cloning fails with
  `UncopyableObjectException`, which names the type and the object holding it, until the configuration says what the
  clone gets, see [Limitations](limitations.md). cloning fails on a thread with a low-level error which does not
  name it (on JDK 25: an access error to an internal class of the JDK).
- **Shared by default**: loggers (cloning copies a `java.util.logging.Logger`), `java.time` values and the other
  immutable and runtime objects of the JDK, see [JDK types](jdk-types.md).
- **Constants of classes** (values of `static final` fields) are shared without `registerStaticFields()`, from the
  first copied object of the class on, see [constants of classes](configuration.md#constants-of-classes).
  `constants(A.class)` shares them from the start; it takes `static final` fields only, where
  `registerStaticFields()` takes every static field.
- **JDK 28**: cloning cannot create objects there (`UnsupportedOperationException: Run with
  -Djdk.reflect.allowNonSerializableConstruction=true`), this cloner falls back to `Unsafe` by itself, see
  [Java versions](java-versions.md).
