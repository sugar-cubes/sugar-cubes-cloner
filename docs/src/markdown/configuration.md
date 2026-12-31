---
title: "Configuring deep cloning: actions, policies, copiers"
description: "Configure deep cloning of Java objects: copy actions for types, fields and objects, policies, custom copiers, shared constants and singletons."
---

# Configuration

A cloner is configured by `Cloners.builder()`. Everything below can be combined.

## Copy actions

What the clone gets for an object, a type or a field is a `CopyAction`:

| Action     | The clone gets                                                                       |
|------------|--------------------------------------------------------------------------------------|
| `DEFAULT`  | a copy, unless the object is immutable or shared by default                          |
| `ORIGINAL` | the same object as the original                                                      |
| `CLEAR`    | `null`; a primitive field gets its default value, `0` or `false`                     |

Clones are created without constructors, so field initializers do not run: a cleared field gets the default value of
its type, not the value of its initializer. To give a field another value, see [Values of fields](#values-of-fields).

`DEFAULT` set for one class, field or object is an exception from a wider rule: from a predicate, from the annotations
`@TypePolicy` and `@FieldPolicy`, from the shallow mode of the class which declares the field, and for an object from the
action of its class:

```java
Cloner cloner = Cloners.builder()
    // all plugins are shared except this one, which is copied
    .typeAction(Predicates.subclass(Plugin.class), CopyAction.ORIGINAL)
    .typeAction(CounterPlugin.class, CopyAction.DEFAULT)
    .build();
```

For a predicate `DEFAULT` has no effect.

## Types

```java
Cloner cloner = Cloners.builder()
    // instances of a type and of its subtypes are shared
    .typeAction(Predicates.subclass(Connection.class), CopyAction.ORIGINAL)
    // instances of exactly this class are replaced with null
    .typeAction(Cache.class, CopyAction.CLEAR)
    // by class name, e.g. for optional dependencies
    .typeAction("com.zaxxer.hikari.HikariDataSource", CopyAction.ORIGINAL)
    .build();
```

`typeAction(Class, ...)` applies to the class only, not to its subclasses: use `Predicates.subclass()` for a hierarchy.
`typeAction(String, ...)` matches the class by its name in any class loader, without loading it: an absent class is
not an error.

A class gets one setting: an action, a [copier](#custom-copiers) or the [shallow mode](#shallow-mode-of-a-type). A
second one for the same class fails with `IllegalArgumentException`, whatever the order of the calls. Predicates and
policies are not checked against it: they match classes the builder does not know.

## Fields

```java
Cloner cloner = Cloners.builder()
    // one field
    .fieldAction(Order.class, "cachedTotal", CopyAction.CLEAR)
    // all transient fields
    .fieldAction(field -> Modifier.isTransient(field.getModifiers()), CopyAction.CLEAR)
    // fields with an annotation
    .fieldAction(Predicates.annotatedWith(Transient.class), CopyAction.CLEAR)
    .build();
```

Field actions apply to the components of records too: the canonical constructor gets the value the action gives.

Predicates and policies are not asked about the fields declared by classes of the JDK: the collections keep their
content in transient fields, and clearing all transient fields must not empty them. A setting of one field
(`fieldAction(Throwable.class, "stackTrace", ...)`) applies to any class.

## Values of fields

A field can get a value of your choice instead of the copy of the original value. The supplier is called for every
clone, so mutable values are not shared between clones:

```java
Cloner cloner = Cloners.builder()
    // a new entity: no id, the first version, created now
    .fieldValue(Predicates.annotatedWith(Id.class), () -> null)
    .fieldValue(Order.class, "version", () -> 0)    // 0L for a long field
    .fieldValue(Order.class, "createdAt", Instant::now)
    // every clone gets its own empty list
    .fieldValue(Order.class, "lines", ArrayList::new)
    .build();
```

A value has priority over the actions and policies of the field. A value has exactly the type of the field: a
primitive field takes the boxed value of its own type, `0L` and not `0` for a `long`. A value which does not fit the
field fails cloning with a `ClonerException`. Values apply to the components of records too.

## Objects

```java
Cloner cloner = Cloners.builder()
    // this very object is shared
    .objectAction(Currency.getInstance("EUR"), CopyAction.ORIGINAL)
    // the same, shorter
    .singleton(DEFAULT_SETTINGS)
    // the clone of this object is given
    .clone(originalCustomer, preparedCustomer)
    .build();
```

A setting of an object has priority over the setting of its type. The predefined clone is used also for an object
which its type shares or clears, a `String` or an instance of a type with `CopyAction.ORIGINAL`: in fields, in arrays
and in collections. An object gets one setting: an action, a predefined clone or `singleton()`. A second one fails
with `IllegalArgumentException`.

Give a predefined clone only for an object whose clone does not occur in the graph itself. If a map has both the
original and its predefined clone as keys, the copy has two equal keys, of which a lookup finds one, or one entry less;
a set gets equal elements or loses one. The cloner does not check it. To change the value of one field use
`fieldValue()`.

Object actions and object policies are asked for every copied object, which slows cloning down; prefer type and field
actions. `singleton()` and `clone()` cost nothing per object, unless the type of the object is shared or cleared
otherwise: then the objects of that class are looked up one by one.

## Enums

The constants of an enum are values, as `int` is: a clone always references the same constants, in fields, arrays,
collections and records. How an enum is copied cannot be set:

- `clone(Color.RED, Color.BLUE)`, `copier(Color.class, ...)`, `shallow(Color.class)` and the action `CLEAR` for
  `Color.class` or `Color.RED` fail in the builder with `IllegalArgumentException`. `CLEAR` for the name of an enum
  fails when the cloner meets the enum;
- the actions `ORIGINAL` and `DEFAULT` and `singleton(Color.RED)` are accepted: they share the constants too;
- the policies and the predicates of types and objects are not asked about enums, and the annotations `@TypePolicy` and
  `@TypeCopier` have no effect on them.

A field which holds a constant is set as any other field:

```java
Cloner cloner = Cloners.builder()
    .fieldValue(Order.class, "status", () -> Status.NEW)
    .fieldAction(Order.class, "previousStatus", CopyAction.CLEAR)
    .build();
```

## Constants of classes

A class often keeps the default value of a field in a constant and compares the field with it by identity:

```java
class Report {
    static final Format DEFAULT_FORMAT = new Format();
    Format format = DEFAULT_FORMAT;

    boolean customized() {
        return format != DEFAULT_FORMAT;
    }
}
```

A copy of the constant would make the clone `customized()`. So the constants of a class are shared: before the first
`Report` is copied, the values of the `static final` reference fields of `Report` and its superclasses become
singletons, and every reference to them in the graph, not only from `Report`, references the original. The constants
of an outer class are not taken with those of a class nested in it: name the outer class by `constants()` if its
nested classes use its private constants. The classes of the JDK are no exception: their sentinels and canonical
instances (`TreeSet.PRESENT`, `EnumMap.NULL`, `Proxy.NO_PROXY`, `JapaneseEra.HEISEI`) are compared by identity too,
and they are shared whatever `sharedConstants()` says. Arrays and the
immutable collections of the JDK (`List.of()`, `Set.of()`, `Map.of()`) are constants together with their elements, a
table of constants:

```java
private static final Object[] PRESETS = {List.of(1), Set.of(1, 2)};   // obj == PRESETS[0] holds in the clone
```

Not constants: values shared anyway (immutable values, enums, empty arrays, loggers, ...), values whose copying is
configured (an action of the type or of the object, a copier of the type, `clone()`), collections and maps which may
change (caches, registries; an unmodifiable view is a constant, its elements are not), static fields which are not
final.

The object given to `clone()` is copied even if it is a constant, so a constant can serve as a template, and the
references to it in the graph lead to the copy. Only what the builder names as shared (`singleton()`, `constants()`,
the action `ORIGINAL`) and the constants of the JDK are returned as they are:

```java
Settings mine = Cloners.clone(Settings.DEFAULTS);   // mine != Settings.DEFAULTS
```

So a class whose fixed set of instances is compared by identity, like an enum written by hand, needs an action, a
copy of one of them given to `clone()` is one more instance.

A constant met before the first object of its class is copied, and so are the references to it later in the same
call: the graph keeps one clone per original. Name the class to share its constants from the start, also of a class
whose objects are never copied, e.g. a holder of constants:

```java
Cloner cloner = Cloners.builder()
    // the constants of the classes, read when the cloner is built
    .constants(Defaults.class, Presets.class)
    // the value of one static field, e.g. a private constant of a library class
    .singleton(LibraryType.class, "DEFAULT")
    // the constants of your classes are copied as other values
    .sharedConstants(false)
    .build();
```

A generated copier reads the constants of its class directly; otherwise the toolset reads them (`Unsafe`, var
handles, Narcissus, or the reflection if the package is open to the cloner), a field it cannot read is skipped. The
constants are read once, except in a static initializer: a class which copies its objects there has not set all its
constants yet, so a copy made in a static initializer shares the constants set by then, and the next copies read them
again.

## Policies

Actions are shortcuts for policies: functions from a type, a field or an object to an action. A policy decides
everything at once:

```java
Cloner cloner = Cloners.builder()
    .typePolicy(type -> type.getName().startsWith("com.acme.cache.") ? CopyAction.CLEAR : CopyAction.DEFAULT)
    .fieldPolicy(CopyPolicy.original())   // a shallow clone: the fields of your classes reference the original values
    .build();
```

A policy returns `CopyAction.DEFAULT` for the cases it does not decide. The builder asks the policy first, then the
actions, then the annotations below. A policy which returns `null`, e.g. `map::get`, makes cloning fail: use
`key -> map.getOrDefault(key, CopyAction.DEFAULT)`.

## Annotations

Classes can carry their own rules:

```java
@TypePolicy(CopyAction.ORIGINAL)
public class Settings { ... }

@TypePolicy(value = CopyAction.CLEAR, applyToSubtypes = true)
public abstract class Session { ... }   // also an interface: its implementations

public class Order {

    @FieldPolicy(CopyAction.CLEAR)
    private transient BigDecimal cachedTotal;

}

@TypeCopier(MoneyCopier.class)
public final class Money { ... }
```

`@FieldPolicy` on a class applies to all fields declared by the class. The configuration of the builder takes
precedence over annotations, annotations take precedence over the defaults.

## Shallow mode of a type

```java
Cloner cloner = Cloners.builder()
    .shallow(Snapshot.class)
    .build();
```

Instances of `Snapshot` are copied, but their fields reference the same values as the original. For an array type,
e.g. `shallow(Order[].class)`, the arrays of exactly that type are copied and their elements are shared.

## Custom copiers

A copier creates the clone of an object of its type itself:

```java
public class MoneyCopier implements ObjectCopier<Money> {

    @Override
    public Money copy(Money original, CopyContext context) throws Exception {
        // register the clone before copying anything which may refer back to it
        Money clone = context.register(new Money(original.getAmount(), original.getCurrency()));
        return clone;
    }

}

Cloner cloner = Cloners.builder()
    .copier(Money.class, new MoneyCopier())
    .build();
```

A copier must call `context.register(clone)` exactly once. `context.copy(value)` clones referenced objects.

Let the exceptions of the context pass. A copier may catch one only if the failure leaves no clone incomplete, e.g. a
`Thread` is refused. If the clone of an object is registered and could not be filled, another object may reference it,
so `clone()` throws the failure at its end though the copier has caught it. For a value which cannot be copied set an
action, or clone the value by another `Cloner` and catch the failure of that one.

For objects which may be part of reference cycles extend `TwoPhaseObjectCopier`: `allocate()` creates an empty clone,
`deepCopy()` fills it later, when referenced objects may be still in progress. In `deepCopy()` prefer
`context.copy(value, clone -> ...)`: it calls the setter at once or when the clone of the value exists, while
`context.copy(value)` fails if the value is a record being created in the same cycle.

A class can also copy itself by implementing `Copyable`:

```java
public class Matrix implements Copyable<Matrix> {

    private final double[][] cells;

    @Override
    public Matrix copy(CopyContext context) {
        // clone() of a double[][] would share the rows
        double[][] rows = new double[cells.length][];
        for (int i = 0; i < rows.length; i++) {
            rows[i] = cells[i].clone();
        }
        return context.register(new Matrix(rows));
    }

}
```

## Toolset and modes

`toolset(Toolset)` chooses how objects are created and fields are accessed, see [Toolsets](toolsets.md);
`mode()`, `traversalAlgorithm()` and `executor()` choose how the graph is traversed, see [Modes](modes.md);
`generatedCopiers(boolean)` and `copyConstructors(boolean)` switch the fast paths, see
[Performance](performance.md).
