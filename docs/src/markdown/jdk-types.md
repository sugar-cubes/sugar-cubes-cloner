# JDK types

The cloner knows how to treat the types of the JDK; your [configuration](configuration.md) overrides it.

## Shared: immutable values

The clone references the same instances: strings, boxed primitives, `BigInteger`, `BigDecimal`, `java.time` values,
`UUID`, `URI`, `URL`, `File`, `Path`, `Locale`, `Currency`, `Charset`, `ZoneId`, `Pattern`, the empty collections of
`Collections`, enums and `Class` objects.

## Shared: identities of the JVM

Copies of these would be other objects, so the clone references the originals: class loaders, modules, reflection
objects (`Method`, `Field`, ...), method handles, var handles, `ThreadLocal` and `ClassValue` keys, process handles,
`Runtime`, `Unsafe`.

Also shared, though they have state:

- loggers of `java.util.logging`, `System.Logger`, SLF4J, Log4j, Commons Logging and JBoss Logging: a logger is a name
  in the configuration of the logging, a copy would not be configured;
- `SecureRandom`: a copy would repeat the numbers of the original, e.g. the same keys and nonces; it is thread safe;
- `ResourceBundle`: loaded once and cached by the JDK, e.g. the messages of a `CachedRowSet`;
- the objects of the cloner itself: cloners, toolsets, copiers and policies, e.g. a cloner kept by a service of the
  graph.

Kotlin and Scala singletons (`object` declarations) are shared too, see [Kotlin](languages.md#kotlin-objects) and
[Scala](languages.md#scala-objects), and so are [Groovy meta classes](languages.md#meta-classes).

## Lambdas

A lambda or a method reference which captures nothing (`String::trim`, `x -> x + 1`) has no state and is shared. A
capturing lambda is created again from the copies of the captured values, so the clone does not work with the objects
of the original:

```java
class Order {
    final List<Line> lines = new ArrayList<>();
    final Supplier<Integer> count = () -> lines.size();   // captures this
}

Order clone = Cloners.clone(order);
clone.count.get();   // counts the lines of the clone
```

Lambdas of the JDK (e.g. `Comparator.comparing(...)`) need their packages open to the cloner, which the default
toolset does. If the captured values cannot be read, or an instance of another hidden class has state, cloning fails
with `UncopyableObjectException`; `CopyAction.ORIGINAL` shares such a lambda.

## Not copied: live objects

Threads, thread groups, references (`WeakReference` and others, so also `WeakHashMap`), reference queues, cleaners,
processes, file descriptors, file streams, `RandomAccessFile`, sockets, channels, selectors, file locks, timers,
executor services and futures (`Future`, `CompletableFuture` and other `CompletionStage`s: a copy of a pending one
would never complete). Also JDBC connections, statements and result sets (`Connection`, `Statement`, `ResultSet`,
`PooledConnection`): a copy would work in the session of the original, or free the same native database twice
(SQLite), or copy a whole database in memory (HSQLDB). A `RowSet` is not one of them, but a `CachedRowSet` filled
by `populate()` keeps the result set it was filled from; clear it:
`.fieldAction(rowSet.getClass(), "resultSet", CopyAction.CLEAR)`. A clone cannot get its own live object, and sharing
the original may be wrong, so cloning fails with `UncopyableObjectException` unless the configuration decides:

```java
Cloner cloner = Cloners.builder()
    .typeAction(Predicates.subclass(Thread.class), CopyAction.ORIGINAL)
    .fieldAction(Job.class, "executor", CopyAction.CLEAR)
    .build();
```

The exception tells the classes of the objects holding the uncopyable one.

The cloner recognizes these by their types. An object which keeps a native resource as a number, e.g. a pointer in a
`long` field of a native library, looks like plain data and is copied: the copy and the original share the resource,
and closing both may crash the JVM. Share such types with `CopyAction.ORIGINAL` or give them a copier.

## Copied by their own `clone()`

`Date`, `GregorianCalendar`, `BitSet`, `EnumSet`, `SimpleDateFormat`, `DecimalFormat` and other `java.text` formats.

## Rebuilt collections

`ArrayList`, `LinkedList`, `ArrayDeque`, `Vector`, `Stack`, `HashSet`, `LinkedHashSet`, `HashMap`, `LinkedHashMap`,
`Hashtable`, `ConcurrentHashMap`, `IdentityHashMap`, `EnumMap` and the immutable collections of `List.of()`,
`Set.of()`, `Map.of()` are rebuilt from the copied elements. Hash-based collections are rebuilt after their elements
are copied, when the hash codes of the copied elements are known. Other collections, e.g.
`TreeMap`, are copied by their fields.

## Records

Records are created by their canonical constructors from the copied components, so the checks of the constructor run
for the clone too. A record in a reference cycle which needs itself ready is reported, see
[Modes](modes.md#shared-references-and-cycles).

## Arrays

Arrays of primitives and enums are copied by `clone()`, other arrays element by element.

## Classes with serialization hooks

The cloner copies fields; it does not call `writeObject()`, `readObject()` or `readResolve()`. A class which keeps a
single or canonical instance by `readResolve()` gets a second instance in the clone unless it is shared:

```java
Cloner cloner = Cloners.builder()
    .typeAction(Registry.class, CopyAction.ORIGINAL)
    .build();
```

A class which rebuilds a cache or an invariant in `readObject()` needs a [custom copier](configuration.md#custom-copiers)
or a [value of the field](configuration.md#values-of-fields) for the cache. To clone by Java serialization itself, use
`SerializationUtils.clone()` of Apache Commons Lang.
