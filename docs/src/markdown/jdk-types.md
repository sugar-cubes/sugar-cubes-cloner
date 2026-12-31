---
title: "Deep cloning of JDK collections and types"
description: "How the deep cloner treats JDK types: copied collections, shared immutable values and identities of the JVM, uncopyable live objects."
---

# JDK types

The cloner knows how to treat the types of the JDK; your [configuration](configuration.md) overrides it.

## Shared: immutable values

The clone references the same instances: strings, boxed primitives, `BigInteger`, `BigDecimal`, `java.time` values
(also `WeekFields` and every `TemporalField` and `TemporalUnit`; the dates of the other calendars, e.g.
`JapaneseDate` of `java.time.chrono`, are copied),
`UUID`, `URI`, `URL`, `File`, `Path`, `Locale`, `Currency`, `Charset`, `ZoneId`, `Pattern`, AWT fonts and cursors (`Font`, `Cursor`), the
empty collections of `Collections`, enums and `Class` objects. A font used for text refers to the font of the platform,
which keeps its glyphs by soft references: a copy would fail. The color spaces, color profiles and color models of
AWT (`ColorSpace`, `ICC_Profile`, `ColorModel`) are shared too: a profile owns native memory, and the JDK compares the
color space of an image with its own sRGB instance.

A `BufferedImage` is copied with its pixels. The surfaces which the JDK caches for drawing are not copied, the clone
builds its own: drawing on the clone does not touch the original.

Constants which the JDK compares by identity are shared as well, a copy would not equal them: `TextAttribute`,
`Format.Field`, `Character.UnicodeBlock`, `ByteOrder`, `RenderingHints.Key` and its values, `StyleConstants`,
`HTML.Tag`, `HTML.Attribute`, `CSS.Attribute`, the attributes of `javax.print` and logging `Level`s.

## Shared: identities of the JVM

Copies of these would be other objects, so the clone references the originals: class loaders, modules, reflection
objects (`Method`, `Field`, ...), method handles, call sites, var handles, `ThreadLocal`, `ScopedValue` and
`ClassValue` keys, process handles, stack walkers and their stack frames, `Runtime`, `Unsafe`, packages, protection
domains, file systems and their providers, security providers, `ThreadLocalRandom` and the managed beans of the
platform (`MemoryMXBean`, ...).

Also shared, though they have state:

- loggers of `java.util.logging`, `System.Logger`, SLF4J, Log4j, Commons Logging and JBoss Logging: a logger is a name
  in the configuration of the logging, a copy would not be configured;
- `SecureRandom`: a copy would repeat the numbers of the original, e.g. the same keys and nonces; it is thread safe;
- `ResourceBundle`: loaded once and cached by the JDK, e.g. the messages of a `CachedRowSet`;
- keys of the JDK, secret (`SecretKeySpec`, keys made of a password by PBKDF2 and PBE, `KerberosKey`), private and
  public: only `destroy()` changes a key, and it destroys the key for the original and the clone. On OpenJ9 a key may
  own native memory. A `KeyPair` is copied, with the same keys. A `Key` of your own or of another library is copied as
  any object;
- `java.security.Provider` and its services, which are registered with the JVM;
- `java.util.prefs.Preferences`: a node is a view of the stored preferences, a copy would write to the same store;
- `ObjectStreamClass`: the JDK caches the descriptors of serialized classes and compares them by identity;
- arenas of native memory (`Arena`), the scopes of memory segments, linkers and symbol lookups: a copied arena would
  free the same memory twice. A native `MemorySegment` is copied as a view of the same memory, a heap segment with its
  array;
- the objects of the cloner itself: cloners, toolsets, copiers and policies, e.g. a cloner kept by a service of the
  graph.

