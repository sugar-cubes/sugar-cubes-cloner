---
title: "Deep cloning on Java 8 to 28"
description: "How each Java version restricts deep cloning (strong encapsulation, Unsafe, ReflectionFactory, final fields) and how the cloner follows it."
---

# Java versions

The cloner runs on JDK 8 and newer. Every few releases the JDK restricts a mechanism which deep cloning relies on:
reflection into the JDK, `sun.misc.Unsafe`, `sun.reflect.ReflectionFactory`, the mutation of final fields. The
default toolset follows the restrictions by itself; this page tells what changes in which version, what you see and
which JVM options matter.

## Restrictions by version

| JDK  | Change of the JDK                                                                 | The cloner                                                                                  |
|------|-----------------------------------------------------------------------------------|---------------------------------------------------------------------------------------------|
| 8    | no modules                                                                        | generated copiers are anonymous classes of `Unsafe`                                         |
| 9    | modules (JEP 261), deep reflection into the JDK permitted by default              | opens the packages it needs, see [module opening](toolsets.md#closed-packages-of-the-jdk)  |
| 15   | hidden classes (JEP 371)                                                          | generated copiers are hidden classes in the nest of the copied class                        |
| 16   | the JDK strongly encapsulated by default (JEP 396); records (JEP 395)             | clones common graphs without `--add-opens`; records are created by their constructors       |
| 17   | `--illegal-access` removed (JEP 403), `Unsafe.defineAnonymousClass` removed       | nothing new                                                                                 |
| 23   | memory access of `sun.misc.Unsafe` deprecated for removal (JEP 471)               | nothing new                                                                                 |
| 24   | warnings about `Unsafe` memory access (JEP 498) and JNI (JEP 472); ClassFile API  | the JVM warns once about `Unsafe`; generated copiers are written by the ClassFile API      |
| 26   | warnings about the mutation of final fields by deep reflection (JEP 500)          | writes final fields by `Unsafe` in the default toolset, so no warning                        |
| 27   | nothing new for the cloner                                                        |                                                                                             |
| 28   | `ReflectionFactory` refuses classes which are not serializable (JDK-8393262)      | creates their instances by `Unsafe.allocateInstance()`, which the JDK keeps                |

28 is the early access build, its release is planned for March 2027.

### Value classes of JDK 28

With `--enable-preview` JDK 28 makes `Integer`, `Long`, `LocalDate`, `Optional` and other classes of the JDK value
classes (JEP 401), and an application may declare its own. The JVM may keep their values right in the fields of an
object, not as references. The cloner copies such fields, also the final ones and those with `null`, in every toolset
and without any other option: `sun.misc.Unsafe`, which would take the value for a reference, is not used for a field
whose type is a value class. Without `--enable-preview` nothing changes.

What is cloned and what is not:

- `Integer` and the other boxed values, `LocalDate` and the other immutable classes of `java.time` are shared, as
  without the preview; value records are created by their constructors, as all records.
- An object of another value class with fields is refused with an `UncopyableObjectException`: `Optional`,
  `OptionalInt`, `OptionalLong`, `OptionalDouble`, a value class of the application which is not a record. Only the
  constructor writes the fields of a value object, and the cloner does not know which one to call. So an object with a
  field of the type `Optional` is refused too.
- An object of an ordinary class which extends an abstract value class is cloned. The JVM lets nobody but the
  constructor write the fields of the abstract class, so the cloner writes them by the internal `Unsafe`, which it
  reaches by `sun.misc.Unsafe`, the agent or an opened package. Where the JVM denies the memory access of `Unsafe`,
  such an object is refused with an `UncopyableObjectException`, unless the JVM runs with the
  [agent](agent.md) or `--add-opens java.base/jdk.internal.misc=ALL-UNNAMED`; toolsets which write fields by reflection
  refuse it always.

Share such a type if its values may be shared, clear it, or give it a [copier](configuration.md#custom-copiers):

```java
Cloner cloner = Cloners.builder()
    .typeAction(OptionalInt.class, CopyAction.ORIGINAL)
    .copier(Optional.class, (ObjectCopier<Optional>)
        (optional, context) -> context.register(Optional.ofNullable(context.copyComplete(optional.orElse(null)))))
    .build();
```

Value classes are a preview: the support follows the early access builds and may change until they are final.

## Warnings

On JDK 24+ with the default toolset the JVM warns once:

```
WARNING: sun.misc.Unsafe::objectFieldOffset has been called by io.github.sugarcubes.cloner.unsafe.SunMiscUnsafeBridge
```

It is harmless. `--sun-misc-unsafe-memory-access=allow` silences it; the cloner then works as before.

On JDK 26+ a toolset which writes fields by reflection (`Toolsets.conservative()`, `Toolsets.reflection()`, or the
default toolset when `Unsafe` is denied) makes the JVM warn once about the first final field:

```
WARNING: Final field total in class com.acme.Order has been mutated reflectively by class
io.github.sugarcubes.cloner.fields.ReflectionFieldAdapterImpl in unnamed module @6d06d69c
```

`--enable-final-field-mutation=ALL-UNNAMED` (or `io.github.sugarcubes.cloner` if the cloner is a named module) allows
it and silences the warning. Classes with copy constructors from the [build tools](build-tools.md) write their final
fields in the constructor, the JVM does not check that, except a field whose value is created later: a reference back
in a cycle, a chain of more than 64 such objects, see [the copy constructor](build-tools.md#the-copy-constructor).

On JDK 24+ [Narcissus](https://github.com/toolfactory/narcissus) warns that it loads a native library unless the JVM
is started with `--enable-native-access=ALL-UNNAMED`.

## JVM options

The options which deny a mechanism now are the defaults of future JDKs. The cloner is tested with them.

| Option                                    | JDK  | The cloner                                                                       |
|-------------------------------------------|------|----------------------------------------------------------------------------------|
| `--sun-misc-unsafe-memory-access=deny`    | 24+  | the default toolset accesses fields by reflection, and with the agent by `VarHandle` too, and opens packages by the agent or Narcissus; `Toolsets.unsafe()` cannot be built |
| `--illegal-final-field-mutation=deny`     | 26+  | the default toolset writes final fields by `Unsafe`, or with the agent by `VarHandle`; a toolset with reflection alone fails on a final field and tells the remedies |
| `--enable-final-field-mutation=...`       | 26+  | reflection writes final fields again, those of the JDK only in packages opened by `--add-opens` |
| `--illegal-native-access=deny`            | 24+  | Narcissus cannot be loaded; the default toolset opens packages by `Unsafe`, and with `--sun-misc-unsafe-memory-access=deny` too by the agent only |
| `-Djdk.reflect.allowNonSerializableConstruction=true` | 28 | `ReflectionFactory` creates all classes again, until a later JDK ignores the property |

## Future JDKs

The JDK plans to deny the memory access of `Unsafe` and the mutation of final fields by default, and later to remove
the memory access methods of `Unsafe`. Then reflection is the only standard way to write a field, and a final field
only if the JVM allows it to the cloner. To be ready:

- add copy constructors to your classes with the [build tools](build-tools.md) or the
  [agent](agent.md): the cloner needs neither `Unsafe` nor reflection for them, except for the final fields whose
  values are created later (cycles, chains of more than 64 such objects), see
  [the copy constructor](build-tools.md#the-copy-constructor); a named module of classes enhanced by the build tools
  needs `requires static io.github.sugarcubes.cloner` if the JVM is started without the agent, as without `Unsafe`
  the cloner cannot make the module read it;
- or start the JVM with `--enable-final-field-mutation=ALL-UNNAMED`;
- for private fields of JDK classes start the JVM with the cloner agent
  (`-javaagent:/path/to/sugar-cubes-cloner.jar`) or open their packages by `--add-opens`. With the agent the cloner
  writes final fields too, of the JDK and of your classes, by `VarHandle`, which the JVM does not check.

## Tested versions

The build runs the tests of every module on the JDK of the module (8, 9, 16, 24) and on JDK 17, the tests of the
assembled multi-release jar on JDK 17 and 24, the tests without `--add-opens` on JDK 17, the tests of denied
mechanisms on JDK 25 (`Unsafe` and native access) and JDK 27 (the mutation of final fields, alone and with `Unsafe`
denied, without and with the agent). Separate jobs of the CI run the tests of the jar on JDK 11, 21 and 25 and on
OpenJ9 21, and the tests on the early access build of the next JDK, now 28, those of the newest layer also with
`--enable-preview`. `-PtestJdk=21` runs the tests on another JDK, see
[CONTRIBUTING](https://github.com/sugar-cubes/sugar-cubes-cloner/blob/main/CONTRIBUTING.md#tests).
