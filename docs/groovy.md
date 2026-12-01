# Groovy

The cloner is a Java library and works with Groovy classes as they are:

```groovy
def clone = Cloners.clone(order)
```

Tested with Groovy 3.0, 4.0, 5.1 and 6.0 on JDK 8 to 25 and OpenJ9 (Groovy 5 needs JDK 11, Groovy 6 JDK 17).

## Groovy classes

- Dynamic and `@CompileStatic` classes, `@Immutable` classes and classes with traits are copied by their fields. No
  constructors run.
- `GString`, ranges, lists and maps (collections of the JDK) and `Expando` are copied as any other objects.
- A closure is copied with its owner, delegate and captured variables: a closure held by a copied object works with
  the copy of the object.

## Meta classes

Every Groovy object has the field `metaClass`, set by the first dynamic call. A meta class describes the class and holds
caches of the Groovy runtime, so the clone references the same meta class as the original. A meta class changed for
one object (`order.metaClass.total = { -> 0 }`) is shared by its clone too.

The cloner recognizes a meta class by the interface `groovy.lang.MetaClass`, without a dependency on Groovy.

## Build tools

The Maven and Gradle plugins add copy constructors to Groovy classes too:

- Maven: GMavenPlus compiles to `target/classes`, which the goal `enhance` processes;
- Gradle: the plugin enhances the output of `compileGroovy` (`compileTestGroovy`, ...) as it does with `compileJava`.

Java is compiled before Groovy, so a Groovy class may extend a Java class of the same source set. The Groovy compiler
reads the copy constructor of such a superclass, whose parameters are classes of the cloner: the cloner must be on the
compile classpath (`implementation`, not `runtimeOnly`). The annotation processor works with javac only and does not
see Groovy classes.