Kotlin and Scala singletons (`object` declarations) are shared too, see [Kotlin](languages.md#kotlin-objects) and
[Scala](languages.md#scala-objects), and so are [Groovy meta classes](languages.md#meta-classes).

## Shared: constants of the JDK

The values of the `static final` fields of the classes of the JDK are shared as the [constants of
classes](configuration.md#constants-of-classes) are: the sentinels which collections compare by identity
(`TreeSet.PRESENT`, `HashSet.PRESENT`, `EnumMap.NULL`, `IdentityHashMap.NULL_KEY`, the empty marker of `Set.of(x)`),
the canonical instances (`Proxy.NO_PROXY`, `ProcessBuilder.Redirect.INHERIT`, `JapaneseEra.HEISEI`,
`Collections.reverseOrder()`) and the eras of the Japanese calendar. A toolset which cannot read the private fields of
the JDK (no `Unsafe`, packages not opened) skips them; then such objects are copied as before.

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

Threads, references, open files, sockets, processes, executors and futures, JDBC connections, statements and result
sets, objects with native memory (`Deflater`, `Inflater`, the reader and the writer of JPEG): a copy would not work, or
would share the resource of the original. Cloning fails with `UncopyableObjectException` unless the configuration
decides:

```java
Cloner cloner = Cloners.builder()
    .typeAction(Predicates.subclass(Thread.class), CopyAction.ORIGINAL)
    .fieldAction(Job.class, "executor", CopyAction.CLEAR)
    .build();
```

Locks of `java.util.concurrent` (`ReentrantLock`, `ReentrantReadWriteLock`) are copied when no thread holds them: the
clone is a free lock with the same fairness and its own read hold counts. A lock held by a thread, or with threads
waiting for it, is not copied, also when the graph has only the `readLock()` or the `writeLock()` of a
`ReentrantReadWriteLock`. The rule is about these two classes: the other synchronizers, e.g. a `StampedLock` or a
`Semaphore`, are copied in the state they are in, a `StampedLock` held for writing gives a clone which nobody will
unlock.

On OpenJ9 a `Cipher` (AES in the modes CBC and GCM, ChaCha20) and a `Signature` of elliptic curves keep the state
of the operation in native memory, which a copy by fields does not reach: they are not copied, nor are the ciphers, the
signatures and the key agreements of the provider OpenJCEPlus of IBM Semeru. On HotSpot the state is in the fields, and
they are copied. An engine which is not initialized yet has no state, and its clone is initialized as a new one.

An `ObjectOutputStream` over memory is copied with its table of the objects written before: the clone writes the copies
of these objects as references back, as the original does. Encoders of characters, an `OutputStreamWriter` and a
`PrintStream` over memory are copied with any charset, without the decoder which an encoder caches.

A `RowSet` is copied, but a `CachedRowSet` filled by `populate()` keeps the result set it was filled from; clear it:
`.fieldAction(rowSet.getClass(), "resultSet", CopyAction.CLEAR)`.

The full list, the objects which fail because they hold one of these, and what the cloner cannot detect are in
[Limitations](limitations.md).

## Copied by their own `clone()`

`Date`, `GregorianCalendar`, `BitSet`, `EnumSet`, `SimpleDateFormat`, `DecimalFormat` and other `java.text` formats.
`MessageDigest` and `Mac` too, also in the middle of an operation: their providers copy the state themselves, also
when it is in native memory (OpenJ9); a provider which cannot copy it refuses, and so does the cloner. A subclass of
the application which does not override `clone()`, e.g. a test double, is copied by its fields.

A `MessageFormat` or a `DateFormat` with a part of the application, e.g. a `Format` of yours set by `setFormat()` or a
calendar of yours, is copied by its fields, so the part is copied as any object and the settings of its class apply. A
toolset without access to `java.text` leaves it to the `clone()` of the format, which calls `clone()` of the part. The
parts of the other formats are copied by their own `clone()`: a calendar which the graph references besides the format
becomes two objects.

## Rebuilt collections

`ArrayList`, `LinkedList`, `ArrayDeque`, `Vector`, `Stack`, `HashSet`, `LinkedHashSet`, `HashMap`, `LinkedHashMap`,
`Hashtable`, `ConcurrentHashMap`, `IdentityHashMap`, `EnumMap` and the immutable collections of `List.of()`,
`Set.of()`, `Map.of()` are rebuilt from the copied elements; the clone of a list of `Stream.toList()`,
which accepts nulls and answers `contains(null)`, is such a list too. Hash-based collections are rebuilt after their elements
are copied, when the hash codes of the copied elements are known. A rebuilt collection gets the modification counter
of the original, so its views copied with it keep working, and so do the copied iterators of an `ArrayList` or a
`Vector`, which keep an index. An iterator or a spliterator of a linked list, a deque, a hash table or an immutable
set or map of more than two elements keeps a position in the structure of the original (a node, an index of the
array, a bucket), which the rebuilt clone does not have: it is not copied, cloning fails with `UncopyableObjectException` as for the live objects. Clear the field which holds it
(`CopyAction.CLEAR`) or give it a copier.

An entry of a `HashMap`, a `LinkedHashMap` or a `Hashtable` held by the graph, e.g. in a list of the entries sorted by
value, is copied with its key and value, but it does not belong to the clone of the map: `setValue()` of the copied
entry does not change the cloned map. It also references the entries next to it in the original: the copy of an entry of
a `LinkedHashMap` takes all the entries along. Hold the keys, or copies of the entries (`Map.entry()`,
`AbstractMap.SimpleEntry`). An entry of a `TreeMap`, an `EnumMap` or a `ConcurrentHashMap` stays an entry of the cloned
map, an entry of an `IdentityHashMap` is not copied.

A subclass of a hash table (an LRU cache extending `LinkedHashMap`, an anonymous `new HashMap<>() { }`) is
copied by its fields, keeping its own state, and rebuilt by its own `put()` after the whole graph is copied if a key
is not found in it, e.g. a key hashed by identity; if its `clear()` or `put()` refuses, cloning fails with a
`ClonerException` which names the class: set a copier for it. Other collections, e.g. `TreeMap`, are copied by their fields. The clone of an `ArrayBlockingQueue` does not
get the list of the iterators of the original, as a queue which has never had iterators; an iterator of such a queue
in the graph is not copied either.

## Records

Records are created by their canonical constructors from the copied components, so the checks of the constructor run
for the clone too. The components are read from the fields of the record, as Java serialization reads them, not by
the accessors: an accessor which computes, hides or wraps a value does not change the clone. Only a record whose
package is not open to the cloner, e.g. a public record of an exported package of a named module with a toolset
without module opening, is read by its accessors. The components are
complete together with what they reference: a constructor may read through them, e.g. check the elements of a list or
copy them into a set, also when the record shares a component with the rest of the graph and the component was
copied before the record, while what it references was still waiting to be copied. There are two exceptions:

- a record in a reference cycle may get a component before it is complete, see
  [Modes](modes.md#shared-references-and-cycles);
- an object of a single-phase [custom copier](configuration.md#custom-copiers) counts as complete when the copier has
  returned. If the copier leaves the filling of the clone to `CopyContext.thenInvoke()`, the constructor may get the
  clone still empty. A copier which fills the clone later must extend `TwoPhaseObjectCopier`.

The clone is equal to the original only if the canonical constructor keeps the values it gets: it may check them or
copy a collection into an equal one. A constructor which changes a value (scales a number, appends to a string, wraps
a list) changes it again in the clone; one which has effects (registers the record, counts, logs, takes a new
identifier or the current time) has them again; a check which depends on the time or on other state may refuse the
clone. A defensive copy into a mutable collection (`new ArrayList<>(list)`) gives the clone a new collection, not the
copy of the collection of the original, so the other objects of the clone which referenced the same collection do not
share it with the record; `List.copyOf()` of an immutable list returns the list itself and keeps the sharing.
Every constructor of a record ends in the canonical one, so a copier cannot avoid it either. For such a record:

- share it, if its components are immutable: `typeAction(MyRecord.class, CopyAction.ORIGINAL)`, see
  [Types](configuration.md#types);
- give it a copier which passes the constructor the values it turns into those of the original, see
  [Custom copiers](configuration.md#custom-copiers);
- or keep the canonical constructor plain and move the conversion into a static factory method of the record.

Records, immutable collections and capturing lambdas nested in each other may be nested to any depth, also through
lists and objects copied by their fields, see [Depth of the graph](modes.md#depth-of-the-graph).

## Arrays

Arrays of primitives and enums are copied by `clone()`, other arrays element by element. Arrays of no elements are
shared: nothing in them can change, and an empty array is often a marker compared by identity, e.g. the stack trace of
a `Throwable` which is not built yet.

## Classes with serialization hooks

The cloner copies fields; it does not call `writeObject()`, `readObject()` or `readResolve()`. A single or canonical
instance kept in a `static final` field of its own class is shared by default, as a [constant of the
class](configuration.md#constants-of-classes), unless it is the object given to `clone()`. A class which keeps such instances in another way, e.g. in a registry
asked by `readResolve()`, gets a second instance in the clone unless it is shared:

```java
Cloner cloner = Cloners.builder()
    .typeAction(Registry.class, CopyAction.ORIGINAL)
    .build();
```

A class which rebuilds a cache or an invariant in `readObject()` needs a [custom copier](configuration.md#custom-copiers)
or a [value of the field](configuration.md#values-of-fields) for the cache. To clone by Java serialization itself, use
`SerializationUtils.clone()` of Apache Commons Lang.
