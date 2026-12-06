---
title: "When to use a deep cloning library in Java"
description: "When a deep copy of Java objects is the right tool and when it is not: good fits, cases for immutable data, copy constructors or serialization, and how to use the cloner in production."
---

# When to use

A deep copy duplicates a whole object graph. That is the right tool for some problems and the wrong one for others;
this page tells which is which, and how to use the cloner in production code.

## Good fits

Use the cloner when code needs an independent copy of a mutable object graph which it does not want to copy by hand:

- **Snapshots and undo.** Keep the state before a change, return to it if the change fails or is undone.
- **Editing a copy.** A form, a draft or a wizard works with a copy; the original changes only when it is saved.
- **Defensive copies.** A cache or a service hands out copies, so callers cannot corrupt the shared state.
- **Isolation between threads.** Every thread or task gets its own instance of a mutable graph.
- **A new object from a template.** Copy an order with a new id, version and creation time, see
  [Values of fields](configuration.md#values-of-fields).
- **Tests.** Fixtures and test data: one reference object, a modified copy in every test; snapshots of the state
  before and after.
- **Branching state.** Simulations, games and solvers try variants on copies of the state.
- **Classes you do not own.** Objects of libraries and of the JDK, which have no copy constructors and are not
  `Serializable`.

## Not a good fit

| Situation                                                                                              | Use instead                                                                                     |
|--------------------------------------------------------------------------------------------------------|-------------------------------------------------------------------------------------------------|
| Immutable data: records and classes with immutable fields                                              | share the objects, a copy changes nothing                                                       |
| Large state changed in small steps                                                                     | persistent collections (Vavr, PCollections), which share the unchanged parts                    |
| One class you own with a few fields                                                                    | a copy constructor or a `copy()` method; or let the [build tools](build-tools.md) add one       |
| The copy must run the logic of the class: constructors, invariants checked in them, `readObject()`, `readResolve()` | an explicit copy method, or `SerializationUtils.clone()` of Apache Commons Lang; the cloner calls no constructors (except of records) |
| Data that leaves the JVM: stored, sent, cached out of process                                          | a serialization format (JSON, Protocol Buffers, Java serialization)                             |
| A restricted view of an object, e.g. without secrets                                                   | a mapping to a DTO: a clone has everything the original had, also passwords and keys in fields  |
| Live resources: threads, connections, open files, sockets                                              | nothing can copy them; share them or leave `null`, see [Limitations](limitations.md)            |
| Managed entities of JPA and Hibernate with lazy proxies                                                | detach and initialize them first, or map them to DTOs, see [Alternatives](alternatives.md#care-needed) |

## In production

Know what you depend on. The cloner is maintained by one author; the 2.x line started in December 2026 and changes
quickly, and what the cloner shares instead of copying has been extended in patch releases. The public API is checked
against the last release by every build, the behaviour on graphs of your types is not. So:

- **Pin the version** and read the
  [Changelog](https://github.com/sugar-cubes/sugar-cubes-cloner/blob/main/CHANGELOG.md), especially the sections
  "Changed", before an upgrade.
- **Wrap the cloner** behind an interface of your own, so it can be configured in one place and replaced:

    ```java
    public interface DeepCopier {

        <T> T copy(T original);

    }

    public final class ClonerDeepCopier implements DeepCopier {

        private final Cloner cloner = Cloners.builder()
            .typeAction(Predicates.subclass(Connection.class), CopyAction.ORIGINAL)
            .build();

        @Override
        public <T> T copy(T original) {
            return cloner.clone(original);
        }

    }
    ```

- **Test the graphs that matter**: that the parts which must be copied are copied and the parts which must be shared
  are shared (`assertNotSame` and `assertSame` on the clone and the original), so an upgrade which changes either
  fails a test, not production.
- **Build a cloner once** and keep it, keep the default toolset, decide for every
  `UncopyableObjectException` what the clone gets, see [Getting started](getting-started.md).
- **For the critical core** of a system, prefer a design which needs no deep copy: immutable models, records and
  explicit copy constructors remove most questions of copying.

Supported versions and how to report a vulnerability:
[Security policy](https://github.com/sugar-cubes/sugar-cubes-cloner/blob/main/SECURITY.md).
