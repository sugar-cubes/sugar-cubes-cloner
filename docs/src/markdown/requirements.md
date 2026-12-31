---
title: "Requirements of the Java deep cloner"
description: "What the deep cloner must do: functional requirements by feature, quality requirements, constraints and assumptions, and how each is verified."
---

# Requirements

This page states what the cloner must do, not how it is built: the [Architecture](architecture.md) page tells that.
The other pages of the guide explain the same behaviour for the user. Where they differ from this page, this page
is the reference and the difference is a defect.

## Overview

The cloner is a Java library. An application calls it to get a deep copy of an object graph: a second graph of new
objects with the same state and the same shape, which the application changes without changing the first one.

In scope:

- the library `sugar-cubes-cloner`: the cloners, their configuration, the Java agent in the same jar;
- the build tools `sugar-cubes-cloner-tools`: an annotation processor, a Maven plugin and a Gradle plugin, which add
  copy constructors to classes.

Out of scope:

- copying between JVMs, to a file or over a network: that is serialization;
- mapping an object to another class: that is a mapper;
- copying state which an object keeps outside its fields, see [Limitations](limitations.md).

The cloner works inside one JVM. It has two kinds of users:

- the application developer calls `Cloners` and configures cloners;
- the build engineer adds the build tools or the agent to a build or to the start of a JVM.

It depends on nothing but the JDK. ASM and Narcissus are optional, see [Dependencies](dependencies.md).

## Glossary

- **Action**: What a clone gets for an object, a field or a type: a copy (`DEFAULT`), the original object (`ORIGINAL`)
  or nothing (`CLEAR`).
- **Clone**: The copy of an original object, or the copy of the whole graph.
- **Cloner**: An object which copies graphs by one fixed configuration. It is built once and used from any number of
  threads.
- **Constant of a class**: An object which a `static final` field of a class references. Clones share the constants of
  the classes of copied objects.
- **Container**: A collection or a map whose clone is built again from the copies of its elements.
- **Copier**: The code which makes the clone of the objects of one type.
- **Copy constructor**: A synthetic constructor which the build tools or the agent add to a class. It copies the
  fields of the class without reflection and without `Unsafe`.
- **Graph**: All objects reachable from the object given to the cloner by references in fields, array elements and
  elements of containers.
- **Live object**: An object whose state is outside its fields: a thread, an open file, a socket, a running
  computation.
- **Mode**: The way a graph is traversed: sequential, recursive or parallel.
- **Original**: An object of the graph which is cloned.
- **Shared object**: An object which the clone references instead of a copy: the original and the clone see the same
  object.
- **Toolset**: The set of low-level mechanisms of a cloner: how instances are created, how fields are read and
  written, how closed packages of the JDK are opened.

## Functional requirements

Each feature has an identifier `F-<name>`. Tests and issues refer to it.

### Deep clone of a graph (F-deep-clone) { #F-deep-clone }

The cloner returns a clone of the graph of the given object.

Rules:

- The clone of an object has the class of the original.
- Every field of the clone holds the value of the field of the original: the same primitive value, or the clone of
  the referenced object, or the shared object.
- Every original is copied once. Two references to one original become two references to one clone.
- A reference cycle of the originals becomes the same cycle of the clones.
- The originals are not changed. Exception: the cloner calls `hashCode()` and `equals()` of keys and may initialize
  lazily computed state which these methods cache.
- A class needs nothing to be cloned: no interface, no annotation, no constructor without arguments, no accessors.
- Constructors, initializers and `readObject()` of a class copied by its fields are not run.
- The clone of `null` is `null`.
- Static fields are not copied.

Acceptance criteria:

- A graph of generated classes with random references, shared objects and cycles is cloned in every mode, and the
  clone has the same shape as the original (`RandomGraphTest` of every module).
- The same operations on a clone and on its original tell the same for the collections, maps and other types of the
  JDK and for records (the sweeps of the module `tests/sweeps`).
- A change of any object of the clone does not change the original, and the reverse.

