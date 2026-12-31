---
title: "Java agent adding copy constructors"
description: "Start the deep cloner as a Java agent: copy constructors added when classes are loaded, JDK packages opened without command line options."
---

# Agent

The jar of the cloner is also a Java agent. Started with the JVM, it adds [copy constructors](build-tools.md) to the
listed classes when they are loaded, without a change of the build, and opens the packages of the JDK to the cloner:

```
java -javaagent:/path/to/sugar-cubes-cloner.jar -jar app.jar
```

The arguments of the agent are not used yet. The agent also starts when the cloner is a module of the application
(`--module-path`), and adds copy constructors to the classes of named modules.

## Copy constructors at load time

The classes get the same copy constructors as from the [build tools](build-tools.md): the cloner creates their clones
by `new` and writes final fields directly, without `Unsafe` and without reflection, which future JDKs restrict, see
[Java versions](java-versions.md#future-jdks).

- **Which classes.** The masks are read from the resources `META-INF/sugar-cubes-cloner/copy-constructors`, in the
  [format of the build tools](build-tools.md#which-classes), those which the class loader defining the class sees: a
  project lists its classes in its resources, a library in its jar. Classes enhanced at build time are left as they
  are.
- **Bytecode engine.** The class files are changed by the ClassFile API of the JVM on JDK 24+, by ASM on older JDKs:
  `org.ow2.asm:asm` 9.0 or newer must be on the classpath of the cloner or of the class loader of the class; an older one,
  e.g. of another library, is not used. Without an engine the classes stay as they are, and the agent warns once for a
  class loader.
- **Started with the JVM only.** Only the classes loaded after the agent started get copy constructors: the JVM does
  not let an agent add constructors to loaded classes, so the agent loaded into a running JVM by the Attach API adds
  none.
- **Redefinition.** A class which has got the copy constructor gets it again when it is redefined, e.g. by HotSwap
  of a debugger, which may not add or remove members: the class gets the static fields which the loaded class has,
  so a class enhanced at build time by older tools is redefined too.
- **Class loaders.** The class loader of a class must see the cloner, which the constructor calls. The superclass of a
  class is looked up by parent-first delegation: with a class loader which loads its own classes first, list the
  classes of a hierarchy in the resources of one loader.
- **Named modules.** The module of a class need not require the cloner, which the copy constructor calls: the cloner
  makes the module read it by the agent before it calls the constructor.
- **Kotlin, Scala, Groovy.** Their classes get copy constructors too, except the classes which the cloner never copies,
  see [Kotlin, Scala, Groovy](languages.md#build-tools).

Problems are logged by `java.util.logging`, the logger `io.github.sugarcubes.cloner.agent.CopyConstructorTransformer`,
see [Troubleshooting](troubleshooting.md). On JDK 9+ the agent logs by `System.Logger`: it is `java.util.logging`
unless the application has another logger finder, and the standard error stream in a runtime without the module
`java.logging`, which the cloner does not require.

## Class data sharing archives

On JDK 17 to 23 the JVM crashes with `SIGSEGV` when it is started with an archive of application classes
(`-XX:SharedArchiveFile`, AppCDS) which holds classes of the cloner and with any Java agent, this one or another. It is
an error of the JVM, the cloner cannot avoid it. JDK 25 has no such error: with an archive written without the agent it
logs errors and goes on.

Before JDK 25 start the JVM with either the archive or an agent. When the archive is set by a script or an image
which you do not control, turn the archives off by `-Xshare:off`:

```
java -Xshare:off -javaagent:/path/to/sugar-cubes-cloner.jar -jar app.jar
```

The default archive of the JDK, which the JVM uses without options, works with agents.

## Module opening

The agent gives the cloner `java.lang.instrument.Instrumentation`, which opens the packages of the JDK whose private
fields the cloner copies, without `--add-opens`. The default toolset prefers it to the other ways, see
[Toolsets](toolsets.md#closed-packages-of-the-jdk). For module opening alone the agent may also be loaded into a running
JVM by the Attach API, before the first use of the default toolset, which is chosen once.

The cloner may be loaded by another class loader than the agent, e.g. from `WEB-INF/lib` of a web application whose
class loader takes its own classes first, as in Tomcat. Such a copy of the cloner, since 2.4.0, takes the
instrumentation from the agent of the system class loader, which may be of another version, 2.3.0 too. It cannot if the
agent is a named module of the server (`--module-path`): leave the jar on the classpath or in `-javaagent` alone.
The classes of such an application get no copy constructors from the agent, which calls its own copy of the cloner: add
them by the [build tools](build-tools.md). A class whose class loader does not see the cloner of the application, e.g.
of a jar shared by the applications of the server, is copied by its fields also if it has a copy constructor.
