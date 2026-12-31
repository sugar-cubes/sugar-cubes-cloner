---
title: "Deep cloning of Kotlin, Scala and Groovy objects"
description: "Deep copies of Kotlin data classes and objects, Scala case classes and objects, Groovy classes: what the cloner shares and copies."
---

# Kotlin, Scala, Groovy

The cloner is a Java library and works with the classes of other JVM languages as they are:

```kotlin
// Kotlin
val clone = Cloners.clone(order)
// a shortcut, if you like
fun <T> T.deepCopy(): T = Cloners.clone(this)
```

```scala
// Scala
val clone = Cloners.clone(order)
```

```groovy
// Groovy
def clone = Cloners.clone(order)
```

The cloner needs no dependency on a language: it recognizes their singletons and running computations by names and
by the fields of their classes. Tested on JDK 8 to 25 and OpenJ9 with:

| Language | Versions                                                                                              |
|----------|-------------------------------------------------------------------------------------------------------|
| Kotlin   | compilers 1.9 to 2.4, lambdas compiled to classes (Kotlin 1.x, `-Xlambdas=class`) and by `invokedynamic` (Kotlin 2.x) |
| Scala    | 2.13, 3.3 and 3.10 (Scala 3.8+ needs JDK 17)                                                          |
| Groovy   | 3.0, 4.0, 5.1 and 6.0 (Groovy 5 needs JDK 11, Groovy 6 JDK 17)                                        |

## Kotlin

### Kotlin classes

