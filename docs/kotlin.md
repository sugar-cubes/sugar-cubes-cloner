# Kotlin

The cloner is a Java library and works with Kotlin classes as they are:

```kotlin
val clone = Cloners.clone(order)

// a shortcut, if you like
fun <T> T.deepCopy(): T = Cloners.clone(this)
```

Tested with the Kotlin compilers 1.9 to 2.4, with lambdas compiled to classes (Kotlin 1.x, `-Xlambdas=class`) and by
`invokedynamic` (Kotlin 2.x), on JDK 8 to 25 and OpenJ9.

## Kotlin classes

- Data classes and ordinary classes are copied by their fields, including `val` properties (final fields),
  `private set` and `lateinit var`. No constructors run, `init` blocks neither.
- `listOf`, `mapOf`, `setOf` return collections of the JDK, which the cloner rebuilds; `Pair`, ranges, value classes,
  sealed hierarchies and enums are handled as any other classes.
- Lambdas are handled as Java lambdas, see [JDK types](jdk-types.md#lambdas): a capturing lambda gets the copies of the
  captured values, so `val count = { items.size }` of a clone counts the items of the clone.
- A `by lazy` delegate is copied with its state: an initialized value stays, an uninitialized one is computed by the
  clone with the copied initializer.

## Objects

`object`, `data object` and `companion object` declarations are singletons, and Kotlin code compares them by identity,
so the clone references the same instances, as it does with enum constants. This covers the objects of the standard
library too, e.g. `emptyList()` or the marker of an uninitialized `lazy`.

The cloner recognizes a Kotlin class by its `kotlin.Metadata` annotation, without a dependency on Kotlin, and an object
by the static field which holds its instance. An ordinary class with a default instance in its companion, e.g.
`Config.DEFAULT`, is not a singleton, and its instances are copied.

To copy an object anyway, set a [custom copier](configuration.md#custom-copiers) for its class.

## Coroutines

A job of `kotlinx.coroutines` (a scope, a launched coroutine, a deferred value) is a running computation: its copy
would be a coroutine which never resumes and never completes. A graph which reaches a job fails with
`UncopyableObjectException` until you choose what the clone gets:

```kotlin
val cloner = Cloners.builder()
    .typeAction(Predicates.subclass(CoroutineScope::class.java), CopyAction.ORIGINAL)
    .build()
```

Dispatchers are Kotlin objects and are shared.

## Build tools

The Maven and Gradle plugins add copy constructors to Kotlin classes too:

- Maven: the Kotlin Maven plugin compiles to `target/classes`, which the goal `enhance` processes;
- Gradle: the plugin enhances the output of `compileKotlin` (`compileTestKotlin`, ...) as it does with
  `compileJava`; tested with the Kotlin Gradle plugins 1.9 and 2.4 in Gradle 8.11 and 9.

Kotlin singletons, file facades (`ModelKt`) and coroutine jobs get no copy constructors: the cloner never copies them.
In a project with Kotlin and Java, Kotlin is compiled first, so a Kotlin class whose superclass is a Java class of the
same source set gets no copy constructor and is cloned by generated copiers. The annotation processor works with javac
only and does not see Kotlin classes.
