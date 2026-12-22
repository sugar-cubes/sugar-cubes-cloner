<h1>
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="docs/src/resources/assets/wordmark-dark.svg">
    <img src="docs/src/resources/assets/wordmark.svg" alt="sugar-cubes-cloner" height="100">
  </picture>
</h1>

[![build](https://github.com/sugar-cubes/sugar-cubes-cloner/actions/workflows/build.yml/badge.svg)](https://github.com/sugar-cubes/sugar-cubes-cloner/actions/workflows/build.yml)
[![maven central](https://img.shields.io/maven-central/v/io.github.sugar-cubes/sugar-cubes-cloner)](https://central.sonatype.com/artifact/io.github.sugar-cubes/sugar-cubes-cloner)
[![license](https://img.shields.io/github/license/sugar-cubes/sugar-cubes-cloner)](LICENSE.txt)

Deep cloning of any Java objects: object graphs with shared references and cycles, JDK collections, records, your own
classes without any code in them. Fast, configurable, thread safe, Java 8 to 28.

```java
Order clone = Cloners.clone(order);
```

```java
Cloner cloner = Cloners.builder()
    .typeAction(Predicates.subclass(Connection.class), CopyAction.ORIGINAL)
    .fieldAction(Order.class, "cachedTotal", CopyAction.CLEAR)
    .build();

Order clone = cloner.clone(order);
```

## Installation

Maven:

```xml
<dependency>
    <groupId>io.github.sugar-cubes</groupId>
    <artifactId>sugar-cubes-cloner</artifactId>
    <version>2.3.0</version>
</dependency>
```

Gradle:

```kotlin
implementation("io.github.sugar-cubes:sugar-cubes-cloner:2.3.0")
```

## Documentation

### Site

- [Guide and API reference](https://sugar-cubes.github.io/sugar-cubes-cloner/): the latest release
- [Guide and API reference of the development version](https://sugar-cubes.github.io/sugar-cubes-cloner/dev/): the
  `main` branch, with the changes not released yet

### Where to start

- [When to use](https://sugar-cubes.github.io/sugar-cubes-cloner/when-to-use/): good fits, cases for other tools
  (immutable data, copy constructors, serialization, DTOs), use in production
- [Examples](examples/README.md): undo, a new entity from a template, a new JPA entity from a loaded one, objects
  holding services, defensive copies, records with mutable components, data classes of Kotlin, each with a test
- [Migrating from cloning](https://sugar-cubes.github.io/sugar-cubes-cloner/migration/): every method of
  `com.rits.cloning.Cloner` and its equivalent
- [llms.txt](https://sugar-cubes.github.io/sugar-cubes-cloner/llms.txt): a summary for AI coding agents,
  [llms-full.txt](https://sugar-cubes.github.io/sugar-cubes-cloner/llms-full.txt): the whole guide in one file

### Project

- [Changelog](CHANGELOG.md)
- [Contributing](CONTRIBUTING.md)
- [Build tools](sugar-cubes-cloner-tools/README.md): copy constructors by an annotation processor, a Maven or a Gradle
  plugin, or by the agent of the cloner when classes are loaded

## How it is built

Version 1 was written by hand in 2022-2023. Version 2 is written mostly by coding agents (Claude Code with Claude
Opus) under my direction: I set the tasks, prepare the context, define the checks, and review the result. The checks
are part of the build: tests, Checkstyle, PMD and Error Prone, API compatibility checks, and CI on JDK 11, 21 and 25,
HotSpot and OpenJ9. How I work this way: [Building with coding agents](https://mbutov.github.io/agents/).

## License

[Apache License 2.0](LICENSE.txt)
