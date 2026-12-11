---
title: "Getting started with deep cloning in Java"
description: "Add the Java deep cloning library from Maven Central, make the first deep copy of an object and configure a reusable, thread safe cloner."
---

# Getting started

## The first clone

```java
import io.github.sugarcubes.cloner.Cloners;

Order clone = Cloners.clone(order);
```

`Cloners.clone()` copies the whole graph reachable from the object: every object is copied once, so shared references
stay shared and cycles stay cycles in the clone. Immutable JDK objects (strings, boxed numbers, `java.time` values and
others) are not copied, the clone references the same instances, see [JDK types](jdk-types.md).

No constructors of your classes are called (except copy constructors added by the [build tools](build-tools.md)):
objects are created the way deserialization creates them, and their fields are copied.

## Cloners

A `Cloner` is configured once and reused:

```java
Cloner cloner = Cloners.builder()
    .typeAction(Predicates.subclass(DataSource.class), CopyAction.ORIGINAL)
    .build();

Order clone = cloner.clone(order);
```

| Method                          | Cloner                                                                 |
|---------------------------------|------------------------------------------------------------------------|
| `Cloners.defaults()`            | the default cloner, the same as `Cloners.builder().build()`            |
| `Cloners.builder()`             | a builder of a configured cloner, see [Configuration](configuration.md) |
| `Cloners.clone(object)`         | clones with the default cloner                                         |

Cloners are thread safe: every call of `clone()` has its own state. A configured cloner prepares its own caches of
copiers, so keep it, for example in a static field or a bean, instead of building one per call. Cloners without
configuration share their copiers: the default cloner and `Cloners.clone(object)` cost nothing to build.

## Errors

Everything that goes wrong while cloning is a `ClonerException`, an unchecked exception; checked exceptions of
custom copiers are wrapped into it. A graph nested deeper than the stack of the thread allows is reported so too,
with the `StackOverflowError` as the cause (see [Modes](modes.md#depth-of-the-graph)). Other errors of the JVM, e.g.
an `OutOfMemoryError`, pass as they are.

`UncopyableObjectException`, a subclass of it, means that the graph contains an object which cannot be copied
meaningfully: a thread, a reference, an open file, a socket, a process, an executor. Decide what the clone gets:

```java
Cloner cloner = Cloners.builder()
    // the clone works with the same executor, of any class which implements ExecutorService
    .typeAction(Predicates.subclass(ExecutorService.class), CopyAction.ORIGINAL)
    // the clone has no worker thread
    .fieldAction(Task.class, "worker", CopyAction.CLEAR)
    .build();
```

See [Troubleshooting](troubleshooting.md) for other messages.

## Java modules

The jar is a multi-release jar with the module `io.github.sugarcubes.cloner`:

```java
module com.acme.app {
    requires io.github.sugarcubes.cloner;
    requires jdk.unsupported;
}
```

On the module path the JVM resolves only the modules which the application requires, and the optional modules of
the cloner are not among them: require `jdk.unsupported`, which gives the cloner `Unsafe`, otherwise it creates objects
only by their constructors without arguments and reaches only the fields of open packages, see
[Dependencies](dependencies.md#jdk-modules). With it the default toolset reaches the fields of any class, see
[Toolsets](toolsets.md). Classes of your named modules are cloned faster with generated copiers if their packages are
open to the cloner:

```java
module com.acme.model {
    opens com.acme.model to io.github.sugarcubes.cloner;
}
```

Classes on the classpath need nothing.
