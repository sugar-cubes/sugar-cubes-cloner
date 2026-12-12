# Changelog

## [2.4.0] - Unreleased

_Copies are faster; records and immutable collections are cloned nested to any depth; the sentinels and canonical instances of the JDK are shared, so clones of sets, maps, throwables and other objects of the JDK behave as their originals; copy constructors, generated copiers and the agent work on the module path and with other class loaders; the defects found by two reviews of the project are fixed._

### Changed

- Copy faster: a context of one thread keeps the copiers and the constants of the types in a table of its own, which the later copies of the cloner reuse; the map of the copied objects is sized by the last clone; a hash container is listed once and the counters of modifications are looked up once per copier, see [performance](https://sugar-cubes.github.io/sugar-cubes-cloner/performance/) ([`52d67e4`](https://github.com/sugar-cubes/sugar-cubes-cloner/commit/52d67e4), [`205fc17`](https://github.com/sugar-cubes/sugar-cubes-cloner/commit/205fc17), [`f4ed147`](https://github.com/sugar-cubes/sugar-cubes-cloner/commit/f4ed147), [`5250a7d`](https://github.com/sugar-cubes/sugar-cubes-cloner/commit/5250a7d), [`68f21ae`](https://github.com/sugar-cubes/sugar-cubes-cloner/commit/68f21ae), [`ac49bba`](https://github.com/sugar-cubes/sugar-cubes-cloner/commit/ac49bba), [`ab17b9b`](https://github.com/sugar-cubes/sugar-cubes-cloner/commit/ab17b9b)) (Maxim Butov)
- Read the components of a record from its fields, as Java serialization does, not by its accessors: an accessor which computes, masks or wraps the value changed the clone. A component whose field cannot be made accessible, e.g. of a public record of a package which is not open to the cloner on the module path, is read by its accessor as before ([`71f11c6`](https://github.com/sugar-cubes/sugar-cubes-cloner/commit/71f11c6), [`284e4cc`](https://github.com/sugar-cubes/sugar-cubes-cloner/commit/284e4cc)) (Maxim Butov)
- Create records by their canonical constructor only: the build tools and the agent give records no copy constructors, and the cloner ignores those which older tools added, so the checks of the canonical constructor run for the clone ([`37cb6c3`](https://github.com/sugar-cubes/sugar-cubes-cloner/commit/37cb6c3)) (Maxim Butov)
- Accept one setting per type and per object: a type gets one of an action, a copier and the shallow mode, an object one of an action, a predefined clone and `singleton()`; a second setting fails in the builder whatever the order of the calls (`copier()` followed by `typeAction()` dropped the copier silently). A predefined clone wins over the type of its object, also for a string or a type which its action shares or clears ([`e01d3da`](https://github.com/sugar-cubes/sugar-cubes-cloner/commit/e01d3da)) (Maxim Butov)
- Match `typeAction(String, ...)` by the name of the class, in any class loader, without loading the class: an absent optional dependency is not an error ([`49e431d`](https://github.com/sugar-cubes/sugar-cubes-cloner/commit/49e431d)) (Maxim Butov)
- Fail with `UncopyableObjectException` on the iterators and spliterators of `LinkedList`, `ArrayDeque`, `HashMap`, `HashSet`, `LinkedHashMap`, `Hashtable`, `ConcurrentHashMap`, `IdentityHashMap` and `ArrayBlockingQueue`: their collections are built again in the clone, and a copied iterator corrupted the clone or skipped elements. Share or clear them by `typeAction()` if the graph holds them ([`9dddbd5`](https://github.com/sugar-cubes/sugar-cubes-cloner/commit/9dddbd5), [`36e7bcf`](https://github.com/sugar-cubes/sugar-cubes-cloner/commit/36e7bcf)) (Maxim Butov)
- Fail with `UncopyableObjectException` on a `ReentrantReadWriteLock` held by a thread, also when the graph holds only its `readLock()` or `writeLock()`, as on a held `ReentrantLock`; a free lock gets a clone with its own read hold counts, which it shared with the original ([`f34afea`](https://github.com/sugar-cubes/sugar-cubes-cloner/commit/f34afea), [`7c61e0d`](https://github.com/sugar-cubes/sugar-cubes-cloner/commit/7c61e0d), [`9a28a19`](https://github.com/sugar-cubes/sugar-cubes-cloner/commit/9a28a19)) (Maxim Butov)
- Create records, immutable collections and capturing lambdas nested in each other without recursion beyond a depth of 64, also through lists and objects copied by their fields: a chain of about a thousand, e.g. a linked list made of records, overflowed the stack. What is still nested (`Copyable` objects, single-phase copiers of the user, the recursive mode) throws `ClonerException` with the `StackOverflowError` as the cause and an advice when it is too deep for the stack; the cloner works afterwards. See [the depth of the graph](https://sugar-cubes.github.io/sugar-cubes-cloner/modes/) ([`e94e435`](https://github.com/sugar-cubes/sugar-cubes-cloner/commit/e94e435), [`9fdb868`](https://github.com/sugar-cubes/sugar-cubes-cloner/commit/9fdb868), [`884a4b0`](https://github.com/sugar-cubes/sugar-cubes-cloner/commit/884a4b0)) (Maxim Butov)
- Throw `ClonerException` when `clone()` of the parallel mode is interrupted, with the interrupt flag kept, instead of returning an incomplete clone; after a failure the copy stops and `clone()` throws the cause when the running tasks have ended, so nothing copies in the background afterwards ([`a435d6e`](https://github.com/sugar-cubes/sugar-cubes-cloner/commit/a435d6e), [`c8276ed`](https://github.com/sugar-cubes/sugar-cubes-cloner/commit/c8276ed), [`b05d7c8`](https://github.com/sugar-cubes/sugar-cubes-cloner/commit/b05d7c8)) (Maxim Butov)
- Log the problems of the agent by `System.Logger` on JDK 9+ (`java.util.logging` if the module `java.logging` is resolved, the standard error stream otherwise) ([`ea823f4`](https://github.com/sugar-cubes/sugar-cubes-cloner/commit/ea823f4)) (Maxim Butov)
- Build tools: the classes of the cloner which the tools jar contains are in the packages `io.github.sugarcubes.cloner.tools.bytecode` and `io.github.sugarcubes.cloner.tools.enhancement`, so the tools and the cloner can share a module path and a tools jar of another version does not replace the classes of the cloner ([`0a01a8f`](https://github.com/sugar-cubes/sugar-cubes-cloner/commit/0a01a8f)) (Maxim Butov)
- Build tools: fail the build when the cloner of the compilation is older than the tools, whose copy constructors call its new methods; the cloner may be of the same version or newer. A masks file of the option `targetsFile` which cannot be read is an error of the compilation ([`d632c88`](https://github.com/sugar-cubes/sugar-cubes-cloner/commit/d632c88), [`380bdd3`](https://github.com/sugar-cubes/sugar-cubes-cloner/commit/380bdd3)) (Maxim Butov)
- Publish the site of the last release at the root and the site of `main` in [`dev/`](https://sugar-cubes.github.io/sugar-cubes-cloner/dev/); the Javadoc documents only the packages which the module exports ([`ced6ccf`](https://github.com/sugar-cubes/sugar-cubes-cloner/commit/ced6ccf), [`e2e5975`](https://github.com/sugar-cubes/sugar-cubes-cloner/commit/e2e5975), [`630bc5b`](https://github.com/sugar-cubes/sugar-cubes-cloner/commit/630bc5b)) (Maxim Butov)
- Mark the parallel mode experimental and not recommended: a task per object costs more than the copy of a small object, so it is slower than the sequential mode on graphs of small objects of any size and faster only on graphs of large arrays, see [modes](https://sugar-cubes.github.io/sugar-cubes-cloner/modes/) (Maxim Butov)

### Added

- Add `ValuesModel.createLike()`, which creates the clone of an object from its values knowing the original ([`7c61e0d`](https://github.com/sugar-cubes/sugar-cubes-cloner/commit/7c61e0d)) (Maxim Butov)
- Add `Toolset.usesUnsafeMemoryAccess()` ([`b54970e`](https://github.com/sugar-cubes/sugar-cubes-cloner/commit/b54970e)) (Maxim Butov)
- Document when to use the cloner and how to use it in production, the [migration](https://sugar-cubes.github.io/sugar-cubes-cloner/migration/) from the library cloning, the requirements and the architecture of the cloner, the security policy and the rules of compatibility of behaviour; add examples of typical tasks, built and tested with the library, examples in the Javadoc of the API, `llms-full.txt` and `context7.json` for AI agents ([`43974c7`](https://github.com/sugar-cubes/sugar-cubes-cloner/commit/43974c7), [`682aea6`](https://github.com/sugar-cubes/sugar-cubes-cloner/commit/682aea6), [`293d630`](https://github.com/sugar-cubes/sugar-cubes-cloner/commit/293d630), [`d232908`](https://github.com/sugar-cubes/sugar-cubes-cloner/commit/d232908), [`494a343`](https://github.com/sugar-cubes/sugar-cubes-cloner/commit/494a343), [`11465b2`](https://github.com/sugar-cubes/sugar-cubes-cloner/commit/11465b2), [`f5f56f7`](https://github.com/sugar-cubes/sugar-cubes-cloner/commit/f5f56f7)) (Maxim Butov)

### Fixed

- Share the constants of the classes of the JDK and of the classes of the JDK they are nested in, whatever `sharedConstants()` says: sentinels which the JDK compares by identity were copied, so `TreeSet.remove()` of a clone returned false, the clone of `Set.of(x)` had a second, stray element, a subclass of `EnumMap` or `IdentityHashMap` lost its null key or value, and canonical instances (`Proxy.NO_PROXY`, `ProcessBuilder.Redirect`, `JapaneseEra`, `Collections.reverseOrder()`) were copied. The toolsets which read fields by var handles or by Narcissus read these constants too ([`5696e79`](https://github.com/sugar-cubes/sugar-cubes-cloner/commit/5696e79), [`ff7eecc`](https://github.com/sugar-cubes/sugar-cubes-cloner/commit/ff7eecc), [`4d9d187`](https://github.com/sugar-cubes/sugar-cubes-cloner/commit/4d9d187), [`99c31a5`](https://github.com/sugar-cubes/sugar-cubes-cloner/commit/99c31a5), [`7c61e0d`](https://github.com/sugar-cubes/sugar-cubes-cloner/commit/7c61e0d)) (Maxim Butov)
- Copy `MessageDigest` and `Mac` by their `clone()`, also in the middle of an operation, and refuse the ciphers and the elliptic curve signatures of OpenJ9, which keep their state in native memory: their clones gave other results than the originals on OpenJ9; share `StackWalker` ([`6425e3d`](https://github.com/sugar-cubes/sugar-cubes-cloner/commit/6425e3d)) (Maxim Butov)
- Share `WeekFields` and all temporal fields and units: a copied field of `WeekFields` did not equal the canonical one ([`7c61e0d`](https://github.com/sugar-cubes/sugar-cubes-cloner/commit/7c61e0d)) (Maxim Butov)
- Rebuild `Set.of()` and `Map.of()` whose keys hold objects hashed by identity, and the subclasses of `HashMap`, `LinkedHashMap`, `Hashtable`, `ConcurrentHashMap`, `HashSet` and `IdentityHashMap` whose keys are not found in the clone: lookups in the clone failed. A subclass which refuses `clear()` or `put()` fails with a message naming the class ([`dad5850`](https://github.com/sugar-cubes/sugar-cubes-cloner/commit/dad5850), [`616e12f`](https://github.com/sugar-cubes/sugar-cubes-cloner/commit/616e12f), [`f8b9aa1`](https://github.com/sugar-cubes/sugar-cubes-cloner/commit/f8b9aa1), [`7c61e0d`](https://github.com/sugar-cubes/sugar-cubes-cloner/commit/7c61e0d)) (Maxim Butov)
- Clone a list of `Stream.toList()` as a list of the same kind, which answers `contains(null)` ([`7c61e0d`](https://github.com/sugar-cubes/sugar-cubes-cloner/commit/7c61e0d)) (Maxim Butov)
- Clone an `ArrayBlockingQueue` which once had an unfinished iterator, instead of failing on its weak list of iterators depending on the garbage collector ([`374f401`](https://github.com/sugar-cubes/sugar-cubes-cloner/commit/374f401)) (Maxim Butov)
- Give the clone of a throwable its stack trace on JDK 8 also when nobody has asked for it, for an error created by the JVM and for a throwable which overrides `getStackTrace()` ([`f35ba55`](https://github.com/sugar-cubes/sugar-cubes-cloner/commit/f35ba55), [`7c61e0d`](https://github.com/sugar-cubes/sugar-cubes-cloner/commit/7c61e0d)) (Maxim Butov)
- Give the clone of a `BufferedImage` which was drawn on its own native surfaces: drawing on the clone painted the original on JDK 8 to 23, and such an image was refused on JDK 25 ([`e7b5b8f`](https://github.com/sugar-cubes/sugar-cubes-cloner/commit/e7b5b8f)) (Maxim Butov)
- Share the color spaces, color profiles and color models of AWT: a copied `ICC_Profile` shared the native profile which the JDK frees with the original and crashed the JVM, a copied sRGB color space made a JPEG of the clone embed a profile ([`6ca1af2`](https://github.com/sugar-cubes/sugar-cubes-cloner/commit/6ca1af2)) (Maxim Butov)
- Copy the instances of an ordinary nested class of Kotlin which a companion object keeps in a `val`, and of a class with `@JvmField val INSTANCE` and a public constructor: they were taken for singletons and shared ([`772c3fe`](https://github.com/sugar-cubes/sugar-cubes-cloner/commit/772c3fe)) (Maxim Butov)
- Complete the components of a record before its constructor runs together with the objects they reference, in all modes, with custom copiers and copy constructors in the parallel mode, and also a component shared with the rest of the graph and copied before the record: a constructor which validated or copied the elements of a list saw them empty ([`8899bc2`](https://github.com/sugar-cubes/sugar-cubes-cloner/commit/8899bc2), [`a2e8c2f`](https://github.com/sugar-cubes/sugar-cubes-cloner/commit/a2e8c2f), [`884a4b0`](https://github.com/sugar-cubes/sugar-cubes-cloner/commit/884a4b0)) (Maxim Butov)
- Do not share as constants the values of types with `@TypeCopier` or in the shallow mode, nor the constants read in a static initializer before the class set them; a thread of the parallel mode no longer copies a constant while another thread registers the constants of its type ([`4d24ea3`](https://github.com/sugar-cubes/sugar-cubes-cloner/commit/4d24ea3), [`91f2492`](https://github.com/sugar-cubes/sugar-cubes-cloner/commit/91f2492), [`375ca0a`](https://github.com/sugar-cubes/sugar-cubes-cloner/commit/375ca0a)) (Maxim Butov)
- Match the objects of `objectAction()` by identity, not by `equals()`; take the shallow types when the cloner is built, not later; copy the arrays of a type given to `shallow()` without their elements, which was ignored ([`04c4ff5`](https://github.com/sugar-cubes/sugar-cubes-cloner/commit/04c4ff5), [`9ac1e6c`](https://github.com/sugar-cubes/sugar-cubes-cloner/commit/9ac1e6c), [`26e10ae`](https://github.com/sugar-cubes/sugar-cubes-cloner/commit/26e10ae)) (Maxim Butov)
- Run the tasks which `afterCopy()` tasks register and complete the objects they copy ([`9103a4b`](https://github.com/sugar-cubes/sugar-cubes-cloner/commit/9103a4b)) (Maxim Butov)
- Parallel mode: report the failure of a copier, not a copy which waited for it; no hang with an executor of one thread when a record holds an object created by a task; no false reference cycle when a waiting thread creates the object it waits for, or when the object it waits for is created while the thread looks for a cycle ([`aa03bc6`](https://github.com/sugar-cubes/sugar-cubes-cloner/commit/aa03bc6), [`111ad95`](https://github.com/sugar-cubes/sugar-cubes-cloner/commit/111ad95), [`a6ba29d`](https://github.com/sugar-cubes/sugar-cubes-cloner/commit/a6ba29d), [`0eb9e41`](https://github.com/sugar-cubes/sugar-cubes-cloner/commit/0eb9e41), [`c8276ed`](https://github.com/sugar-cubes/sugar-cubes-cloner/commit/c8276ed)) (Maxim Butov)
- Copy classes of thousands of fields by their fields, which failed with `MethodTooLargeException`; the build tools skip such a class with a warning instead of aborting ([`ddbb0e7`](https://github.com/sugar-cubes/sugar-cubes-cloner/commit/ddbb0e7), [`89aec91`](https://github.com/sugar-cubes/sugar-cubes-cloner/commit/89aec91)) (Maxim Butov)
- Fail with `ClonerException` naming the limit when the table of copied objects cannot grow beyond about 358 million objects, instead of `NegativeArraySizeException` ([`01f4625`](https://github.com/sugar-cubes/sugar-cubes-cloner/commit/01f4625)) (Maxim Butov)
- Name the original by its class and identity hash in the messages "Non-null clone expected" and "Registration mismatch", not by its `toString()` ([`26e10ae`](https://github.com/sugar-cubes/sugar-cubes-cloner/commit/26e10ae)) (Maxim Butov)
- Use a copy constructor only if every superclass has one, and only if it copies all the fields which the class declares at run time (the build tools add the count `$copiedFields`): a superclass compiled without the tools failed with `NoSuchMethodError`, a field added by another agent was not copied; a field filled later is found by its name and descriptor ([`c8f9998`](https://github.com/sugar-cubes/sugar-cubes-cloner/commit/c8f9998), [`7e945ab`](https://github.com/sugar-cubes/sugar-cubes-cloner/commit/7e945ab)) (Maxim Butov)
- Skip a serializable class whose `serialVersionUID` is not `static final long` in the build tools and the agent, which made it fail with `ClassFormatError` ([`b9c5ca6`](https://github.com/sugar-cubes/sugar-cubes-cloner/commit/b9c5ca6)) (Maxim Butov)
- Make copy constructors, generated copiers and the agent work with the cloner on the module path: enhanced classes failed with `IllegalAccessError`, classes of other modules silently got no generated copiers, `-javaagent` did not start the JVM ([`2fdd981`](https://github.com/sugar-cubes/sugar-cubes-cloner/commit/2fdd981), [`bb3fc5f`](https://github.com/sugar-cubes/sugar-cubes-cloner/commit/bb3fc5f), [`ea823f4`](https://github.com/sugar-cubes/sugar-cubes-cloner/commit/ea823f4)) (Maxim Butov)
- Generate copiers for the classes of other class loaders on JDK 15+ without opened packages, e.g. in an application server ([`523e27f`](https://github.com/sugar-cubes/sugar-cubes-cloner/commit/523e27f)) (Maxim Butov)
- Do not call `Unsafe` with a toolset without `Unsafe`, which made the JVM of JDK 24+ warn ([`b54970e`](https://github.com/sugar-cubes/sugar-cubes-cloner/commit/b54970e)) (Maxim Butov)
- Agent: enhance a class again when it is redefined (HotSwap) instead of failing the redefinition, and do not keep in memory the class loaders whose ASM it used ([`6217ffc`](https://github.com/sugar-cubes/sugar-cubes-cloner/commit/6217ffc), [`380bdd3`](https://github.com/sugar-cubes/sugar-cubes-cloner/commit/380bdd3), [`bded5d4`](https://github.com/sugar-cubes/sugar-cubes-cloner/commit/bded5d4)) (Maxim Butov)
- Annotation processor: find superclasses and the cloner on the module path, accept masks files with a byte order mark and masks of non-ASCII names, enhance the classes compiled without `-d`, report the classes which get no copy constructor ([`f939cde`](https://github.com/sugar-cubes/sugar-cubes-cloner/commit/f939cde), [`380bdd3`](https://github.com/sugar-cubes/sugar-cubes-cloner/commit/380bdd3)) (Maxim Butov)
- Build tools: report a broken or truncated class file and go on; enhance the classes of a newer Java version on JDK 24 and 25 by ASM ([`380bdd3`](https://github.com/sugar-cubes/sugar-cubes-cloner/commit/380bdd3)) (Maxim Butov)
- Jars: `META-INF/LICENSE.txt` in every jar, the Javadoc jar of the tools has the Javadoc, the sources jar of the cloner keeps the layout of the multi-release jar ([`19997a5`](https://github.com/sugar-cubes/sugar-cubes-cloner/commit/19997a5)) (Maxim Butov)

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

[2.4.0]: https://github.com/sugar-cubes/sugar-cubes-cloner/releases/tag/v2.4.0
[2.3.0]: https://github.com/sugar-cubes/sugar-cubes-cloner/releases/tag/v2.3.0
[2.2.2]: https://github.com/sugar-cubes/sugar-cubes-cloner/releases/tag/v2.2.2
[2.2.1]: https://github.com/sugar-cubes/sugar-cubes-cloner/releases/tag/v2.2.1
[2.2.0]: https://github.com/sugar-cubes/sugar-cubes-cloner/releases/tag/v2.2.0
[2.1.0]: https://github.com/sugar-cubes/sugar-cubes-cloner/releases/tag/v2.1.0
[2.0.0]: https://github.com/sugar-cubes/sugar-cubes-cloner/releases/tag/v2.0.0
