---
title: "Dependencies of the Java deep cloner"
description: "The deep cloner needs nothing but the JDK: optional libraries and JDK modules which enable faster mechanisms, and what happens without them."
---

# Dependencies

The cloner needs nothing but the JDK: its POM has no dependencies. Optional libraries and JDK modules switch on
faster or wider mechanisms; without them the cloner falls back to others and still clones.

## Libraries

| Library                                                 | Needed for                                                                                          | Without it                                                                         |
|---------------------------------------------------------|-----------------------------------------------------------------------------------------------------|------------------------------------------------------------------------------------|
| `org.ow2.asm:asm:${versions.asm}`                       | [generated copiers](performance.md#generated-copiers) and the copy constructors of the [agent](agent.md) on JDK 8 to 23 | JDK 24+ uses its ClassFile API; older JDKs copy classes by their fields, slower, and the agent adds no copy constructors |
| `io.github.toolfactory:narcissus:${versions.narcissus}` | [Narcissus](https://github.com/toolfactory/narcissus): `Toolsets.narcissus()`, opening the packages of the JDK without the agent and without `Unsafe` | the default toolset opens the packages by the agent or `Unsafe`, see [Toolsets](toolsets.md#closed-packages-of-the-jdk) |

=== "Maven"

    ```xml
    <dependency>
        <groupId>org.ow2.asm</groupId>
        <artifactId>asm</artifactId>
        <version>${versions.asm}</version>
    </dependency>
    <dependency>
        <groupId>io.github.toolfactory</groupId>
        <artifactId>narcissus</artifactId>
        <version>${versions.narcissus}</version>
    </dependency>
    ```

=== "Gradle"

    ```kotlin
    runtimeOnly("org.ow2.asm:asm:${versions.asm}")
    runtimeOnly("io.github.toolfactory:narcissus:${versions.narcissus}")
    ```

ASM 9.0 or newer is used by the agent if it is on the classpath of the cloner or of the class loader of the enhanced classes. Since
JDK 24 Narcissus needs `--enable-native-access=ALL-UNNAMED`, otherwise the JVM warns that it loads a native library.

## Build tools

`io.github.sugar-cubes:sugar-cubes-cloner-tools` (the annotation processor, the Maven plugin and the Gradle plugin)
brings ASM itself, nothing else is needed in the build. The project depends on the cloner, as for cloning anyway: the
copy constructors call it. Groovy reads the copy constructors of Java superclasses at compilation, so a project with
Groovy needs the cloner on the compile classpath (`implementation`, not `runtimeOnly`). See
[Build tools](build-tools.md).

## Agent

The jar of the cloner is the agent, nothing else is needed:
`-javaagent:/path/to/sugar-cubes-cloner-${cloner.version}.jar`. On JDK 8 to 23 it adds copy constructors only with
ASM, see above. See [Agent](agent.md).

## JDK modules

The cloner uses these modules of the JDK if they are present (`requires static` in its module descriptor):

| Module             | Gives                                                  | Without it                                                                     |
|--------------------|--------------------------------------------------------|--------------------------------------------------------------------------------|
| `jdk.unsupported`  | `sun.misc.Unsafe` and `sun.reflect.ReflectionFactory`  | objects are created only by their constructors without arguments, fields are reached by reflection only in packages open to the cloner, the packages of the JDK are opened only by the agent or Narcissus |
| `java.instrument`  | the agent                                              | no agent                                                                       |

Every JDK has them. An application on the classpath gets them without any options; in a runtime image built by
jlink list them to jlink: `--add-modules jdk.unsupported`. An application on the module path resolves only the
modules it requires, also in an image: `requires static` of the cloner adds neither `jdk.unsupported` nor ASM or
Narcissus. Require them in your module descriptor:

```java
module com.acme.app {
    requires io.github.sugarcubes.cloner;
    // Unsafe and ReflectionFactory: classes without a constructor without arguments, closed packages
    requires jdk.unsupported;
    // generated copiers on JDK 8 to 23, ASM on the module path
    requires org.objectweb.asm;
}
```

or start the JVM with `--add-modules jdk.unsupported,org.objectweb.asm`. ASM on the classpath of a modular
application, e.g. a transitive dependency which is not a module of the application, works too: the cloner reads it
there. jlink adds the required modules to the image
by itself. A module which only `--add-modules` of jlink gives a modular application is in the image but not resolved,
unless the launcher of the image adds it too: `--add-options=" --add-modules=jdk.unsupported"` (the space keeps jlink
from reading the value as its own option). `-javaagent` adds `java.instrument` by itself.

Without `jdk.unsupported` the default toolset is
`Toolset[moduleOpening=NONE, allocation=[], constructorFallback=constructors, fieldAccess=[REFLECTION]]`, and a class
without a constructor without arguments fails with `No instance allocator supports ...`.
