---
title: "Limitations of deep cloning in Java"
description: "What a deep copy of Java objects cannot contain: threads, files, sockets, native resources, objects of frameworks, and what the cloner shares."
---

# Limitations

The cloner copies the state an object keeps in its fields. State which lives elsewhere (in a running thread, the
operating system, native memory, a registry of another object) cannot be copied. This page lists what the cloner does
not copy, what it shares instead, and what it cannot detect.

## Not copied: cloning fails

A graph which reaches one of these fails with `UncopyableObjectException` until the configuration decides what the clone
gets: `CopyAction.ORIGINAL` shares the object, `CopyAction.CLEAR` leaves `null`, a copier creates something else (see
[JDK types](jdk-types.md#not-copied-live-objects)). The exception names the type and the objects holding it; the
[recursive mode](modes.md) names the whole path from the root.

| Kind                  | Types                                                                                                             |
|-----------------------|-------------------------------------------------------------------------------------------------------------------|
| threads               | `Thread` (also virtual threads), `ThreadGroup`; a lock of `java.util.concurrent` held by a thread                  |
| running computations  | `ExecutorService` (also `ForkJoinPool`), `Future` and `CompletionStage` (`CompletableFuture`, `FutureTask`, `SwingWorker`, a `ForkJoinTask` of your own such as a `RecursiveTask`, also one never forked), `Timer`; Kotlin coroutine jobs, Scala futures |
| references            | `WeakReference`, `SoftReference`, `PhantomReference`, `ReferenceQueue`, `Cleaner`                                  |
| files and streams     | `FileDescriptor`, `FileInputStream`, `FileOutputStream`, `RandomAccessFile`, channels, selectors, file locks, directory streams (also `Files.list()` and `Files.walk()`), watch services and their keys |
| network               | `Socket`, `ServerSocket`, `DatagramSocket`, socket channels                                                        |
| processes             | `Process`                                                                                                         |
| native memory         | `Deflater`, `Inflater`, `ZipFile`, the `ImageReader` and the `ImageWriter` of JPEG                                |
| databases             | JDBC `Connection`, `Statement`, `ResultSet` (not `RowSet`), `PooledConnection`                                     |

Iterators and spliterators of `LinkedList`, `ArrayDeque`, the hash tables (`HashMap`, `HashSet`, `LinkedHashMap`,
`Hashtable`, `ConcurrentHashMap`, `IdentityHashMap`), the sets and maps of `Set.of()` and `Map.of()` of more than two
elements and `ArrayBlockingQueue` fail too: the clone of the collection is
built again from its elements, and the iterator keeps a position in the structure of the original, see
[JDK types](jdk-types.md#rebuilt-collections).

Many other objects fail because they hold one of these:

- `WeakHashMap` and caches on references: descriptors of `java.beans`, caches of fonts (`TextLayout`), the AWT
  `Toolkit`, the `MBeanServer`;
- objects which free native memory by a cleaner: direct and mapped `ByteBuffer`s;
- the zip and gzip streams, which hold a `Deflater` or an `Inflater`;
- `System.out`, `System.err` and `System.in`, which write to and read from file streams, and logging handlers writing to
  them;
- AWT and Swing components, which reach the thread group of their `AppContext`; `Graphics2D`; Swing documents
  (`PlainDocument`, `DefaultStyledDocument`), which keep their positions by references;
- `HttpClient`, URL connections, JFR recordings;
- connection pools and everything which reaches them: data sources, entity managers and sessions of JPA, transaction
  managers.

A reference cycle through objects created from values (records, `List.of()`, `Copyable`) is refused with a
`ClonerException` if no object of it can be created first, and for some custom copiers depending on the mode, see
[Modes](modes.md#shared-references-and-cycles).

## Shared, not copied

These are not copied, the clone references the originals: immutable values, identities of the JVM (class loaders,
reflection objects, method handles, `ThreadLocal` and `ScopedValue` keys, file systems, ...), canonical constants
compared by identity, arenas of native memory, loggers, `SecureRandom`, `ResourceBundle`, `Preferences`, the keys of
the JDK (secret, private and public), and the objects of the cloner. The full list is in [JDK types](jdk-types.md). Changes made through a shared
object are seen by the original and the clone: `destroy()` of a key destroys it for both.

## What the cloner cannot detect

The cloner decides by types. Objects which look like plain data are copied field by field, even when that is wrong:

- **Native resources kept as numbers.** An object of a native library which keeps a pointer or a handle in a `long`
  field is copied with the number: the copy and the original share the resource, and closing both may free it twice
  and crash the JVM. Share such a type with `CopyAction.ORIGINAL` or give it a [copier](configuration.md#custom-copiers).
- **Canonical instances of your classes.** An instance kept in a `static final` field of its own class is shared; a
  canonical instance kept in another way, e.g. in a registry asked by `readResolve()`, gets a second instance in the
  clone.
  [Constants of classes](configuration.md#constants-of-classes) are shared from the first object of their class on;
  a constant met before it, or of a class whose objects are not copied, is copied unless the class is named by
  `constants()`. Share others with `singleton()` or `typeAction(..., CopyAction.ORIGINAL)`.
- **Identity.** Every copy is a new object: `System.identityHashCode()` differs, keys of an `IdentityHashMap` are
  copies, and the clone is not registered where the original is (listeners added to a global registry, caches keyed by
  the original object). The clone of a running `javax.swing.Timer` is not in the queue of the timers: `isRunning()` is
  `true`, but it does not fire until `restart()`.
- **Hash tables of libraries.** A key without its own `equals()` and `hashCode()` is hashed by identity, so its copy has
  another hash code. The tables of the JDK are [rebuilt](jdk-types.md#rebuilt-collections) for the copies of their
  keys, those of other libraries are copied by their fields: iteration gives all the entries, but a lookup finds few
  of the keys or none. See [Hash tables of libraries](#hash-tables-of-libraries).
- **Finalizers.** Whether the clones of a class with `finalize()` are finalized depends on how they are created: those of
  `Unsafe`, the default, are not, those of `ReflectionFactory` (`Toolsets.conservative()`) and of
  [copy constructors](build-tools.md) are. A class which frees a native resource in `finalize()` leaks it in the first
  case and frees it twice in the second. Share the type or give it a copier, as any object with a native resource.
- **State outside the object.** Static fields belong to classes, values of a `ThreadLocal` belong to threads: neither
  is copied. A monitor (`synchronized`, `wait()`) is not part of the state either, the clone starts unlocked.
- **Serialization hooks.** `writeObject()`, `readObject()` and `readResolve()` are not called, see
  [JDK types](jdk-types.md#classes-with-serialization-hooks).
- **Empty arrays used as locks.** Arrays of no elements are shared: nothing in them can change, and an empty array is
  often a marker compared by identity (a `Throwable` keeps one until its stack trace is built). An object which
  synchronizes on its own `new Object[0]` then shares the lock with its clone. Give such a field a new value with
  `fieldValue(...)` in the configuration, e.g. `.fieldValue(Counter.class, "lock", () -> new Object[0])`.

## Hash tables of libraries

Collections with hash tables of their own, e.g. `ImmutableMap`, `ImmutableSet` and `HashBiMap` of Guava, `HashMap` and
`HashSet` of [Scala](languages.md#scala-classes), do not find keys hashed by identity in the clone. Keys with
`equals()` and `hashCode()` by their values (strings, numbers, records of such values) are found, and so are all keys
of the collections which keep them in a table of the JDK, as `HashMultimap` of Guava does.

Give the class of the keys `equals()` and `hashCode()`, or share the keys if they need no copies
(`typeAction(Key.class, CopyAction.ORIGINAL)`), or set a [copier](configuration.md#custom-copiers) which builds the
collection from the copies:

```java
public class ImmutableMapCopier implements ObjectCopier<ImmutableMap<Object, Object>> {

    @Override
    public ImmutableMap<Object, Object> copy(ImmutableMap<Object, Object> original, CopyContext context)
            throws Exception {
        ImmutableMap.Builder<Object, Object> builder = ImmutableMap.builder();
        for (Map.Entry<Object, Object> entry : original.entrySet()) {
            builder.put(context.copyComplete(entry.getKey()), context.copyComplete(entry.getValue()));
        }
        return context.register(builder.build());
    }

}

public class HashBiMapCopier extends TwoPhaseObjectCopier<HashBiMap<Object, Object>> {

    @Override
    public HashBiMap<Object, Object> allocate(HashBiMap<Object, Object> original) {
        return HashBiMap.create();
    }

    @Override
    public void deepCopy(HashBiMap<Object, Object> original, HashBiMap<Object, Object> clone, CopyContext context)
            throws Exception {
        for (Map.Entry<Object, Object> entry : original.entrySet()) {
            clone.put(context.copyComplete(entry.getKey()), context.copyComplete(entry.getValue()));
        }
    }

}

Cloner cloner = Cloners.builder()
    // the class of an ImmutableMap of two and more entries, it is not public
    .copier(ImmutableMap.of(1, 1, 2, 2).getClass(), new ImmutableMapCopier())
    .copier(HashBiMap.class, new HashBiMapCopier())
    .build();
```

A copier is set for the very class of the object, not for its supertypes, and a library may have several classes for
one type: `ImmutableBiMap` and `ImmutableSet` need copiers of their own.

## Objects of frameworks

Beans behind proxies, entities managed by a persistence context and other objects of frameworks reach their containers,
connection pools and caches, so cloning them fails:

- a Spring bean behind a proxy (`@Transactional`, a Spring Data repository) or a CDI bean behind a client proxy reaches
  the whole application context; a bean without a proxy is copied, and its copy no longer is the bean;
- an entity of Hibernate in a persistence context reaches the session through its collections and lazy proxies, and on
  Quarkus through the fields added by the bytecode enhancement; a detached entity is copied.

Share beans and infrastructure by their types, clear the session of entities:

```java
Cloner cloner = Cloners.builder()
    // Spring: proxies of beans; CDI: io.quarkus.arc.ClientProxy and the like
    .typeAction(Predicates.subclass(SpringProxy.class), CopyAction.ORIGINAL)
    .typeAction(Predicates.subclass(DataSource.class), CopyAction.ORIGINAL)
    .typeAction(Predicates.subclass(EntityManager.class), CopyAction.ORIGINAL)
    // a snapshot of a managed entity: its collections and lazy proxies get no session
    .typeAction(Predicates.subclass(SharedSessionContractImplementor.class), CopyAction.CLEAR)
    .build();
```

A clone of a managed entity is not managed and cannot be persisted as a new entity while it keeps the persistent
collections of Hibernate: a [copier](configuration.md#custom-copiers) of `PersistentBag`, `PersistentSet` and
`PersistentList` which creates JDK collections makes it a plain object, see the
[example](https://github.com/sugar-cubes/sugar-cubes-cloner/blob/main/examples/src/main/java/com/acme/examples/jpa/Invoices.java).

## Toolsets

Copying the internals of JDK classes needs their packages open to the cloner. The default toolset opens them; a toolset
which only uses reflection fails on JDK classes unless the application opens the packages, see
[Toolsets](toolsets.md).
