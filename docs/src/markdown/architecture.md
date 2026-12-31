---
title: "Architecture of the Java deep cloner"
description: "How the deep cloner is built: modules and packages, copy contexts and copiers, toolsets, the layers of the multi-release jar, generated copiers, copy constructors, and the decisions behind them."
---

# Architecture

This page tells how the cloner is built and why. It is for those who change the cloner, extend it through the
package `spi`, or want to know what runs inside their JVM. What the cloner must do is on the page
[Requirements](requirements.md). The rules of work on the code are in
[CONTRIBUTING](https://github.com/sugar-cubes/sugar-cubes-cloner/blob/main/CONTRIBUTING.md).

## Introduction

The cloner is a library which an application calls inside its JVM. It has no server, no storage and no network:
its architecture is the structure of the code, the jar and the build tools.

The qualities which shape it, in the order of priority:

- **A clone is right or cloning fails.** A clone which silently differs from the original is the worst outcome. A
  type the cloner cannot copy correctly is refused with a message, see [F-errors](requirements.md#F-errors).
- **It works on every JVM without options.** Java 8 to the next early access build, with each restriction of the JDK
  turned on, see [Java versions](java-versions.md).
- **Copying is fast.** The code run for every object, field and element is a few machine instructions where the JVM
  allows it.
- **Nothing but the JDK is required.** Optional libraries switch on faster mechanisms.
- **Errors tell what to do.** A message names the object and a remedy.

## Principles

- **Decide by type once, copy objects many times.** What happens to the objects of a type is decided when the type is
  first met: the configuration is asked, a copier is chosen or generated. The copier is cached. For an object the
  cloner looks up the copier of its class and runs it.
- **Create first, fill later.** A clone is created and registered before its fields are copied. This is what
  reproduces cycles and what lets the default mode work without recursion.
- **Mechanisms behind interfaces.** How an instance is created, how a field is read and written and how a package is
  opened are interfaces of the package `spi`. A toolset is an ordered list of implementations: the first one which
  supports a type or a field is used.
- **The JDK version is known in one place.** Everything which differs between Java versions is behind the interface
  `JdkPlatform`. The multi-release jar loads its implementation for the running JVM. No other code asks for the
  version. The one exception is `ValueClasses`: value classes are a preview of JDK 28, for which the jar has no layer,
  so the class looks up `Class.isValue()` by name.
- **Rules before lists.** Where a property of a type can be derived, it is: the constants of a class are found by
  its `static final` fields, not by a list of names. Lists of JDK types remain where nothing can be derived, and they
  are data of the platform.
- **The exported packages know nothing of the implementation.** The API and `spi` are the base, the implementation
  depends on them. A few classes of the API create the implementation, and a test names them.
- **Behaviour is a contract.** What is copied, shared and refused changes only by the rules of
  [NFR-3](requirements.md#compatibility).
- **Hot code is marked and measured.** The code run for every object carries the annotation `@HotPath`. A change of
  it is measured before and after.

## Components

### Artifacts and modules

Two artifacts are published:

- `sugar-cubes-cloner`: the library, its Java agent and its module descriptor in one multi-release jar;
- `sugar-cubes-cloner-tools`: the annotation processor, the Maven plugin and the Gradle plugin.

The Gradle modules of the project:

| Module                       | Content                                                                               |
|------------------------------|---------------------------------------------------------------------------------------|
| `jdk8`                       | the base of the jar: the API, the engine, the mechanisms, the platform of Java 8       |
| `jdk9`                       | the platform of Java 9: modules, var handles, `jdk.internal.misc.Unsafe`, immutable collections |
| `jdk9-module`                | the module descriptor                                                                  |
| `jdk15`                      | the platform of Java 15: hidden classes                                                |
| `jdk16`                      | the platform of Java 16: records                                                       |
| `jdk24`                      | the platform of Java 24: the ClassFile API                                             |
| `sugar-cubes-cloner`         | assembles the multi-release jar, the Javadoc and the sources                           |
| `sugar-cubes-cloner-tools`   | the build tools                                                                        |
| `tests/*`                    | tests with Kotlin, Scala and Groovy, with the agent and on the module path             |
| `docs`, `examples`           | this site and the examples                                                             |

### Packages and layers

All packages are under `io.github.sugarcubes.cloner`. Only the first two are exported.

| Layer        | Packages                                                   | Role                                                     |
|--------------|------------------------------------------------------------|----------------------------------------------------------|
| API          | the root package, `spi`                                    | what the application sees: cloners, builders, actions, copiers, toolsets, the extension points |
| Agent        | `agent`                                                    | the Java agent: instrumentation for module opening, copy constructors at load time |
| Engine       | `engine`, `generation`                                     | copy contexts, copiers, policies, the provider of copiers, generated copiers, the contract of copy constructors |
| Enhancement  | `enhancement`                                              | adds copy constructors to class files                    |
| Toolset      | `allocation`, `fields`, `reflection`, `unsafe`, `bytecode`, `platform` | the mechanisms and the differences of the JDK versions |
| Utilities    | `util`                                                     | checks, lazy values, caches                              |

A layer uses the layers below it and the API. The engine is used by the API only, through the entry points. The
enhancement is used by the agent only. `ArchitectureTest` checks these rules and that the packages have no cycles.

The entry points of the API which create the implementation are `ReflectionClonerBuilder`, `ToolsetBuilder` with the
classes of the mechanisms, `ToolsetDetection` and the constants of `ObjectCopier`.

### How a clone is made

1. `Cloners.builder()...build()` takes a snapshot of the configuration and assembles the engine: the policies, the
   provider of copiers, the predefined clones, the factory of the copy contexts of the chosen mode.
2. `Cloner.clone(object)` creates a copy context for this call. The context owns the state of one copy: the slots of
   the copied objects and the queue of work.
3. For an object the context asks the provider for the copier of its class. The provider decides in this order: the
   action of the object, the action of its type, a predefined copier of the configuration, and then the kind of the
   type.
4. The kinds of types, in the order of checking: shared, array, annotated with `@TypeCopier`, `Copyable`, a kind of
   the JDK or of a JVM language which the platform knows, and at last a model of the class: its copy constructor, its
   values, its container or its fields.
5. The copier creates the clone, the context registers it in the slot of the original, and the copier copies the
   state.
6. When the queue is empty, the root clone is returned and the context is dropped.

### Copy contexts and slots

A copy context implements `CopyContext`, the interface which copiers call. There is one per mode:

- the sequential context keeps a queue of second phases and runs it in a loop, depth first or breadth first;
- the recursive context runs the second phase of an object at once, on the stack;
- the parallel context, experimental: the thread which calls `clone()` and the threads of an executor copy; each
  thread runs the second phases of the objects it creates from a queue of its own, one thread local of the context
  holds the state of the thread, and a thread gives the older half of its queue, in batches, to the threads which
  have nothing to do.

Every original has a slot in an identity map of the context. A slot goes through the states new, creating, created,
completing and completed, or failed. The single-thread contexts use a plain slot, the parallel context a slot which
synchronizes the same state machine: it changes the state under its monitor and publishes it in a volatile field,
which the other threads read without the monitor.

Copiers are of two kinds:

- A two-phase copier creates an empty clone first and fills it in a second phase. Classes copied by their fields
  and rebuilt containers are of this kind. A reference to an object which is not created yet is copied by asking the
  context, a reference to an object which is being created right now becomes a subscription to its slot.
- A single-phase copier needs the copied values to create the clone: records, immutable collections, capturing
  lambdas, `Copyable` objects, simple custom copiers. It asks the context for complete copies of the values. The
  context then finishes everything the values reference before the constructor runs. A cycle which leads back to
  the object being created cannot be finished and is reported.

### Copiers

| Copier                 | For                                                        | How                                          |
|------------------------|------------------------------------------------------------|----------------------------------------------|
| sharing                | immutable values, identities, constants, `ORIGINAL`        | returns the original                         |
| by fields              | ordinary classes                                           | allocates an instance, copies each field by its adapter |
| generated              | ordinary classes, when the JVM allows                      | a generated class which reads and writes the fields directly |
| by copy constructor    | classes enhanced by the build tools or the agent           | calls the synthetic constructor              |
| container              | lists, deques, hash tables of the JDK                      | creates an empty container, adds the copied elements |
| values                 | records, immutable collections, capturing lambdas          | creates the object from the copied values    |
| array                  | arrays                                                     | copies the elements, primitive arrays at once |
| by `clone()`           | `Date`, `BitSet`, formats of `java.text` and the like      | calls `clone()` of the JDK class             |
| refusing               | live objects                                               | throws `UncopyableObjectException`           |
| custom                 | what the configuration says                                | `ObjectCopier`, `TwoPhaseObjectCopier`, `Copyable` |

The constants of a class are collected when the first object of the class is copied. A constant met in the graph
after that is shared.

### Toolset and mechanisms

A toolset has three parts, each a list of mechanisms in the order of preference:

- allocation: `Unsafe.allocateInstance()`, `ReflectionFactory`, a constructor as the last resort;
- field access: `Unsafe`, reflection, var handles, Narcissus;
- module opening: instrumentation of the agent, `Unsafe`, Narcissus, or none.

`Toolsets.defaults()` probes the running JVM once and chooses what it allows. The other toolsets and the builder fix
the choice. A mechanism is behind an interface of `spi`: `InstanceAllocatorFactory`, `FieldAdapterFactory`,
`Reflection`. The models `FieldsModel`, `ValuesModel` and `ContainerModel` describe a type for the copiers: which
fields it has, from which values it is created, how its elements are read and added. The field adapters and the models
are in `spi` for historical reasons, they are not extension points and leave the API in 3.0.

### Platform layers

`JdkPlatform` has five parts. Each part is a chain of classes, one per Java version which changes it:

- `TypeKinds`: which JDK types are immutable, shared, uncopyable, copied by `clone()`;
- `TypeModels`: the models of JDK containers, immutable collections and records;
- `LowLevelAccess`: `Unsafe`, var handles, the trusted lookup, module opening;
- `ClassDefiner`: how a generated copier is defined and which bytecode engine writes it;
- `StoreFence`: how the writes of a clone are ordered before its publication.

The class `JdkPlatformImpl` exists in the base of the jar and in the versions 9, 15, 16 and 24. The JVM loads the one
of the highest version it supports. Each combines the parts of its version, and a version directory holds only the
parts which change in it. A test task of a layer runs on the JDK of the layer, and the task `jarTest` runs the same
tests against the assembled jar on the other JDKs.

### Generated copiers

For a class copied by its fields the engine generates a copier, see
[Performance](performance.md#generated-copiers). `CopierTemplate` describes the code once, as calls of the interface
`CodeEmitter`. A bytecode engine turns it into a class: the ClassFile API on Java 24 and later, ASM on older
versions if it is on the classpath. The class is defined as a hidden class in the nest of the copied class (Java 15
and later) or as an anonymous class of `Unsafe` (Java 8 to 14), so it reads private fields directly. A class which
cannot get a copier is copied by its fields.

### Copy constructors

A copy constructor is a synthetic constructor `C($CopyConstructor marker, C original, Object context)`. It calls
the copy constructor of the superclass, registers the clone and copies the fields declared by its class through
static methods of `CopyConstructors`. It writes final fields as any constructor does, so the JVM checks nothing. The
contract is described on the page [Build tools](build-tools.md#the-copy-constructor).

The package `enhancement` adds the constructor to a class file. `ClassHierarchy` decides which classes get one,
`CopyConstructorEnhancer` writes it through a bytecode engine. Two callers use it:

- the agent, when a listed class is loaded;
- the build tools, after compilation.

The marker is an annotation type, which also annotates the constructor. The build tools add it to the package of the
class (`MarkerClassFile` writes it), so the signature refers to no class of the cloner. The agent cannot add classes
to a package and uses `CopyConstructor` of the package `generation`, which has the same elements.

`CopyConstructorLookup` finds the constructors. The cloner trusts one only if it knows its contract, and the constructor
calls this very copy of the cloner and the constructor which the superclass has, and copies all fields of the class. The
annotation tells all this: the version of the contract, the class of the cloner and the marker of the constructor of the
superclass, and the names of the fields which the class had when the constructor was written. Otherwise the class is
copied by its fields.

The annotation names the classes by class literals, not by strings. The JVM finds them as it finds the classes named by
the code of the constructor, by the class loader of the annotated class, and a tool which renames the packages of a
library renames both.

### Build tools

The tools jar must not depend on the cloner jar: some Gradle versions cannot read the classes of new Java versions in
a multi-release jar on the classpath of a plugin. So the tools compile the sources of the packages `bytecode` and
`enhancement` of the cloner under their own names, `io.github.sugarcubes.cloner.tools.bytecode` and
`...tools.enhancement`. The tools and the cloner share no package, and both are modules of one module path.

The tools hold no class of Java 24. On Java 24 and later they take the ClassFile engine from the cloner jar on the
classpath of the compilation: a class loader of the tools loads its two classes and renames the package `bytecode`
in their constant pools to the package of the tools. An engine which does not fit gives way to ASM, a dependency of
the tools.

The three tools share `ClassesDirectoryEnhancer`. The annotation processor rewrites the class files which javac has
written. The Maven goal and the Gradle task enhance a directory of classes, which also covers Kotlin, Scala and
Groovy.

## Deployment

- The application has `sugar-cubes-cloner` on its classpath or module path. ASM and Narcissus are added if their
  mechanisms are wanted, see [Dependencies](dependencies.md).
- The same jar is the agent: `-javaagent:/path/to/sugar-cubes-cloner.jar`. The agent class and the library are
  loaded by the system class loader.
- The build has `sugar-cubes-cloner-tools` on the processor path of javac, or as a Maven plugin, or as a Gradle
  plugin. The enhanced classes call the cloner, so the application depends on it at run time, as it does for cloning.
- A generated copier is a class in the nest of the copied class, defined by the class loader of that class.
- The jars are published to Maven Central and to GitHub Packages by the release workflow, signed.

## Security

The cloner reads and writes private state of any class by design. Its boundaries:

- It opens packages of the JDK to itself only, not to the application.
- It runs code of the copied classes in the cases listed in [NFR-11](requirements.md#security) only. It does not run
  `readObject()` or ordinary constructors, so cloning is not a deserialization of untrusted data.
- The configuration is code of the application: copiers, predicates and suppliers run with its rights. The cloner
  is not a sandbox.
- The agent changes only the classes listed by masks in the resources of the application.
- The mechanisms which the JDK plans to remove are isolated in the toolset. Classes with copy constructors need none
  of them.

See also the [security policy](https://github.com/sugar-cubes/sugar-cubes-cloner/blob/main/SECURITY.md).

## How the architecture is checked

- `ArchitectureTest` and `ToolsArchitectureTest` check the dependencies of the packages by ArchUnit.
- The build compares the exported packages with the last release by japicmp, and the module descriptor with the list
  of the checked packages.
- `jar --validate` checks the multi-release jar.
- A test checks that the tools jar and the cloner jar load as modules of one module path.
- `HotPathTest` checks the rules of the code marked by `@HotPath`.
- The test jobs run the suites against the assembled jar on the Java versions between the layers, on OpenJ9 and on
  the early access build of the next JDK.

## Decisions

Each decision names the forces behind it and what it costs.

### D-1. A multi-release jar with a layer per Java version

- Context: the JDK changes the mechanisms of cloning every few releases, and the cloner supports Java 8.
- Decision: code which needs an API of a later version lives in a version of the jar, behind `JdkPlatform`.
- Consequences: no reflection on JDK classes for version checks, and the compiler checks each layer against its
  JDK. The price is a build with five toolchains and tests of every layer both alone and in the jar.

### D-2. Two phases and slots instead of recursion

- Context: graphs are deep (linked lists) and cyclic.
- Decision: a clone is created and registered before it is filled, and the work to fill it waits in a queue.
- Consequences: any depth and any cycle of two-phase objects. Objects which need their values at creation do not
  fit the scheme, see D-3.

### D-3. Single-phase objects get complete values

- Context: a record runs its constructor on the copied components, and the constructor may read through them.
- Decision: before such an object is created, the context completes its values together with what they reference.
  The sequential context runs its queue down to a mark, the parallel one completes the objects the thread met.
- Consequences: this nesting is recursion up to a depth of 64. Beyond it the copier of such objects creates the
  nested ones from frames in the heap (`ValuesDriver`), and a second phase which meets one of them leaves a hole,
  which the driver fills before the object waiting for it is created: chains of any depth, also through lists and
  objects copied by their fields. A copier of the user nested in a frame (a single-phase one, a `Copyable`) uses its
  values at once: the frames it waits for are created by a run of the driver nested in it, which creates only the
  frames given during it. A value shared with the rest of the graph and completed earlier is walked
  (`completeDeeply`, by the references of the originals) and what it references is completed. The walks of a context
  of one thread are one search in depth (`Regions`), which follows every reference once, whatever the number of the
  records: a walk nested in another one goes on with what that one has not visited yet, the objects of a reference
  cycle are one component, and a component which waits for an object being created up the stack is set aside until it
  is met again. A walk which comes to an object given to the driver is suspended until the driver has created it, so
  the order is that of the recursion at any depth. The parallel mode walks a value in a cycle for every record.
  An object which needs one being created up the stack is postponed until that one exists. Then it is created by the
  first which needs it, or after everything else, never nested in the creation of an object which does not need it:
  what is referenced up the stack counts as a cycle and may be incomplete.

### D-4. `Unsafe` first, reflection behind it, copy constructors ahead

- Context: `Unsafe` is the fastest and the widest mechanism, and the JDK is removing its memory access.
- Decision: the default toolset uses `Unsafe` while the JVM allows it and falls back to reflection with module
  opening. Copy constructors are the way which needs neither.
- Consequences: one warning of the JVM on Java 24 and later. An application ready for the removal enhances its
  classes at build time.

### D-5. Generated copiers are hidden classes in the nest of the copied class

- Context: a loop over field adapters costs more than the copying itself.
- Decision: one generated class per copied class, with direct field access by nest membership.
- Consequences: no reflection on the hot path. A class of another class loader needs the trusted lookup, and a class
  of thousands of fields gets no copier.

### D-6. One description of the generated code, two bytecode engines

- Context: ASM is an extra dependency, and the ClassFile API exists only from Java 24.
- Decision: the generated code is written once against `CodeEmitter`. The ClassFile API and ASM implement it.
- Consequences: Java 24 and later need no library. Every generated class has two writers, and both are tested.

### D-7. The build tools compile the shared code under their own package names

- Context: the tools and the cloner both add copy constructors, and the tools cannot depend on the cloner jar.
- Decision: the tools compile the sources of two packages of the cloner under the package of the tools.
- Consequences: no split package and no conflict of versions on one classpath. The ClassFile engine, taken from the
  cloner jar, is relocated at load time.

### D-8. Constants of classes are shared by a rule

- Context: sentinels and canonical instances are compared by identity, and a copy of one breaks the clone.
- Decision: the objects referenced by `static final` fields of the classes of copied objects are shared, also for
  JDK classes. The object given to `clone()` is an exception: the caller asks for a copy of it.
- Consequences: new sentinels of a new JDK are covered without a release. A mutable object kept in a `static final`
  field is shared too, and the configuration names the exceptions.

### D-9. Hash tables are rebuilt

- Context: a hash table copied by its fields keeps the positions of the keys of the original, and a key hashed by
  identity is lost.
- Decision: the hash tables of the JDK are rebuilt by `put()` after their keys are copied.
- Consequences: `hashCode()` and `equals()` of the keys run during cloning, see
  [A-2](requirements.md#constraints-and-assumptions).

## Weak points

Known weaknesses of the structure, with the direction of a remedy:

- The API package creates the implementation through seven entry points. A next major version separates interfaces
  from the implementation, which also allows an artifact of annotations only.
- Deep completeness (D-3) is found by a walk of the originals, not kept as a state of a slot as the second phases
  run: a value shared by many records costs one walk, but the walk reads the fields of the originals.
- The knowledge about JDK types is spread over the chains of `TypeKinds` and `TypeModels`. One registry of decisions
  as data would be reviewed and printed into the page [JDK types](jdk-types.md).
- `CopyContext` serves the authors of simple copiers and the copiers of the engine with one interface.
