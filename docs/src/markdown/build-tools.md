---
title: "Copy constructors by Maven and Gradle plugins"
description: "Add copy constructors to Java classes at build time by an annotation processor, a Maven plugin or a Gradle plugin for faster deep cloning."
---

# Build tools

Add copy constructors to your classes at build time: the cloner creates clones by `new`, writes final fields
directly, needs neither `ReflectionFactory` nor `Unsafe` for them. Classes without copy constructors are cloned as
usual, so the tools are optional. The [agent](agent.md) adds the same constructors when classes are loaded, without a
change of the build.

## Which classes

List them by masks in `src/main/resources/META-INF/sugar-cubes-cloner/copy-constructors` (and
`src/test/resources/...` for test classes), one mask per line, `#` starts a comment:

```
com.acme.model.**
!com.acme.model.cache.**
```

`?` is any character but a dot, `*` any characters within a package, `**` any characters including subpackages,
`!` excludes. Interfaces, enums, annotations and records are ignored: the cloner creates a record by its canonical
constructor, whose checks run for the clone too. A listed class gets a copy constructor only if:

- its superclass is `Object` or a class with a copy constructor;
- its field `serialVersionUID`, if any, is `static final long`, when the class is serializable and not final:
  serialization ignores any other field of that name, and the copy constructor would change the computed serial
  version (see [the copy constructor](#the-copy-constructor));
- the copy constructor fits the limit of 64 KB of the code of a method, which a class of thousands of fields exceeds.

Other listed classes are reported. The annotation processor does not see local and anonymous classes: they get no copy
constructor and no report from it, the plugins do add the constructors to them.

Kotlin, Scala and Groovy classes get copy constructors from the Maven and Gradle plugins, see
[Kotlin, Scala, Groovy](languages.md#build-tools). Classes which the
cloner never copies (Kotlin and Scala singletons, Kotlin file facades, coroutine jobs, Scala futures, Groovy meta
classes) are skipped.

The tools change class files by the ClassFile API of the JVM on JDK 24+, if the cloner is on the classpath of the
compilation, as it is in a project with copy constructors; otherwise by ASM, which reads class files up to Java 28,
also the classes of a Java version newer than the JVM of the build (a toolchain). A class of a Java version which
neither reads is left as it is with a warning, the cloner copies it as usual; a newer version of the tools reads it.
The plugins read only the files which match the masks; a listed file which is not a class file, or a broken one, is
left with a warning.

Use the build tools and the cloner of one version. A class with a copy constructor calls the cloner: classes
enhanced by the tools of a version need the cloner of that version or a newer one, an older cloner fails with
`NoSuchMethodError` at the first clone. The tools check the cloner of the compilation and fail the build if it is
older. A library published with enhanced classes requires that cloner of its users too; the reverse is fine, a
newer cloner copies classes enhanced by older tools.

## Three ways, use one or combine

The jar `io.github.sugar-cubes:sugar-cubes-cloner-tools` contains an annotation processor, a Maven plugin and a Gradle
plugin. Enhancing is idempotent: combined with the processor, a plugin finds the classes already enhanced.

* Annotation processor: no build plugin, works in IDE builds (javac only, not Eclipse). Reports problems at the
  sources. Options: `-Asugarcubes.cloner.targets=masks` (separated by commas, semicolons or spaces),
  `-Asugarcubes.cloner.targetsFile=paths`, `-Asugarcubes.cloner.enhance=false` (only check); an invalid mask and a
  masks file of the option which cannot be read are errors of the compilation. Without options it reads the masks
  from the class output, where Maven copies resources before compilation. Superclasses are found on the classpath
  and on the module path. Put the jar on the processor path (`-processorpath`, `annotationProcessor`), not on
  `--processor-module-path`: it is not a module.
* Maven plugin: goals `enhance` (`process-classes`) and `enhance-test` (`process-test-classes`), works with any
  compiler; `-Dsugarcubes.cloner.skip=true` (or `<skip>true</skip>`) skips them. Maven 3.0 and newer, tested with
  Maven ${versions.maven.oldest}, ${versions.maven.latest} and ${versions.maven.next}.
* Gradle plugin `io.github.sugar-cubes.cloner`: enhances the classes of every source set after `compileJava`,
  `compileKotlin`, `compileScala` and `compileGroovy` and passes the masks to the processor if it is on the processor
  path. Gradle 4.9 and newer, tested with Gradle ${versions.gradle.api}, ${versions.gradle.kotlin1},
  ${versions.gradle.scala.groovy} and ${gradle.version}.

The tools run on JDK 8 and newer and do not depend on the cloner: the plugins bring only the tools and ASM into the
build. The code which adds the constructors is the one of the cloner, the tools contain a copy of it; on JDK 24+ they
take the engine on the ClassFile API from the cloner of the project. The compiled classes refer to the cloner, which
the project depends on anyway.

A named module of such classes need not require the cloner: before it calls a copy constructor, the cloner makes the
module read it by the [agent](agent.md), if the JVM is started with it, otherwise by the trusted lookup, read by
`Unsafe` if the toolset uses it or by reflection if `java.base/java.lang.invoke` is opened to the cloner. When neither
is available, e.g. with `--sun-misc-unsafe-memory-access=deny` and no agent, the cloner copies the fields of such
classes as if they had no copy constructors. `requires static io.github.sugarcubes.cloner` in the descriptor of the
module or `--add-reads <module>=io.github.sugarcubes.cloner` lets the cloner call them in any case.

### Maven

```xml
<plugin>
  <groupId>io.github.sugar-cubes</groupId>
  <artifactId>sugar-cubes-cloner-tools</artifactId>
  <version>${cloner.version}</version>
  <executions>
    <execution>
      <goals>
        <goal>enhance</goal>
      </goals>
    </execution>
  </executions>
</plugin>
```

Processor:

```xml
<plugin>
  <artifactId>maven-compiler-plugin</artifactId>
  <configuration>
    <annotationProcessorPaths>
      <path>
        <groupId>io.github.sugar-cubes</groupId>
        <artifactId>sugar-cubes-cloner-tools</artifactId>
        <version>${cloner.version}</version>
      </path>
    </annotationProcessorPaths>
  </configuration>
</plugin>
```

### Gradle

The plugin is published to Maven Central with its marker, add `mavenCentral()` to the plugin repositories:

```kotlin
// settings.gradle.kts
pluginManagement {
    repositories {
        mavenCentral()
        gradlePluginPortal()
    }
}
```

```kotlin
// build.gradle.kts
plugins {
    java
    id("io.github.sugar-cubes.cloner") version "${cloner.version}"
}

dependencies {
    implementation("io.github.sugar-cubes:sugar-cubes-cloner:${cloner.version}")
    // optional: enhancing at compilation, also in IntelliJ IDEA builds
    annotationProcessor("io.github.sugar-cubes:sugar-cubes-cloner-tools:${cloner.version}")
}
```

## The copy constructor

`C(CopyConstructors marker, C original, CopyContext context)`, synthetic, private in final classes and protected in
the others (a serializable class without `serialVersionUID` gets the value computed for the original class, so the
serial form does not change). The class also gets `private static final int $copiedFields`, the number of the fields
which the constructor copies: if another tool or agent adds fields to the class afterwards, the cloner copies it by
its fields instead. Run such tools, and obfuscators, before the copy constructors are added. The cloner uses it when the field policy copies all fields of the class by default;
`Cloners.builder().copyConstructors(false)` disables it.

A field whose value is not created yet when the constructor runs is written later by the toolset of the cloner, as a
field of a class without a copy constructor: a reference back in a cycle, and the field of a chain of more than 64
objects created by copy constructors nested in each other, whose deeper objects are created later so as not to
overflow the stack. A final field written so needs `Unsafe` or the permission of the JVM to write final fields by
reflection, see [Java versions](java-versions.md) ([#99](https://github.com/sugar-cubes/sugar-cubes-cloner/issues/99)).
