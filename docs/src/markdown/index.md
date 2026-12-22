---
title: "Deep cloning of Java objects"
description: "Java library for deep cloning: object graphs with shared references and cycles, records, JDK collections, your classes without any code in them. Java 8 to 28."
---

# ![sugar-cubes-cloner](assets/wordmark.svg#only-light){ height="100" } ![sugar-cubes-cloner](assets/wordmark-dark.svg#only-dark){ height="100" }

Deep cloning of any Java objects: object graphs with shared references and cycles, JDK collections, records, your
own classes without any code in them.

```java
Order clone = Cloners.clone(order);
```

- **Fast.** Copiers are generated at runtime for your classes; copy constructors can be added at build time.
- **Configurable.** Choose per type, field or object whether a value is cloned, shared or replaced with `null`; plug
  your own copiers.
- **Safe by default.** Threads, open files, sockets and the like are not copied silently: the cloner asks you what the
  clone gets.
- **No recursion.** The default mode copies in one thread without recursion: a linked list of millions of nodes is
  fine. The parallel mode is experimental.
- **Java 8 to 28.** One multi-release jar, the module `io.github.sugarcubes.cloner`, tested on HotSpot and OpenJ9,
  see [Java versions](java-versions.md).

## What it solves

A deep copy is needed whenever code must change an object graph without touching the original, or must keep the
original safe from code it does not control:

- **Snapshots and undo.** Keep the state before a change, return to it if the change fails.
- **Editing a copy.** A form, a draft or a wizard works with a copy; the original changes only when it is saved.
- **Defensive copies.** A cache or a service hands out copies, so callers cannot corrupt the shared state.
- **Isolation between threads.** Every thread or task gets its own instance of a mutable graph.
- **A new entity from a template.** Copy an order with a new id, version and creation time, see
  [Values of fields](configuration.md#values-of-fields).
- **Test data.** One reference object, a modified copy in every test.
- **Branching state.** Simulations, games and solvers try variants on copies of the state.

The usual ways to copy fail on real graphs: `clone()` needs code in every class, serialization needs `Serializable`
everywhere, JSON loses types and cycles, copy constructors written by hand forget new fields, and libraries copying
fields by reflection hit the restrictions of new JDKs. See [Alternatives](alternatives.md) for the comparison, and
[When to use](when-to-use.md) for what the cloner is not for and how to use it in production.

## Installation

=== "Maven"

    ```xml
    <dependency>
        <groupId>io.github.sugar-cubes</groupId>
        <artifactId>sugar-cubes-cloner</artifactId>
        <version>${cloner.version}</version>
    </dependency>
    ```

=== "Gradle"

    ```kotlin
    implementation("io.github.sugar-cubes:sugar-cubes-cloner:${cloner.version}")
    ```

The library has no required dependencies, see [Dependencies](dependencies.md) for the optional ones.

## How it is built

Version 1 was written by hand in 2022-2023. Version 2 is written mostly by coding agents (Claude Code with Claude
Opus) under my direction: I set the tasks, prepare the context, define the checks, and review the result. The checks
are part of the build: tests, Checkstyle, PMD and Error Prone, API compatibility checks, and CI on JDK 11, 21 and 25,
HotSpot and OpenJ9. How I work this way: [Building with coding agents](https://mbutov.github.io/agents/).

## Where next

- [When to use](when-to-use.md): good fits, cases for other tools, use in production.
- [Getting started](getting-started.md): the first clone, cloners, errors.
- [Dependencies](dependencies.md): optional libraries, JDK modules, jlink and the module path.
- [Alternatives](alternatives.md): other ways to copy objects, when no cloner is needed.
- [Configuration](configuration.md): copy actions, policies, annotations, custom copiers.
- [Modes](modes.md): sequential, recursive and parallel cloning.
- [JDK types](jdk-types.md): what happens to strings, collections, records, threads.
- [Toolsets](toolsets.md): how objects are created and fields accessed, JVM options.
- [Java versions](java-versions.md): restrictions of every JDK, warnings, JVM options.
- [Performance](performance.md): generated copiers and copy constructors.
- [Build tools](build-tools.md): copy constructors by an annotation processor, a Maven or a Gradle plugin.
- [Agent](agent.md): copy constructors when classes are loaded, module opening.
- [Kotlin, Scala, Groovy](languages.md): objects, lambdas, coroutines, futures, meta classes.
- [Troubleshooting](troubleshooting.md): common exceptions and warnings.
- [Requirements](requirements.md): what the cloner must do, by feature, and how it is verified.
- [Architecture](architecture.md): modules, copy contexts, copiers, toolsets, the decisions behind them.
- [API reference](api/): the Javadoc.
- [llms.txt](llms.txt): a summary of the library for AI coding agents.