- Data classes and ordinary classes are copied by their fields, including `val` properties (final fields),
  `private set` and `lateinit var`. No constructors run, `init` blocks neither. Unlike `copy()` of a data class, which
  shares its mutable lists and maps, a clone gets copies of them, see the
  [example](https://github.com/sugar-cubes/sugar-cubes-cloner/blob/main/examples/kotlin/src/main/kotlin/com/acme/examples/kotlin/Orders.kt).
- `listOf`, `mapOf`, `setOf` return collections of the JDK, which the cloner rebuilds; `Pair`, ranges, value classes
  and sealed hierarchies are handled as any other classes, enums as [those of Java](configuration.md#enums).
- Lambdas are handled as Java lambdas, see [JDK types](jdk-types.md#lambdas): a capturing lambda gets the copies of the
  captured values, so `val count = { items.size }` of a clone counts the items of the clone.
- A `by lazy` delegate is copied with its state: an initialized value stays, an uninitialized one is computed by the
  clone with the copied initializer.

### Kotlin objects

`object`, `data object` and `companion object` declarations are singletons, and Kotlin code compares them by identity,
so the clone references the same instances, as it does with enum constants. This covers the objects of the standard
library too, e.g. `emptyList()` or the marker of an uninitialized `lazy`.

The cloner recognizes a Kotlin class by its `kotlin.Metadata` annotation, an object by its static field `INSTANCE`
and the absence of a constructor for others, a companion by the field of the outer class which has its name. An
ordinary class of which the companion, or an enclosing object, keeps an instance (`Config.DEFAULT`, a nested class
`Report.Format` with `Report.DEFAULT_FORMAT`, `@JvmField val INSTANCE` of a class with a public constructor) is not a
singleton, and its instances are copied. To copy an object anyway, set a [custom copier](configuration.md#custom-copiers) for its
class.

### Coroutines

A job of `kotlinx.coroutines` (a scope, a launched coroutine, a deferred value) is a running computation: its copy
would be a coroutine which never resumes and never completes. A graph which reaches a job fails with
`UncopyableObjectException` until you choose what the clone gets:

```kotlin
val cloner = Cloners.builder()
    .typeAction(Predicates.subclass(CoroutineScope::class.java), CopyAction.ORIGINAL)
    .build()
```

Dispatchers are Kotlin objects and are shared.

## Scala

### Scala classes

- Case classes and ordinary classes are copied by their fields, including `val` (final fields). No constructors run.
- Immutable collections (`List`, `Vector`, `Map`, `Set`, `TreeMap`, ...) and mutable ones are copied with their
  elements; the copies work as the originals do, except hash tables whose keys have no `equals()` and `hashCode()` of
  their own, see [Hash tables of Scala](#hash-tables-of-scala).
- Functions are lambdas of the JVM and are handled as Java lambdas, see [JDK types](jdk-types.md#lambdas): a function
  which captures values gets their copies.
- A `lazy val` is copied with its state: an evaluated value stays, an unevaluated one is computed by the clone.
- Values of an `Enumeration` are copied and equal the originals, so `match` works with them.

### Hash tables of Scala

`HashMap`, `HashSet` (immutable and mutable), `LinkedHashMap` and `TrieMap` are copied by their fields, with the places
which the originals gave to the keys. Keys with `equals()` and `hashCode()` by their values, e.g. strings and case
classes of such values, are found in the clone. The copy of a key hashed by identity has another hash code: iteration
gives it, a lookup does not find it. An immutable `Map` or `Set` of up to 4 elements has no hash table and finds all.

Set a copier which builds the table from the copies, here for the immutable `HashMap` of Scala 2.13 and 3:

```scala
import scala.collection.immutable.HashMap

class HashMapCopier extends ObjectCopier[HashMap[AnyRef, AnyRef]] {

  override def copy(original: HashMap[AnyRef, AnyRef], context: CopyContext): HashMap[AnyRef, AnyRef] =
    context.register(original.map { case (key, value) =>
      (context.copyComplete(key), context.copyComplete(value))
    })

}

val cloner = Cloners.builder()
  .copier(classOf[HashMap[_, _]], new HashMapCopier)
  .build()
```

The other remedies are the same as for [the tables of other libraries](limitations.md#hash-tables-of-libraries).

### Scala objects

`object` and `case object` declarations, among them companion objects, are singletons, and Scala code compares them by
identity: `List` ends with `Nil`, a `match` checks `None`. So the clone references the same instances, as it does with
enum constants. The cases of Scala 3 enums without parameters (`case Red, Green`) are shared too; cases with parameters
are copied as case classes.

The cloner recognizes an object by the field `MODULE$` which holds its instance, and a case of a Scala 3 enum by the
interface `scala.runtime.EnumValue`. To copy an object anyway, set a [custom copier](configuration.md#custom-copiers)
for its class.

### Futures

A `Future` (and a `Promise`, which is a future too) belongs to a running computation: a copy of a pending future would
never complete. A graph which reaches a future fails with `UncopyableObjectException` until you choose what the clone
gets:

```scala
val cloner = Cloners.builder()
  .typeAction(Predicates.subclass(classOf[Future[_]]), CopyAction.ORIGINAL)
  .build()
```

Execution contexts hold threads and fail the same way, see [JDK types](jdk-types.md).

## Groovy

### Groovy classes

- Dynamic and `@CompileStatic` classes, `@Immutable` classes and classes with traits are copied by their fields. No
  constructors run.
- `GString`, ranges, lists and maps (collections of the JDK) and `Expando` are copied as any other objects.
- A closure is copied with its owner, delegate and captured variables: a closure held by a copied object works with
  the copy of the object.

### Meta classes

Every Groovy object has the field `metaClass`, set by the first dynamic call. A meta class describes the class and holds
caches of the Groovy runtime, so the clone references the same meta class as the original. A meta class changed for
one object (`order.metaClass.total = { -> 0 }`) is shared by its clone too. The cloner recognizes a meta class by the
interface `groovy.lang.MetaClass`.

## Build tools

The Maven and Gradle plugins add [copy constructors](build-tools.md) to the classes of these languages too, the
[agent](agent.md) when they are loaded. The annotation processor works with javac only and does not see them.

| Language | Maven                                                    | Gradle: the output of                           |
|----------|----------------------------------------------------------|-------------------------------------------------|
| Kotlin   | the Kotlin Maven plugin compiles to `target/classes`     | `compileKotlin`, `compileTestKotlin`, ...       |
| Scala    | the Scala Maven plugin compiles to `target/classes`      | `compileScala`, `compileTestScala`, ...         |
| Groovy   | GMavenPlus compiles to `target/classes`                  | `compileGroovy`, `compileTestGroovy`, ...       |

The goal `enhance` processes `target/classes`; the Gradle plugin enhances these outputs as it does with `compileJava`.
The Kotlin Gradle plugins ${versions.kotlin1} and ${versions.kotlin2} are tested in Gradle
${versions.gradle.kotlin1} and ${gradle.version}.

- Classes which the cloner never copies get no copy constructors: Kotlin and Scala singletons, Kotlin file facades
  (`ModelKt`), coroutine jobs, Scala futures, Groovy meta classes.
- Kotlin is compiled before Java, so a Kotlin class whose superclass is a Java class of the same source set gets no copy
  constructor and is cloned by generated copiers. Java is compiled before Scala and Groovy, so their classes may extend
  Java classes of the same source set.

### sbt

There is no plugin for sbt. The cloner needs none to clone Scala classes, it only does without copy constructors:

```scala
libraryDependencies += "io.github.sugar-cubes" % "sugar-cubes-cloner" % "${cloner.version}"
```

To get copy constructors, start the application and the tests with the [agent](agent.md), in a JVM of their own:

```scala
// needed by the agent on JDK 23 and older
libraryDependencies += "org.ow2.asm" % "asm" % "${versions.asm}" % Runtime

fork := true
javaOptions += {
  val cloner = update.value.select(moduleFilter("io.github.sugar-cubes", "sugar-cubes-cloner")).head
  s"-javaagent:$cloner"
}
```

List the classes in `src/main/resources/META-INF/sugar-cubes-cloner/copy-constructors`, in the
[format of the build tools](build-tools.md#which-classes). These settings are for `run` and `test` of sbt: in production
give the option `-javaagent` to the JVM yourself. They work in sbt 1.13 and 2.1.