### Types of the JDK (F-jdk-types) { #F-jdk-types }

The cloner knows the types of the JDK and treats each kind in the way which keeps it working. The lists of types are
on the page [JDK types](jdk-types.md).

Rules:

- Immutable values are shared: strings, boxed primitives, `BigDecimal`, `java.time` values, `UUID`, `URI`, enums and
  the like.
- Identities of the JVM are shared: classes, class loaders, reflection objects, method handles, `ThreadLocal` keys.
- Constants of classes are shared, also those of the JDK: sentinels and canonical instances which the JDK compares
  by identity. The object given to `clone()` is copied even if it is a constant, except those of the JDK.
- The array lists, linked lists, deques and hash tables of the JDK are rebuilt from the copies of their elements. A
  rebuilt hash table places its keys by their hash codes in the clone. A rebuilt collection has the modification
  counter of the original, so the views copied with it keep working.
- An iterator of a linked list, a deque or a hash table is refused as a live object is: it keeps a position in the
  structure of the original. An iterator of an array list is copied and works on the clone.
- A subclass of a hash table of the JDK is copied by its fields and rebuilt by its own `put()` when a key is not
  found in the clone.
- The other collections of the JDK are copied by their fields or by their own `clone()`, as the page names them.
- An immutable collection (`List.of()`, `Set.of()`, `Map.of()`) is created from the copies of its elements.
- A record is created by its canonical constructor from the copies of its components. The components are read from
  the fields of the record, not by its accessors. A record whose fields the cloner cannot access is read by its
  accessors.
- A capturing lambda is created again with the copies of the captured values. A lambda which captures nothing is
  shared.
