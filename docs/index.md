# ![Sugar Cubes Cloner](assets/wordmark.svg#only-light){ height="100" } ![Sugar Cubes Cloner](assets/wordmark-dark.svg#only-dark){ height="100" }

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
- **Sequential or parallel.** One thread without recursion, or a thread pool for large graphs.
- **Java 8 to 28.** One multi-release jar, the module `io.github.sugarcubes.cloner`, tested on HotSpot and OpenJ9,
  see [Java versions](java-versions.md).

## Installation

=== "Maven"

    ```xml
    <dependency>
        <groupId>io.github.sugar-cubes</groupId>
        <artifactId>sugar-cubes-cloner</artifactId>
        <version>2.2.0</version>
    </dependency>
    ```

=== "Gradle"

    ```kotlin
    implementation("io.github.sugar-cubes:sugar-cubes-cloner:2.2.0")
    ```

The library has no required dependencies.

## Where next

- [Getting started](getting-started.md): the first clone, cloners, errors.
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
- [API reference](api/): the Javadoc.
- [llms.txt](llms.txt): a summary of the library for AI coding agents.
