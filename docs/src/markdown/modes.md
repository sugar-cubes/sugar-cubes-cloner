---
title: "Cloning modes: sequential, recursive, parallel"
description: "Deep cloning of Java object graphs in sequential, recursive and parallel modes: traversal order, stack depth, executors and large graphs."
---

# Modes

```java
Cloner cloner = Cloners.builder()
    .mode(CloningMode.SEQUENTIAL)
    .traversalAlgorithm(TraversalAlgorithm.BREADTH_FIRST)
    .build();
```

| Mode                   | How the graph is copied                                                                  |
|------------------------|------------------------------------------------------------------------------------------|
| `SEQUENTIAL` (default) | one thread, without recursion over the objects copied by their fields: a linked list of millions of nodes is fine |
| `RECURSIVE`            | one thread, by recursion: errors name the whole path to the object, the stack limits the depth of the graph |
| `PARALLEL`             | experimental: the calling thread and the threads of an executor copy the graph, for large graphs |

In the sequential mode the traversal algorithm is `DEPTH_FIRST` (default) or `BREADTH_FIRST`; it changes the order
of copying, not the result.

## Depth of the graph

Objects copied by their fields and rebuilt collections may be nested to any depth in the sequential and the parallel
modes. So may records, immutable collections (`List.of()`) and capturing lambdas, in every mode, nested in each other
or through lists and objects copied by their fields, e.g. a linked list made of records, or a record whose list holds
the next record: such an object needs its components complete before its constructor runs, and beyond a depth of 64
the cloner creates the nested ones from frames in the heap, not by recursion.

What still takes a level of the stack per object: `Copyable` objects and single-phase custom copiers nested in each
other, because they are code which calls the context itself, and every level of a graph in the recursive mode. Such a
copier gets the values of `copyComplete()` complete also beyond the depth of 64: the records which they wait for are
created nested, before the copier goes on, so a chain of such copiers, objects copied by their fields and records takes
a level of the stack per copier. Below such a copier nested deeper than 64 levels every record whose components are
collections takes levels of the stack too: a chain of 3000 records, each in the list of the next one, with a few
`Copyable` objects between them overflows the default stack, the same chain without them does not. With the default
stack of a thread several hundred such levels fit. A deeper graph fails with a `ClonerException` whose
cause is the `StackOverflowError`; the cloner works afterwards. Clone such a graph in a thread with a larger stack:

```java
Thread thread = new Thread(null, () -> result.set(cloner.clone(graph)), "clone", 512L * 1024 * 1024);
thread.start();
thread.join();
```

## Recursive mode for diagnostics

The recursive mode copies an object while the objects which reference it are still being copied, so it knows the
whole path from the root. Use it to find where an uncopyable object sits in a large graph: the sequential and the
parallel mode name only the object which references it.

```text
sequential: Cannot copy java.lang.Thread in com.acme.Task ...
recursive:  Cannot copy java.lang.Thread in com.acme.Task in java.util.ArrayList in com.acme.Job ...
```

The stack of the recursive mode also follows the graph, which helps in a debugger. Deep graphs, e.g. long linked
lists, are too deep for the stack in this mode, see [Depth of the graph](#depth-of-the-graph).

## Parallel mode

```java
Cloner cloner = Cloners.builder()
    .executor(pool)   // implies CloningMode.PARALLEL
    .build();
```

The parallel mode is experimental and pays off on large graphs only: on graphs of small objects it is slower than the
sequential mode, the copy of every object costs more when threads share the graph. In the benchmark of the project
(`ParallelBenchmark`, JDK 25, 6 CPUs) it was 1.3 to 2.9 times slower on graphs of up to 20000 objects, and faster on
large graphs: 2.5 times with the common pool on a graph of 256000 objects, 1.2 times on a graph of large arrays.

Without an executor the parallel mode uses `ForkJoinPool.commonPool()`.

A thread copies the objects it creates itself, as the sequential mode does, and gives the older half of its work to
the other threads when they have nothing to do. The thread which calls `clone()` copies too: it does its own work
and the work which no thread of the executor has taken, and waits only for the work they have taken. So `clone()`
may be called from the threads of its own executor, also from the only thread of a pool of one.

If the thread which calls `clone()` is interrupted, `clone()` throws `ClonerException` with the
`InterruptedException` as the cause and keeps the interrupt flag, the clone is not returned.
If a copier fails in a thread of the executor, `clone()` throws the same exception as in the sequential mode.
After a failure or an interrupt the copy stops: no work starts, and the threads stop waiting for objects of other
threads. After a failure `clone()` throws when the threads of the executor have ended their work, so nothing copies
in the background afterwards; after an interrupt it throws at once, and a running copier finishes the object it
copies.

## Shared references and cycles

Every object of the graph is copied once: if two objects reference the same object, their clones reference the same
clone, and cycles are reproduced. Objects which create their clones from already copied values (records, immutable
collections, `Copyable`, single-phase custom copiers) need the clones of the values first. In a cycle such an object
is created after the one it needs; until then an object copied by its fields, a list or an array of the cycle waits
for it with an empty place. So a cycle is cloned if an object of it is copied by its fields or is a mutable collection:
an order whose lines are records with a reference to the order, also with `List.of()` or `Optional.of()` of the same
lines in it. A cycle in which every object needs another one ready is reported with a `ClonerException`, see
[Troubleshooting](troubleshooting.md).

A constructor of a record in a cycle may get a component which is not completely copied: a list which waits for a
record created later has an empty place or no elements at that moment. The clone is right if the constructor keeps the
component as it is. If it reads through it (validates the elements, computes a value from them), it may fail or
compute a wrong value: give such a record a copier. Outside of cycles the components are always complete.

## What depends on the mode

The modes and the traversal algorithms give equal clones, but they meet the objects in different orders, and three
things depend on it:

- **Cycles through your copiers.** A `Copyable` or a custom copier which has registered its clone and then asks for a
  value by `copy(value)` cannot wait: if the value is in a cycle with a record being created at that moment, the graph is
  refused with a `ClonerException` ("part of a reference cycle"). Whether it is, depends on the mode, on the order of the
  fields and on the nesting, in the parallel mode also on the timing of the threads. A `TwoPhaseObjectCopier` which gets
  the values by `copy(value, setter)` is not refused.
- **Components of records in cycles.** Which components are not complete when the constructor of a record in a cycle runs
  depends on the order too.
- **Constants of classes.** The constants of a class are shared from its first object on, a constant met earlier in the
  graph is copied, see [Constants of classes](configuration.md#constants-of-classes). Which of them comes first depends on
  the order. Name the class by `constants()` to share its constants always.
