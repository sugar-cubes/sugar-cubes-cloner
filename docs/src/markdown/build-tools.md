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

List the classes of the data model, not the whole application. A framework which counts the constructors of a class sees
one more: Spring uses the only constructor of a bean without `@Autowired`, a listed bean has two and fails with "No
default constructor found". Exclude such classes by `!`, or put `@Autowired` on the constructor.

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
enhanced by the tools of 2.4.0 or newer need the cloner 2.4.0 or newer to be cloned by their copy constructors. An older
cloner does not find the constructors and copies the classes by their fields, so the tools check the cloner of the
compilation and fail the build if it is too old. A cloner older than the tools copies the classes whose copy constructors
it cannot run by their fields. A newer cloner copies classes enhanced by older tools.

The tools of 2.4.0 write copy constructors of another form than the tools of 2.3.0, and the two do not call each other.
A class gets no copy constructor, with a warning, if its superclass, e.g. of a library, was enhanced by the tools of
2.3.0. If such classes meet at run time, the cloner 2.4.0 copies them by their fields. The cloner 2.3.0 fails with
`NoSuchMethodError` on a class enhanced by the tools of 2.3.0 whose superclass is enhanced by those of 2.4.0: update
the cloner.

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
  Put it before other processors. Javac does not ask the processors after one which claims all annotations of the
  sources: the processor works after Lombok, but another one may keep it from being started at all, so classes get no
  copy constructors, without a message. The plugins do not depend on the order.
* Maven plugin: goals `enhance` (`process-classes`) and `enhance-test` (`process-test-classes`), works with any
  compiler; `-Dsugarcubes.cloner.skip=true` (or `<skip>true</skip>`) skips them. Maven 3.0 and newer, tested with
  Maven ${versions.maven.oldest}, ${versions.maven.latest} and ${versions.maven.next}.
* Gradle plugin `io.github.sugar-cubes.cloner`: enhances the classes of every source set after `compileJava`,
  `compileKotlin`, `compileScala` and `compileGroovy` and passes the masks to the processor if it is on the processor
  path of `compileJava`. Gradle 4.9 and newer, tested with Gradle ${versions.gradle.api}, ${versions.gradle.kotlin1},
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

`C($CopyConstructor marker, C original, Object context)`, synthetic, private in final classes and protected in
the others (a serializable class without `serialVersionUID` gets the value computed for the original class, so the
serial form does not change). The cloner uses it when the field policy copies all fields of the class by default;
`Cloners.builder().copyConstructors(false)` disables it.

The marker is an annotation which the tools add to every package with enhanced classes. It makes the parameters of the
constructor unlike those of any other one, and it tells the cloner whether it can use the constructor:

```java
@$CopyConstructor(
    contract = 2,
    cloner = CopyConstructors.class,
    superMarker = void.class,
    fields = {"id", "name", "lines"})
```

- `contract` is the version of the contract between the constructor and the cloner. It grows when the generated code
  calls a method which older cloners lack. A cloner since 2.4.0 which meets a greater number than it knows copies the
  class by its fields.
- `cloner` is the class of the cloner whose methods the constructor calls, as the class loader of the class finds it.
  The cloner copies the class by its fields if it is the class of another copy of the cloner, or if there is none: the
  class comes from a class loader above the one of the application, e.g. the shared one of a servlet container, or
  the cloner is a part of a library and its package was renamed (shaded).
- `superMarker` is the marker of the copy constructor of the superclass, which the constructor calls, or `void` if the
  superclass is `Object`. The superclass may have another one at run time: its library was built again without the
  tools, by the tools before 2.4.0 or by the Gradle plugin instead of the Maven one, which names some markers in another
  way (see below), or another class loader has loaded it with a marker of its own. Then the cloner copies the class by
  its fields.
- `fields` are the names of the fields which the constructor copies. If the class declares others at run time, because
  another tool or agent has added a field or an obfuscator has renamed one, the cloner copies the class by its fields.
  Run such tools before the copy constructors are added.

If an obfuscator removes the annotation or renames its type, the class is copied by its fields too.

The marker `$CopyConstructor.class` is a small synthetic class, which is not public. It goes into the jar with the other
classes of the package. The Gradle plugin names the marker of classes in another language than Java after the
language, e.g. `$CopyConstructorKotlin`: Gradle keeps the classes of the languages in different directories and refuses
to pack two files of one name into a jar. A marker may stay in the directory of the classes after the last enhanced
class of its package is deleted, until the next clean build; it does no harm.

The signature of the constructor refers to no class of the cloner. A project which uses the enhanced classes of a
library and does not clone them needs no cloner, the annotation may name an absent class: `javac` gives no warning about
them with `-Xlint:all`, and libraries can list the constructors of a class by reflection. The list has the copy
constructor too, which matters to frameworks which expect a single constructor, see [Which classes](#which-classes).

The agent cannot add a class to a package, its constructors have the marker of the cloner,
`io.github.sugarcubes.cloner.generation.CopyConstructor`. The constructors of the tools before 2.4.0,
`C(CopyConstructors marker, C original, CopyContext context)`, have no annotation, the cloner uses them as it always
did.

A field whose value is not created yet when the constructor runs is written later by the toolset of the cloner, as a
field of a class without a copy constructor: a reference back in a cycle, and the field of a chain of more than 64
objects created by copy constructors nested in each other, whose deeper objects are created later so as not to
overflow the stack. A final field written so needs `Unsafe` or the permission of the JVM to write final fields by
reflection, see [Java versions](java-versions.md) ([#99](https://github.com/sugar-cubes/sugar-cubes-cloner/issues/99)).
