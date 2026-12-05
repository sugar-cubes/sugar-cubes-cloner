# Changelog

## [2.3.0] - 2026-12-05

_Clones share the constants of classes and fonts; cloners without configuration share their copiers, so `Cloners.clone()` is up to 20 times faster._

### Changed

- Share the [constants of classes](https://sugar-cubes.github.io/sugar-cubes-cloner/configuration/#constants-of-classes): objects kept in `static final` fields of the class of a copied object and of its superclasses (not of the JDK), with the elements of their arrays and immutable collections, from the first object of the class on; e.g. the `DEFAULT` instance in a companion object of Kotlin is not copied any more. `sharedConstants(false)` copies them as before ([`fa96044`](https://github.com/sugar-cubes/sugar-cubes-cloner/commit/fa96044), [`bd212cb`](https://github.com/sugar-cubes/sugar-cubes-cloner/commit/bd212cb)) (Maxim Butov)
- Share the copiers of the cloners which copy by default (no actions, policies, copiers, values of fields or shallow types, the default toolset), kept in the classes and unloaded with them: `Cloners.clone()` and `Cloners.defaults()` no longer create copiers on every call, a small object is cloned up to 20 times faster; `Toolsets.defaults()` returns one toolset per JVM ([`c805a47`](https://github.com/sugar-cubes/sugar-cubes-cloner/commit/c805a47)) (Maxim Butov)

### Added

- Name constants and singletons of classes in the builder: `constants(Class...)` shares the constants of the classes, also of classes of the JDK, `singleton(Class, String)` the value of a static field ([`fa96044`](https://github.com/sugar-cubes/sugar-cubes-cloner/commit/fa96044), [`bd212cb`](https://github.com/sugar-cubes/sugar-cubes-cloner/commit/bd212cb)) (Maxim Butov)

### Fixed

- Share fonts (`java.awt.Font` and its subclasses): a font used for text refers to the font of the platform, which keeps its glyphs by soft references, so cloning the font or an object holding it (a style, a Swing component) failed with `UncopyableObjectException` ([`e6f195b`](https://github.com/sugar-cubes/sugar-cubes-cloner/commit/e6f195b)) (Maxim Butov)

## [2.2.2] - 2026-12-04

_JDBC connections are not copied; resource bundles, arenas of native memory, canonical constants and empty arrays are shared; clones of throwables keep their stack traces, collections rebuilt by the cloner keep their iterators working, immutable collections of different sizes and type predicates which agree no longer fail._

### Added

- Document the [limitations](https://sugar-cubes.github.io/sugar-cubes-cloner/limitations/) of the cloner: what is not copied, what is shared, what the cloner cannot detect, objects of frameworks ([`97bc040`](https://github.com/sugar-cubes/sugar-cubes-cloner/commit/97bc040)) (Maxim Butov)

### Fixed

- Copy immutable collections (`List.of()`, `Set.of()`, `Map.of()`) of one class and different sizes in one graph: a collection longer than the first one copied failed with `ArrayIndexOutOfBoundsException`, e.g. in the metadata of Hibernate and of the CDI container of Quarkus ([`3827311`](https://github.com/sugar-cubes/sugar-cubes-cloner/commit/3827311)) (Maxim Butov)
- Accept type predicates which match the same type with the same action, e.g. a proxy shared both as a proxy and as an `EntityManager`; only different actions fail with `Multiple actions found` ([`c7967ab`](https://github.com/sugar-cubes/sugar-cubes-cloner/commit/c7967ab)) (Maxim Butov)
- Fail with `UncopyableObjectException` on JDBC connections, statements and result sets (`Connection`, `Statement`, `ResultSet`, `PooledConnection`, not `RowSet`): a copy worked in the session of the original, a copy of a SQLite connection freed the same native database again and crashed the JVM, a copy of an HSQLDB connection in memory copied the whole database ([`baad769`](https://github.com/sugar-cubes/sugar-cubes-cloner/commit/baad769)) (Maxim Butov)
- Share `ResourceBundle`, cached by the JDK, instead of failing on the reference in its cache key, e.g. in a `CachedRowSet` ([`40500ee`](https://github.com/sugar-cubes/sugar-cubes-cloner/commit/40500ee)) (Maxim Butov)
- Share arenas of native memory, the scopes of memory segments, linkers and symbol lookups: a copy of an arena freed the memory of the original again and crashed the JVM with a double free; a copied native segment is a view of the same memory, a heap segment is copied with its array ([`feb695a`](https://github.com/sugar-cubes/sugar-cubes-cloner/commit/feb695a)) (Maxim Butov)
- Share `ScopedValue` keys, file systems and their providers, packages, call sites, `ThreadLocalRandom`, security providers, protection domains and the managed beans of the platform instead of copying them ([`72d6a3f`](https://github.com/sugar-cubes/sugar-cubes-cloner/commit/72d6a3f)) (Maxim Butov)
- Share constants compared by identity: `TextAttribute`, `Format.Field`, `Character.UnicodeBlock`, `ByteOrder`, keys and values of `RenderingHints`, `StyleConstants`, HTML and CSS attributes of Swing, print attributes, logging `Level`s; a clone did not find its rendering hints or the attributes of an `AttributedString` ([`b07d795`](https://github.com/sugar-cubes/sugar-cubes-cloner/commit/b07d795)) (Maxim Butov)
- Copy `CompactNumberFormat`, which failed with `ClonerException` on its `DigitList` ([`92bd9d2`](https://github.com/sugar-cubes/sugar-cubes-cloner/commit/92bd9d2)) (Maxim Butov)
- Give a collection rebuilt by the cloner the modification counter of the original: a sub list or an iterator copied with it failed with `ConcurrentModificationException` ([`c0f8491`](https://github.com/sugar-cubes/sugar-cubes-cloner/commit/c0f8491)) (Maxim Butov)
- Share arrays of no elements: a clone of a throwable whose stack trace was not asked for yet had an empty stack trace, because the empty marker array of the JDK was copied ([`b529039`](https://github.com/sugar-cubes/sugar-cubes-cloner/commit/b529039)) (Maxim Butov)

## [2.2.1] - 2026-12-04

_A cloner which a graph keeps, loggers and secure random generators are shared, futures are not copied._

### Fixed

- Share the objects of the cloner (cloners, toolsets, copiers, policies) instead of copying them: a cloner which copied a graph with itself, e.g. kept by a service of the graph, failed with `ArrayIndexOutOfBoundsException` ([`9dce423`](https://github.com/sugar-cubes/sugar-cubes-cloner/commit/9dce423), [`78c2b76`](https://github.com/sugar-cubes/sugar-cubes-cloner/commit/78c2b76)) (Maxim Butov)
- Share loggers of `java.util.logging`, `System.Logger`, SLF4J, Log4j, Commons Logging and JBoss Logging: a copy of a logger was not configured, a logger of `java.util.logging` failed with `UncopyableObjectException` ([`9dce423`](https://github.com/sugar-cubes/sugar-cubes-cloner/commit/9dce423)) (Maxim Butov)
- Share `SecureRandom`, whose copy repeated the numbers of the original, and `Unsafe` and var handles, which were copied as other instances ([`9dce423`](https://github.com/sugar-cubes/sugar-cubes-cloner/commit/9dce423)) (Maxim Butov)
- Fail with `UncopyableObjectException` on `Future` and `CompletionStage` (`CompletableFuture`, `FutureTask`) as on the futures of Scala, instead of a copy which never completes ([`59617c8`](https://github.com/sugar-cubes/sugar-cubes-cloner/commit/59617c8)) (Maxim Butov)

## [2.2.0] - 2026-12-02

_The agent adds copy constructors when classes are loaded, the cloner works on JDK 26 and 28 without warnings and with their restrictions._

### Changed

- Change class files in the build tools by the code of the cloner, with the ClassFile API of the JVM on JDK 24+ if the cloner is on the classpath of the compilation, by ASM otherwise; `asm-commons` is not needed any more ([`1feb946`](https://github.com/sugar-cubes/sugar-cubes-cloner/commit/1feb946), [`24e774d`](https://github.com/sugar-cubes/sugar-cubes-cloner/commit/24e774d)) (Maxim Butov)

### Added

- Add copy constructors to the classes listed in `META-INF/sugar-cubes-cloner/copy-constructors` when they are loaded, if the cloner is started as an agent with the JVM ([`95541a8`](https://github.com/sugar-cubes/sugar-cubes-cloner/commit/95541a8)) (Maxim Butov)
- Describe the restrictions of every Java version, the agent and the JVM languages on their own pages, add `llms.txt` for AI agents ([`ad2cf5a`](https://github.com/sugar-cubes/sugar-cubes-cloner/commit/ad2cf5a), [`777d14f`](https://github.com/sugar-cubes/sugar-cubes-cloner/commit/777d14f), [`5539e99`](https://github.com/sugar-cubes/sugar-cubes-cloner/commit/5539e99)) (Maxim Butov)

### Fixed

- Create instances of classes which are not serializable on JDK 28, whose `ReflectionFactory` refuses them: by `Unsafe.allocateInstance()` in the profiles `conservative()`, `reflection()` and `narcissus()` ([`c2f035d`](https://github.com/sugar-cubes/sugar-cubes-cloner/commit/c2f035d)) (Maxim Butov)
- Write final fields in generated copiers without deep reflection on JDK 26+: no warning of JEP 500, and the copiers are generated with `--illegal-final-field-mutation=deny` ([`1596bae`](https://github.com/sugar-cubes/sugar-cubes-cloner/commit/1596bae)) (Maxim Butov)
- Read final fields made accessible by Narcissus on JDK 26+ with the mutation of final fields denied ([`151ede6`](https://github.com/sugar-cubes/sugar-cubes-cloner/commit/151ede6)) (Maxim Butov)
- Explain a final field write denied by the JVM and denied `Unsafe` memory access, with the remedies, instead of advising to open packages ([`806264a`](https://github.com/sugar-cubes/sugar-cubes-cloner/commit/806264a)) (Maxim Butov)

## [2.1.0] - 2026-12-01

_Classes of Kotlin, Scala and Groovy are cloned and enhanced at build time, the build tools work in Maven 3.0+ and Gradle 4.9+._

### Changed

- Copy capturing lambdas from the copies of the captured values, as records, instead of sharing them with the captured objects of the original; lambdas capturing nothing are still shared. A lambda whose captured values cannot be read (a closed package) and an instance of another hidden class with state fail with `UncopyableObjectException` unless `CopyAction.ORIGINAL` shares them ([`aaeb5ff`](https://github.com/sugar-cubes/sugar-cubes-cloner/commit/aaeb5ff)) (Maxim Butov)
- Share Kotlin objects and companion objects, Scala objects (`Nil`, `None`), Scala 3 enum cases and Groovy metaclasses instead of copying them: these languages compare them by identity ([`88c87ff`](https://github.com/sugar-cubes/sugar-cubes-cloner/commit/88c87ff), [`281dbbe`](https://github.com/sugar-cubes/sugar-cubes-cloner/commit/281dbbe)) (Maxim Butov)
- Fail with `UncopyableObjectException` on `kotlinx.coroutines.Job` and `scala.concurrent.Future`: their copies never complete ([`88c87ff`](https://github.com/sugar-cubes/sugar-cubes-cloner/commit/88c87ff), [`281dbbe`](https://github.com/sugar-cubes/sugar-cubes-cloner/commit/281dbbe)) (Maxim Butov)

### Added

- Enhance the classes compiled by Kotlin, Scala and Groovy in the Gradle plugin ([`7d246ac`](https://github.com/sugar-cubes/sugar-cubes-cloner/commit/7d246ac), [`672d0a6`](https://github.com/sugar-cubes/sugar-cubes-cloner/commit/672d0a6)) (Maxim Butov)
- Support Maven 3.0+ including Maven 4 and Gradle 4.9+ in the build tools ([`672d0a6`](https://github.com/sugar-cubes/sugar-cubes-cloner/commit/672d0a6)) (Maxim Butov)
- Give no copy constructors to the classes which the cloner never copies: singletons of Kotlin and Scala, Kotlin file facades, synthetic classes, coroutine jobs and Scala futures ([`d46f204`](https://github.com/sugar-cubes/sugar-cubes-cloner/commit/d46f204), [`672d0a6`](https://github.com/sugar-cubes/sugar-cubes-cloner/commit/672d0a6)) (Maxim Butov)
- Describe Kotlin, Scala and Groovy support in the documentation ([`91ae572`](https://github.com/sugar-cubes/sugar-cubes-cloner/commit/91ae572), [`b3b3421`](https://github.com/sugar-cubes/sugar-cubes-cloner/commit/b3b3421)) (Maxim Butov)

### Fixed

- Keep the references copied by other threads in the parallel mode: a generated copier could overwrite a field already set by another thread with `null` ([`8e4812a`](https://github.com/sugar-cubes/sugar-cubes-cloner/commit/8e4812a)) (Maxim Butov)
- Load the Gradle plugin in Gradle versions (e.g. 7.0, 8.3) which failed to read the Java 24 classes of the cloner jar: the build tools no longer depend on the cloner ([`672d0a6`](https://github.com/sugar-cubes/sugar-cubes-cloner/commit/672d0a6)) (Maxim Butov)
- Skip class files of Java versions newer than the bytecode library knows with a warning instead of failing the build ([`e005279`](https://github.com/sugar-cubes/sugar-cubes-cloner/commit/e005279)) (Maxim Butov)

## [2.0.0] - 2026-12-01

_A redesign: the implementation is hidden behind the exported packages `io.github.sugarcubes.cloner` and `io.github.sugarcubes.cloner.spi`, the low-level mechanisms form a toolset chosen for the running JVM, copiers are generated at runtime or at build time._

### Changed

- **Breaking:** export only `io.github.sugarcubes.cloner` and `io.github.sugarcubes.cloner.spi`, move the implementation to internal packages ([`f34cdac`](https://github.com/sugar-cubes/sugar-cubes-cloner/commit/f34cdac), [`d84221d`](https://github.com/sugar-cubes/sugar-cubes-cloner/commit/d84221d), [`2c7ca7b`](https://github.com/sugar-cubes/sugar-cubes-cloner/commit/2c7ca7b), [`f187ff0`](https://github.com/sugar-cubes/sugar-cubes-cloner/commit/f187ff0)) (Maxim Butov)
- **Breaking:** rename `Cloners.reflection()` to `Cloners.defaults()` and `Cloners.reflectionClone()` to `Cloners.clone()` ([`f9c96db`](https://github.com/sugar-cubes/sugar-cubes-cloner/commit/f9c96db)) (Maxim Butov)
- **Breaking:** replace `objectFactoryProvider()`, `fieldCopierFactory()` and `unsafe()` of the builder with `toolset(Toolset)`: allocation, field access and module opening ([`3c77e0c`](https://github.com/sugar-cubes/sugar-cubes-cloner/commit/3c77e0c), [`193ccba`](https://github.com/sugar-cubes/sugar-cubes-cloner/commit/193ccba), [`224a7eb`](https://github.com/sugar-cubes/sugar-cubes-cloner/commit/224a7eb), [`e9d8160`](https://github.com/sugar-cubes/sugar-cubes-cloner/commit/e9d8160)) (Maxim Butov)
- **Breaking:** choose the default toolset by the running JVM: `Unsafe` field access unless its memory access is denied, `Unsafe` or `ReflectionFactory` allocation, module opening by the agent, `Unsafe` or Narcissus; on JDK 24+ the JVM warns about `sun.misc.Unsafe` ([`7e2e9d8`](https://github.com/sugar-cubes/sugar-cubes-cloner/commit/7e2e9d8)) (Maxim Butov)
- **Breaking:** fail with `UncopyableObjectException` on threads, references, open files, sockets, channels, processes, timers and executors unless a copy action is chosen for them; share `ThreadLocal`, `ClassValue` and `ProcessHandle` ([`27dcf64`](https://github.com/sugar-cubes/sugar-cubes-cloner/commit/27dcf64)) (Maxim Butov)
- **Breaking:** create instances without constructors by `sun.reflect.ReflectionFactory`, call constructors only as an explicit fallback ([`460d7be`](https://github.com/sugar-cubes/sugar-cubes-cloner/commit/460d7be), [`7b69701`](https://github.com/sugar-cubes/sugar-cubes-cloner/commit/7b69701)) (Maxim Butov)
- **Breaking:** rename `CopyAction.NULL` to `CopyAction.CLEAR`, which also clears primitive fields to `0` or `false` ([`f7ff069`](https://github.com/sugar-cubes/sugar-cubes-cloner/commit/f7ff069)) (Maxim Butov)
- **Breaking:** apply field actions to the components of records ([`f7ff069`](https://github.com/sugar-cubes/sugar-cubes-cloner/commit/f7ff069)) (Maxim Butov)
- Copy lambdas and instances of hidden classes by reference ([`582034b`](https://github.com/sugar-cubes/sugar-cubes-cloner/commit/582034b)) (Maxim Butov)
- Clone records in reference cycles, copy record components completely ([`ef3e4dc`](https://github.com/sugar-cubes/sugar-cubes-cloner/commit/ef3e4dc), [`33a7d8a`](https://github.com/sugar-cubes/sugar-cubes-cloner/commit/33a7d8a)) (Maxim Butov)
- Speed up copying: identity maps with open addressing, smaller slots, fewer allocations per object, values of immutable final types copied as is ([`a352153`](https://github.com/sugar-cubes/sugar-cubes-cloner/commit/a352153), [`f98b239`](https://github.com/sugar-cubes/sugar-cubes-cloner/commit/f98b239), [`6f6f0aa`](https://github.com/sugar-cubes/sugar-cubes-cloner/commit/6f6f0aa), [`078d586`](https://github.com/sugar-cubes/sugar-cubes-cloner/commit/078d586), [`943b8d1`](https://github.com/sugar-cubes/sugar-cubes-cloner/commit/943b8d1), [`18cc9b3`](https://github.com/sugar-cubes/sugar-cubes-cloner/commit/18cc9b3), [`92d2bbb`](https://github.com/sugar-cubes/sugar-cubes-cloner/commit/92d2bbb), [`a9e4e7a`](https://github.com/sugar-cubes/sugar-cubes-cloner/commit/a9e4e7a), [`4b65f31`](https://github.com/sugar-cubes/sugar-cubes-cloner/commit/4b65f31)) (Maxim Butov)

### Added

- Add `Toolset` with the profiles of `Toolsets` (`defaults()`, `conservative()`, `reflection()`, `unsafe()`, `narcissus()`) and `ToolsetBuilder` ([`224a7eb`](https://github.com/sugar-cubes/sugar-cubes-cloner/commit/224a7eb), [`e9d8160`](https://github.com/sugar-cubes/sugar-cubes-cloner/commit/e9d8160), [`155a928`](https://github.com/sugar-cubes/sugar-cubes-cloner/commit/155a928)) (Maxim Butov)
- Add module opening by `Unsafe`, by Narcissus and by the cloner agent (`ModuleOpening`), working on JDK 26 ([`0d949ea`](https://github.com/sugar-cubes/sugar-cubes-cloner/commit/0d949ea), [`d972ce6`](https://github.com/sugar-cubes/sugar-cubes-cloner/commit/d972ce6)) (Maxim Butov)
- Add generated copiers, enabled by default (`generatedCopiers(boolean)`): hidden classes on JDK 15+, anonymous classes on JDK 8-14, written by the ClassFile API on JDK 24+ or by ASM ([`c36497d`](https://github.com/sugar-cubes/sugar-cubes-cloner/commit/c36497d), [`a6ab15b`](https://github.com/sugar-cubes/sugar-cubes-cloner/commit/a6ab15b), [`615f9c3`](https://github.com/sugar-cubes/sugar-cubes-cloner/commit/615f9c3), [`9d8a61e`](https://github.com/sugar-cubes/sugar-cubes-cloner/commit/9d8a61e), [`ff1bf09`](https://github.com/sugar-cubes/sugar-cubes-cloner/commit/ff1bf09), [`98ac3bc`](https://github.com/sugar-cubes/sugar-cubes-cloner/commit/98ac3bc)) (Maxim Butov)
- Clone classes by copy constructors added at build time (`copyConstructors(boolean)`) ([`d368870`](https://github.com/sugar-cubes/sugar-cubes-cloner/commit/d368870)) (Maxim Butov)
- Add the module `sugar-cubes-cloner-tools`: an annotation processor, a Maven plugin and the Gradle plugin `io.github.sugar-cubes.cloner` which add copy constructors ([`c0d8467`](https://github.com/sugar-cubes/sugar-cubes-cloner/commit/c0d8467), [`45a7f47`](https://github.com/sugar-cubes/sugar-cubes-cloner/commit/45a7f47), [`cfda379`](https://github.com/sugar-cubes/sugar-cubes-cloner/commit/cfda379)) (Maxim Butov)
- Add values of fields: `fieldValue()` of the builder gives a field the value of a supplier in every clone ([`f7ff069`](https://github.com/sugar-cubes/sugar-cubes-cloner/commit/f7ff069)) (Maxim Butov)
- Clone common object graphs on JDK 16+ without `--add-opens` ([`e313a29`](https://github.com/sugar-cubes/sugar-cubes-cloner/commit/e313a29)) (Maxim Butov)
- Add the documentation site with the Javadoc ([`8176350`](https://github.com/sugar-cubes/sugar-cubes-cloner/commit/8176350)) (Maxim Butov)

### Removed

- **Breaking:** remove cloning by Java serialization (`Cloners.serialization()`, `serializationClone()`), use `SerializationUtils.clone()` of Apache Commons Lang ([`0e000ea`](https://github.com/sugar-cubes/sugar-cubes-cloner/commit/0e000ea)) (Maxim Butov)
- **Breaking:** remove `CopyAction.SKIP`, use `CopyAction.CLEAR` ([`f7ff069`](https://github.com/sugar-cubes/sugar-cubes-cloner/commit/f7ff069)) (Maxim Butov)
- **Breaking:** remove Objenesis support (`ObjenesisObjectFactoryProvider`): `ReflectionFactory` is the same mechanism without a dependency ([`320bd0e`](https://github.com/sugar-cubes/sugar-cubes-cloner/commit/320bd0e)) (Maxim Butov)

### Fixed

- Enable the parallel mode by `executor()` without `mode()`, as documented ([`01a43a6`](https://github.com/sugar-cubes/sugar-cubes-cloner/commit/01a43a6)) (Maxim Butov)
- Return the only non-default policy from `CopyPolicy.compound()` ([`bf5d7e6`](https://github.com/sugar-cubes/sugar-cubes-cloner/commit/bf5d7e6)) (Maxim Butov)

_Releases before 2.0.0 are described on [GitHub](https://github.com/sugar-cubes/sugar-cubes-cloner/releases)._

[2.3.0]: https://github.com/sugar-cubes/sugar-cubes-cloner/releases/tag/v2.3.0
[2.2.2]: https://github.com/sugar-cubes/sugar-cubes-cloner/releases/tag/v2.2.2
[2.2.1]: https://github.com/sugar-cubes/sugar-cubes-cloner/releases/tag/v2.2.1
[2.2.0]: https://github.com/sugar-cubes/sugar-cubes-cloner/releases/tag/v2.2.0
[2.1.0]: https://github.com/sugar-cubes/sugar-cubes-cloner/releases/tag/v2.1.0
[2.0.0]: https://github.com/sugar-cubes/sugar-cubes-cloner/releases/tag/v2.0.0