- An array is copied with the copies of its elements. An empty array is shared.
- A live object makes cloning fail, see [F-errors](#F-errors).
- A `ReentrantLock` or a `ReentrantReadWriteLock` which no thread holds and no thread waits for is copied as a free
  lock; one which is held or waited for makes cloning fail. The other synchronizers of `java.util.concurrent` are
  copied in the state they are in.

Acceptance criteria:

- The clone of every collection of the JDK works as a collection after cloning: adding, removing, looking up and
  iterating give the results of the original (`JdkZooTest`, `ContainerCopyingTest`, `JdkSentinelsTest`).
- The behaviour is the same on every supported Java version, unless a type exists only from some version on.

### Configuration (F-configuration) { #F-configuration }

The application decides what the clone gets where the default is not what it needs, see
[Configuration](configuration.md).

Rules:

- An action is set for a type, for a field or for one object.
- A setting for an object wins over a setting for its type. A setting for a field wins over the type of its value.
- A setting for one type or field wins over a predicate, over an annotation and, for a field, over the shallow mode of
  its class. The action `DEFAULT` of one type, field or object is such a setting: it makes an exception from them.
- A type is named by its class, by its name or by a predicate. A field is named by its class and name or by a
  predicate.
- A field gets a value from a supplier instead of a copy.
- A predefined clone is given for an object: the cloner uses it instead of copying.
- A custom copier replaces the copier of a type. An object which implements `Copyable` copies itself.
- The annotations `@TypePolicy`, `@FieldPolicy` and `@TypeCopier` on a class or a field set the same in the code of
  the class.
- The constants of enums are shared as primitive values are. A setting of an enum or of its constant which says
  something else fails, policies, predicates and annotations of types have no effect on enums. The settings of fields
  apply to the fields which hold constants.
- A type in the shallow mode is copied with its fields referencing the original values.
- A type gets one setting: an action, a copier or the shallow mode. A second setting for the same type fails in the
  builder, whatever the order of the calls. The same holds for the settings of one object.
- A built cloner does not change when its builder is changed afterwards.

Acceptance criteria:

- Each setting of the builder has a test which shows its effect on a clone (`CopyPolicyTest`,
  `PredicateActionsTest`, `ReflectionClonerBuilderTest`, `ShallowCloneTest`, `FieldValuesTest`).
- A conflict of settings is reported by the call of the builder which makes it, with a message which names the
  type or the object (`SettingsPrecedenceTest`).
- The action `DEFAULT` of one type, field or object wins in each mode over what it is an exception from
  (`SettingsPrecedenceTest`, `RecordComponentsTest`).
- The constants of enums are the same in a field, an array, a collection and a record of the clone in each mode,
  whatever the settings of types and objects (`EnumSettingsTest`).

### Modes (F-modes) { #F-modes }

The application chooses how the graph is traversed, see [Modes](modes.md).

Rules:

- The sequential mode copies in one thread without recursion over the objects copied by their fields, rebuilt
  containers, records, immutable collections and capturing lambdas, nested in each other to any depth. It is the
  default. `Copyable` objects and single-phase copiers of the application are called nested, one level of the stack
  each, and below one nested deeper than 64 levels so are records with collections in their components.
- The recursive mode copies in one thread by recursion and names the whole path to an object in its errors.
- The parallel mode, experimental, copies by the thread which calls `clone()` and the threads of an executor.
  `clone()` returns when all of them are done.
- All modes give equal clones for the same graph and configuration, with two exceptions, see
  [Modes](modes.md#what-depends-on-the-mode): whether a cycle through objects created from values is cloned or refused,
  and whether a constant met before the first object of its class is shared or copied.
- The sequential mode traverses depth first or breadth first. The order does not change the result but for the same
  exceptions.

Acceptance criteria:

- The functional tests run in the three modes and compare the results.
- The sequential mode clones a linked list of one million nodes with the default stack of a thread.

### Errors (F-errors) { #F-errors }

The cloner tells what it cannot copy and why.

Rules:

- A graph which reaches a live object fails with `UncopyableObjectException`, unless the configuration decides what
  the clone gets for it. The message names the type and the object which references it.
- Every other failure of cloning is a `ClonerException`. Its message names the object or the field and a remedy.
- An exception thrown by a constructor of a record, by a copy constructor or by a custom copier is the cause of the
  `ClonerException`.
- A graph nested deeper than the stack of the thread allows fails with a `ClonerException` whose cause is the
  `StackOverflowError`.
- A failed `clone()` returns no partial clone. If a custom copier catches a failure which leaves a registered clone
  incomplete, `clone()` throws it at its end.
- A cloner is usable after a failed `clone()`.
- An interrupt of the thread which waits in the parallel mode makes `clone()` throw `ClonerException` and keeps the
  interrupt flag.
- A failure of a copier in the parallel mode is thrown by `clone()` as in the sequential mode, whichever thread has
  met it, and the tasks which have not started are not run.
- A reference cycle with an object copied by its fields, a mutable collection or an array is cloned, whatever records and
  immutable collections it has and in whatever order they are met. A cycle whose every object needs another one ready
  is reported.

Acceptance criteria:

- Each message of the page [Troubleshooting](troubleshooting.md) is produced by a test with the situation it
  describes.

### Toolsets (F-toolsets) { #F-toolsets }

The cloner works on every supported JVM without options, and the application replaces its mechanisms where the JVM
or the security rules of the application require it, see [Toolsets](toolsets.md).

Rules:

- The default toolset chooses the mechanisms which the running JVM allows.
- The default toolset clones graphs with private state of JDK classes without `--add-opens`.
- When the JVM denies a mechanism (`--sun-misc-unsafe-memory-access=deny`,
  `--illegal-final-field-mutation=deny`), the default toolset uses another one. If none is left for a field, cloning
  fails with a message which names the JVM options and the tools which help.
- A custom toolset lists the mechanisms in the order of preference. A mechanism which the JVM does not have fails
  the building of the toolset, not a later clone.
- The interfaces of the package `spi` let an application add its own allocators. Custom field
  adapters are deprecated.

Acceptance criteria:

- The tests run with each JVM option which denies a mechanism, alone and together, on the Java versions which have
  it (`JvmRestrictionsTest`, `RestrictedJvmTest`, `FinalFieldMutationTest`).
- The tests run without `--add-opens` (`NoOpeningTest`).

### Copy constructors (F-copy-constructors) { #F-copy-constructors }

The build tools add copy constructors to the classes of a project, so the cloner copies them without reflection,
without `Unsafe` and without the mutation of final fields, see [Build tools](build-tools.md).

Rules:

- The classes are listed by masks in a resource of the project or in the options of a tool.
- A class with a copy constructor gives the same clone as the class without it.
- Interfaces, enums, annotations and records are ignored: a record is created by its canonical constructor, also
  one to which older tools added a copy constructor. A listed class which cannot get a copy constructor is reported
  with the reason: its superclass has none and is not `Object`, or has one of the tools before 2.4.0, or the constructor would not fit a method. Classes which the cloner never copies, such as the singletons of Kotlin and Scala, are skipped.
- The serial form of a class does not change: its computed `serialVersionUID` is the same before and after.
- A class is enhanced once. A second run of a tool leaves it as it is.
- The annotation processor, the Maven plugin and the Gradle plugin give the same classes.
- A class to which another tool adds a field after the copy constructor, or whose field it renames, is copied by its
  fields. So is a class whose copy constructor has lost its annotation.
- The enhanced classes are compiled against and used without the cloner, unless they are cloned: the compiler gives no
  warning about them, and their constructors can be listed by reflection.
- A copy constructor is called only if the superclasses have the ones which it calls: a class and a superclass enhanced
  by the tools of 2.3.0 and of 2.4.0 are copied by their fields.
- A class whose copy constructor is written by build tools newer than the cloner, for a contract which the cloner does
  not know, is copied by its fields.
- The cloner of one version copies classes enhanced by the tools of an older version of the same major version.
- A class too large for a copy constructor (the code of a method is limited to 64 KB) is left as it is with a
  warning.

Acceptance criteria:

- The tests of the tools enhance sample classes by each tool and clone their instances
  (`CopyConstructorProcessorTest`, `EnhanceMojoTest`, `ClonerBuildPluginTest`, `MavenPluginTest`).
- Classes enhanced by the tools are compiled against with `-Xlint:all -Werror` and used without the cloner
  (`EnhancedLibraryTest`).
- The enhanced classes pass the verifier of the JVM.

### Agent (F-agent) { #F-agent }

The jar of the cloner is a Java agent, see [Agent](agent.md).

Rules:

- Started with the agent, the JVM lets the cloner open the packages of the JDK by instrumentation, also a copy of the
  cloner in the class loader of an application.
- The agent adds copy constructors to the listed classes when they are loaded, as the build tools do at build time.
- A class which the agent changed is redefined by a debugger without an error.

Acceptance criteria:

- The agent gives copy constructors to the classes to which the build tools give them (`LanguageAgentTest`).
- A cloner in a class loader which takes its own classes first clones JDK types on a JVM which denies `Unsafe` and is
  started with the agent (`ChildFirstLoaderTest`).

### Kotlin, Scala and Groovy (F-languages) { #F-languages }

The cloner copies objects of classes written in other JVM languages, see [Kotlin, Scala, Groovy](languages.md).

Rules:

- Singletons of a language are shared: Kotlin objects, Scala objects and case objects, Groovy meta classes.
- Data classes, case classes and Groovy classes are copied by their fields.
- The collections of Scala are copied by their fields. Kotlin and Groovy use the collections of the JDK.
- A Groovy closure is copied with its owner, delegate and captured variables.
- The build tools add copy constructors to the classes of these languages.

Acceptance criteria:

- The tests of the modules `tests/kotlin-*`, `tests/scala-*` and `tests/groovy-*` pass with each supported version
  of the language.

### Java modules (F-modules) { #F-modules }

The cloner works on the classpath and as the named module `io.github.sugarcubes.cloner`.

Rules:

- The module exports to all modules the packages `io.github.sugarcubes.cloner` and `io.github.sugarcubes.cloner.spi`
  only.
- The module requires only `java.base`. Every other module it uses is optional.
- The cloner and the build tools are modules of one module path.
- A class of a named module with a copy constructor added by the build tools or the agent is cloned by it: the cloner
  exports its internal package to the module of the class at run time.
- The agent starts when the cloner is a module of the application: the module exports the package of the agent to
  `java.instrument` only.
- With the cloner on the module path the classes of the classpath and of the packages opened to the cloner get
  generated copiers, also the classes of a module which does not require the cloner.

Acceptance criteria:

- The tests of the module `tests/module-path` clone on the module path.
- `jar --validate` accepts the jar.

## Non-functional requirements

### Compatibility

- NFR-1. The cloner runs on Java 8 and every later version up to the early access build of the next one, on HotSpot
  and on OpenJ9. Verified by the test jobs of each version, see [Java versions](java-versions.md#tested-versions).
- NFR-2. A release does not break the binary or the source compatibility of the exported packages within a major
  version. Verified by the API check of the build against the last release.
- NFR-3. A patch release does not change the clone of a graph which was cloned correctly. A minor release may change
  what is shared or refused for the types the cloner handles by default, and its changelog says so.
- NFR-4. The cloner has no mandatory dependency. Verified by its POM.

### Performance

- NFR-5. Copying takes time linear in the number of objects, fields and elements of the graph.
- NFR-6. The benchmark graphs of the project are cloned in the times published on the page
  [Performance](performance.md). A change of the code run for every object is measured by these benchmarks before
  and after, and the result is in its commit.
- NFR-7. A class copied by its fields gets a generated copier when the JVM allows one, so the fields are read and
  written without reflection.
- NFR-8. A cloner keeps nothing of a graph after `clone()` returns. What it caches belongs to classes, not to
  objects.

### Concurrency

- NFR-9. A built cloner is used by any number of threads at once without synchronization by the caller.
- NFR-10. The clones of the parallel mode equal the clones of the sequential mode.

### Security

- NFR-11. Cloning runs the code of the copied classes only where a rule of this page says so: `hashCode()` and
  `equals()` of keys, `clear()`, `put()` and `add()` of a subclass of a hash table which it rebuilds, canonical
  constructors of records and of capturing lambdas, accessors of records whose fields it cannot read, copy
  constructors, `clone()` of the JDK classes copied by it, and the copiers of the configuration.
- NFR-12. The cloner opens packages of the JDK to itself only. See the
  [security policy](https://github.com/sugar-cubes/sugar-cubes-cloner/blob/main/SECURITY.md).

### Diagnostics

- NFR-13. A message of an exception names the type and, where there is one, the field or the holder of the object,
  and tells a remedy.
- NFR-14. The cloner writes nothing to the standard streams. The agent reports the classes it cannot enhance to
  `java.util.logging`, on JDK 9+ through `System.Logger`. The JVM itself prints its warnings about `Unsafe` and native access once.

## Constraints and assumptions

Constraints:

- C-1. The base of the jar is Java 8 bytecode. Code for later versions lives in the versions of a multi-release jar.
- C-2. The JDK restricts the mechanisms of deep cloning release by release: strong encapsulation, the memory access
  of `Unsafe`, `ReflectionFactory`, the mutation of final fields. The cloner must work with each restriction turned
  on, see [Java versions](java-versions.md).
- C-3. The code of a method is at most 64 KB. A generated copier and a copy constructor of a class must fit, or the
  class is copied by its fields.
- C-4. The build tools run inside javac 8 and later, Maven and Gradle of the versions named on the page
  [Build tools](build-tools.md).

Assumptions:

- A-1. No other thread changes the graph while it is cloned. The cloner does not lock the originals.
- A-2. `hashCode()` and `equals()` of the keys of hash containers are consistent and do not fail on a key whose
  fields are copied.
- A-3. The canonical constructor of a record accepts the copies of the values which the original holds and keeps
  them: it changes no value and has no effects, see [Records](jdk-types.md#records).
- A-4. The state of an object is in its fields. State kept elsewhere is named by the application in the
  configuration.

## Known deviations

None known. A deviation found later is listed here with its issue until it is fixed.
