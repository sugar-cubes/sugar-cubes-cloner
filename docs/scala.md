# Scala

The cloner is a Java library and works with Scala classes as they are:

```scala
val clone = Cloners.clone(order)
```

Tested with Scala 2.13, 3.3 and 3.10 on JDK 8 to 25 and OpenJ9 (Scala 3.8+ needs JDK 17).

## Scala classes

- Case classes and ordinary classes are copied by their fields, including `val` (final fields). No constructors run.
- Immutable collections (`List`, `Vector`, `Map`, `Set`, `TreeMap`, ...) and mutable ones are copied with their
  elements; the copies work as the originals do.
- Functions are lambdas of the JVM and are handled as Java lambdas, see [JDK types](jdk-types.md#lambdas): a function
  which captures values gets their copies.
- A `lazy val` is copied with its state: an evaluated value stays, an unevaluated one is computed by the clone.
- Values of an `Enumeration` are copied and equal the originals, so `match` works with them.

## Objects

`object` and `case object` declarations, among them companion objects, are singletons, and Scala code compares them by
identity: `List` ends with `Nil`, a `match` checks `None`. So the clone references the same instances, as it does with
enum constants. The cases of Scala 3 enums without parameters (`case Red, Green`) are shared too; cases with parameters
are copied as case classes.

The cloner recognizes an object by the field `MODULE$` which holds its instance, and a case of a Scala 3 enum by the
interface `scala.runtime.EnumValue`, without a dependency on Scala. To copy an object anyway, set a
[custom copier](configuration.md#custom-copiers) for its class.

## Futures

A `Future` (and a `Promise`, which is a future too) belongs to a running computation: a copy of a pending future would
never complete. A graph which reaches a future fails with `UncopyableObjectException` until you choose what the clone
gets:

```scala
val cloner = Cloners.builder()
  .typeAction(Predicates.subclass(classOf[Future[_]]), CopyAction.ORIGINAL)
  .build()
```

Execution contexts hold threads and fail the same way, see [JDK types](jdk-types.md).

## Build tools

The Maven and Gradle plugins add copy constructors to Scala classes too:

- Maven: the Scala Maven plugin compiles to `target/classes`, which the goal `enhance` processes;
- Gradle: the plugin enhances the output of `compileScala` (`compileTestScala`, ...) as it does with `compileJava`.

Scala objects and futures get no copy constructors: the cloner never copies them. Java is compiled before Scala, so a
Scala class may extend a Java class of the same source set. The annotation processor works with javac only and does
not see Scala classes.
