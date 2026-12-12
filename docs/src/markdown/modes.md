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
| `PARALLEL`             | experimental, not recommended: the objects are copied by the tasks of an executor        |

In the sequential mode the traversal algorithm is `DEPTH_FIRST` (default) or `BREADTH_FIRST`; it changes the order
of copying, not the result.

## Depth of the graph

Objects copied by their fields and rebuilt collections may be nested to any depth in the sequential and the parallel
modes. So may records, immutable collections (`List.of()`) and capturing lambdas, in every mode, nested in each other
or through lists and objects copied by their fields, e.g. a linked list made of records, or a record whose list holds
the next record: such an object needs its components complete before its constructor runs, and beyond a depth of 64
the cloner creates the nested ones from frames in the heap, not by recursion.

What still takes a level of the stack per object: `Copyable` objects and single-phase custom copiers nested in each
other, because they are code which calls the context itself, and every level of a graph in the recursive mode. With
the default stack of a thread several hundred such levels fit. A deeper graph fails with a `ClonerException` whose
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

The parallel mode is experimental and not recommended: it is slower than the sequential mode on graphs of small
objects of any size: a task per object costs more than the copy of a small object. In the benchmark of the project
(`ParallelBenchmark`, JDK 25, 6 CPUs) it was 1.1 to 9 times slower with the common pool and 4 to 14 times slower with
a fixed pool, also on a graph of 256000 objects; it was faster, by 15-22 %, only on a graph of large arrays.

Without an executor the parallel mode uses `ForkJoinPool.commonPool()`.

`clone()` waits for the tasks: if its thread is interrupted, it throws `ClonerException` with the
`InterruptedException` as the cause and keeps the interrupt flag, the clone is not returned.
If a copier fails in a thread of the executor, `clone()` throws the same exception as in the sequential mode.
After a failure or an interrupt the copy stops: the tasks which have not started are not run, and the running ones
stop waiting for objects of other threads. After a failure `clone()` throws when the running tasks have ended, so
nothing copies in the background afterwards; after an interrupt it throws at once, and a running copier finishes the
object it copies.

Do not call `clone()` of a parallel cloner from the threads of its own bounded executor, e.g. a fixed pool: when
every thread of the pool is such a caller (the only thread of a pool of one), the tasks wait for a thread and the
threads wait for the tasks, so `clone()` never returns. A `ForkJoinPool`, also the common pool, runs the tasks of a
thread which waits for them.

## Shared references and cycles

Every object of the graph is copied once: if two objects reference the same object, their clones reference the same
clone, and cycles are reproduced. Objects which create their clones from already copied values (records, `Copyable`,
single-phase custom copiers) cannot be completed while an object they wait for waits for them; the cloner reports such
cycles with a `ClonerException`, see [Troubleshooting](troubleshooting.md).
