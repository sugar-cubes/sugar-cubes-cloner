---
title: "Toolsets: Unsafe, reflection, module opening"
description: "Low-level mechanisms of deep cloning: instance allocation without constructors, field access by Unsafe or reflection, opening JDK packages."
---

# Toolsets

A toolset holds the low-level mechanisms of a cloner: how instances are created without constructors, how fields are
read and written, how the packages of the JDK are opened to the cloner. The defaults suit most applications; this
page is for the cases when the JVM restricts them.

```java
Cloner cloner = Cloners.builder()
    .toolset(Toolsets.conservative())
    .build();
```

## The default toolset

`Toolsets.defaults()` probes the JVM once and takes the fastest mechanisms it allows:

| Mechanism      | Choice, in the order of preference                                                          |
|----------------|---------------------------------------------------------------------------------------------|
| Field access   | `Unsafe`, unless its memory access is denied; reflection; `VarHandle` if `Unsafe` is denied and the agent is started or `java.lang.invoke` is open |
| Allocation     | `Unsafe.allocateInstance()`; `sun.reflect.ReflectionFactory`; constructors as the last fallback |
| Module opening | the cloner agent if started; `Unsafe`, if its memory access is allowed; [Narcissus](https://github.com/toolfactory/narcissus) if it is on the classpath |

`Toolsets.defaults().toString()` tells the choice, e.g.
`Toolset[moduleOpening=UNSAFE, allocation=[UNSAFE, REFLECTION_FACTORY], constructorFallback=constructors, fieldAccess=[UNSAFE, REFLECTION]]`.

!!! note "Warnings of JDK 24+"
    Since JDK 24 the JVM warns once when `sun.misc.Unsafe` accesses memory (JEP 498). The warning is harmless. To get
    rid of it, start the JVM with `--sun-misc-unsafe-memory-access=allow`, or use a toolset without `Unsafe` field
    access (see below) and open the packages the cloner needs: a cloner with a toolset whose
    `usesUnsafeMemoryAccess()` is `false` does not call `Unsafe` for memory. Create that toolset without asking for
    `Toolsets.defaults()`, whose detection tries `Unsafe`. See [Java versions](java-versions.md) for the
    restrictions of every JDK.

## Profiles

| Toolset                    | Mechanisms                                                                           |
|----------------------------|--------------------------------------------------------------------------------------|
| `Toolsets.defaults()`      | chosen for the running JVM, see above                                                |
| `Toolsets.conservative()`  | reflection, `Unsafe` only for fields reflection cannot access, `ReflectionFactory` (`Unsafe` for classes it refuses on JDK 28+), no module opening; the same on every JVM |
| `Toolsets.reflection()`    | reflection for fields: fields of closed packages cannot be copied; on JDK 26+ final fields need `--enable-final-field-mutation` if the JVM denies their mutation |
| `Toolsets.unsafe()`        | `Unsafe` for allocation and fields; a capturing lambda or a record of a closed package of the JDK (`Comparator.comparing(...)`; `Collectors.toList()`, a record since JDK 21) needs its package open, as with `conservative()`: `Unsafe` does not read the fields of hidden classes, a record is created by its constructor |
| `Toolsets.narcissus()`     | the [Narcissus](https://github.com/toolfactory/narcissus) library for fields         |

## A custom toolset

```java
Toolset toolset = Toolsets.builder()
    .moduleOpening(ModuleOpening.INSTRUMENTATION)
    .allocation(Allocation.REFLECTION_FACTORY)
    .fieldAccess(FieldAccess.REFLECTION, FieldAccess.VAR_HANDLE)
    .noConstructorFallback()
    .build();
```

This toolset needs the JVM started with the cloner [agent](agent.md) (`-javaagent:/path/to/sugar-cubes-cloner.jar`),
which opens the packages for `ModuleOpening.INSTRUMENTATION` and for `FieldAccess.VAR_HANDLE`: it works through the
trusted lookup of the JVM. Without the agent `VAR_HANDLE` needs `--add-opens java.base/java.lang.invoke=ALL-UNNAMED`.

Mechanisms are tried in the order of adding; for every type or field the first one which supports it is used. For a
final field which the JVM does not let reflection write (JDK 26+) the next mechanism is used. A
mechanism not available in the JVM fails the build with an explanation; `Toolsets.isAvailable(...)` checks it
beforehand. The `spi` package lets you add your own allocators.

The field access serves the copying without generated copiers. [Generated copiers](performance.md#generated-copiers),
which are on by default, read and write most fields directly, whatever the toolset says. For this reason custom field
adapters (`fieldAdapter(...)`, `fieldAdapters(...)`) are deprecated and leave the API in 3.0: they get all fields only
with `generatedCopiers(false)`, and none of the classes with a [copy constructor](build-tools.md) of the build tools.
To copy the objects of a class in your own way, use a
[custom copier](configuration.md#custom-copiers).

## Closed packages of the JDK

Since JDK 16 reflection cannot access private members of JDK classes unless their packages are open. The default
toolset copies common graphs without any JVM options. If a toolset relies on reflection, open the packages, either by
JVM options:

```
--add-opens java.base/java.util=ALL-UNNAMED
```

(`io.github.sugarcubes.cloner` instead of `ALL-UNNAMED` if the cloner is a named module), or by one of the module
openers:

| `ModuleOpening`   | How                                                                                       |
|-------------------|-------------------------------------------------------------------------------------------|
| `INSTRUMENTATION` | the cloner [agent](agent.md): start the JVM with `-javaagent:/path/to/sugar-cubes-cloner.jar` |
| `UNSAFE`          | `Unsafe`, needs its memory access allowed                                                 |
| `NARCISSUS`       | the Narcissus library on the classpath (`io.github.toolfactory:narcissus:${versions.narcissus}`); since JDK 24 it needs `--enable-native-access=ALL-UNNAMED` to avoid a warning |
| `NONE`            | only what the JVM options open                                                            |

Since JDK 26 a package opened by a module opener is not open enough for reflection to write a final field of its
classes (`TreeMap`, `Optional`, `Collections.unmodifiableList()`), whatever `--enable-final-field-mutation` says: only
`--add-opens` is, or another field access, `UNSAFE` or `VAR_HANDLE`. The default toolset has one of them if `Unsafe`
memory access is allowed or the agent is started.

An opened package stays open for the whole JVM: after a cloner with module opening has copied a graph, a toolset
without it copies such graphs too, while it fails in a fresh JVM. Test a toolset in a JVM of its own.
