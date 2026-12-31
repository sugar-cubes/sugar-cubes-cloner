---
title: "Troubleshooting deep cloning errors"
description: "Errors of deep cloning in Java explained: uncopyable objects, inaccessible fields and packages, final fields, Unsafe warnings, and their fixes."
---

# Troubleshooting

## `UncopyableObjectException: Cannot copy java.lang.Thread in com.acme.Task ...`

The graph contains a live object: a thread, a reference, an open file, a socket, a process, an executor. Decide what
the clone gets by a type, field or object action: `CopyAction.ORIGINAL` to share it, `CopyAction.CLEAR` to drop it, or
a custom copier. See [JDK types](jdk-types.md#not-copied-live-objects).

The message names the object which references the live one. To see the whole path from the root, clone the same
graph with `Cloners.builder().mode(CloningMode.RECURSIVE)`, see [Modes](modes.md#recursive-mode-for-diagnostics).

## `UncopyableObjectException: Cannot copy ...$$Lambda... the lambda captures values, which cannot be read ...`

The package of a capturing lambda is not open to the cloner, e.g. a lambda of the JDK with a toolset without module
opening. Use the default toolset, open the package, or share the lambda by `CopyAction.ORIGINAL`, see
[JDK types](jdk-types.md#lambdas).

## `Cannot make ... accessible. Open its package to the cloner ...`

A toolset relies on reflection, and the package of the class is not open to the cloner. Use the default toolset, open
the package by `--add-opens`, or choose a module opening, see [Toolsets](toolsets.md#closed-packages-of-the-jdk).

## `Cannot access field ...`

No field access mechanism of the toolset can access the field. The same remedies as above, or the cloner
[agent](agent.md), which opens the packages; `Toolsets.unsafe()` reaches any field of a normal class, unless the JVM
denies the memory access of `Unsafe` (`--sun-misc-unsafe-memory-access=deny`): then only opening the package helps.

If the JVM runs with the agent already, and the cloner is loaded by the class loader of a web application, use the
cloner 2.4.0 or newer there: older ones do not see the [agent](agent.md#module-opening) of another class loader.

## `The JVM denies writing the final field ... by reflection ...`

JDK 26+ started with `--illegal-final-field-mutation=deny` (a future default) does not let reflection write final
fields. Start the JVM with the cloner [agent](agent.md) or with `--enable-final-field-mutation=ALL-UNNAMED`, add copy
constructors to the class with the [build tools](build-tools.md), or use a toolset with `Unsafe` field access, see
[Java versions](java-versions.md).

For a class of the JDK its package must also be open by `--add-opens`: a package opened when the JVM runs, by a module
opener of a toolset, is not enough, see [Toolsets](toolsets.md#closed-packages-of-the-jdk).

## `The JVM denies the memory access of Unsafe ...`

The toolset needs `Unsafe` field access, and the JVM is started with `--sun-misc-unsafe-memory-access=deny` (a
future default). Use the default toolset, it accesses fields by reflection then.

## `The graph is too deep for the stack of the thread ...`

The recursive mode copies every level of the graph by recursion. The other modes do so only for `Copyable` objects
and single-phase custom copiers nested in each other; records, immutable collections and capturing lambdas are not
limited. Clone in a thread with a larger stack (the `stackSize` of the `Thread` constructor, or `-Xss`), or give a
deep type of your own a `TwoPhaseObjectCopier`, see [Modes](modes.md#depth-of-the-graph).

## `Cannot clone ...: it is part of a reference cycle ...`

An object which creates its clone from copied values (a record, a `Copyable`, a single-phase custom copier) is part of
a cycle which needs it before its clone exists. If a copier of yours is in the cycle, make it a `TwoPhaseObjectCopier`
which gets the values by `context.copy(value, setter)`: the setter is called when the clone exists, `context.copy(value)`
needs it at once. Otherwise break the cycle for cloning, e.g. by `CopyAction.CLEAR` for one of its fields. If the
message says that the constructor fails or replaces a component, the constructor has read a component which is not
completely copied, see [Modes](modes.md#shared-references-and-cycles): give the record a copier.

## `No instance allocator supports ...`

No mechanism of the toolset can create an instance of the class without a constructor, and the constructor fallback
is disabled or the class has no usable constructor. Use the default toolset or enable the constructor fallback. On the
module path the cloner gets no `Unsafe` unless the application requires `jdk.unsupported`, see
[Dependencies](dependencies.md#jdk-modules).

## `Registration mismatch when cloning ...`

A custom copier or a `Copyable` must call `CopyContext.register(clone)` exactly once and return the registered clone.

## `WARNING: sun.misc.Unsafe::... has been called by io.github.sugarcubes.cloner...`

JDK 24+ warns once about `Unsafe` memory access, which the default toolset uses for fields. It is harmless; see
[Toolsets](toolsets.md#the-default-toolset) for how to avoid it.

## `WARNING: Final field ... has been mutated reflectively by class io.github.sugarcubes.cloner...`

JDK 26+ warns once when reflection writes a final field: the toolset accesses fields by reflection. Start the JVM with
`--enable-final-field-mutation=ALL-UNNAMED`, or see [Java versions](java-versions.md#warnings) for the other ways.

## `UnsupportedOperationException: Run with -Djdk.reflect.allowNonSerializableConstruction=true ...`

JDK 28 refuses `sun.reflect.ReflectionFactory` for classes which are not serializable. The toolsets of the cloner
create them by `Unsafe` then; a custom allocator calling `ReflectionFactory` must do the same.

## `Copy constructors: ... gets no copy constructor: ...`

The [agent](agent.md) cannot add the copy constructor to a listed class, e.g. its
superclass has none: list the superclass too, or exclude the class by `!`. The class is cloned as usual.

## `Error creating bean ... No default constructor found`

The class of a Spring bean with a single constructor got a copy constructor, so Spring sees two and does not know which
one to use. Exclude the beans from the masks by `!`, or put `@Autowired` on the constructor, see
[Which classes](build-tools.md#which-classes).

## `Copy constructors: no bytecode engine for the classes of ...`

The agent runs on JDK 8 to 23, where the JVM has no ClassFile API, and neither the cloner nor the class loader sees
ASM. Put `org.ow2.asm:asm` on the classpath, or run on JDK 24+.

## `Copy constructors: the class loader ... does not see the cloner ...`

The classes of the loader would call the cloner from their copy constructors, but the loader does not see it, e.g. a
loader without parent. Its classes are cloned as usual.

## `WARNING: A restricted method in java.lang.System has been called ... narcissus`

[Narcissus](https://github.com/toolfactory/narcissus) loads a native library. Start the JVM with
`--enable-native-access=ALL-UNNAMED`, or remove Narcissus from the classpath if you do not need it.

## `SIGSEGV ... KlassFactory::check_shared_class_file_load_hook ...`

The JVM of JDK 17 to 23 crashes at the start: it has got an archive of application classes (`-XX:SharedArchiveFile`)
and a Java agent, not necessarily the one of the cloner. Start it without the archive or without the agent, or add
`-Xshare:off`, see [Agent](agent.md#class-data-sharing-archives).
