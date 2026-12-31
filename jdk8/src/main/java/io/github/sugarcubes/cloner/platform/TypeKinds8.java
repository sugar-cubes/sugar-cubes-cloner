/*
 * Copyright 2017-2026 the original author or authors.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package io.github.sugarcubes.cloner.platform;

import java.lang.reflect.Field;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.Spliterators;

import io.github.sugarcubes.cloner.util.ClassUtils;

/**
 * {@link TypeKinds} of JDK 8.
 *
 * @author Maxim Butov
 */
class TypeKinds8 implements TypeKinds {

    /**
     * Kinds of JDK types.
     */
    enum Kind {
        IMMUTABLE,
        CLONEABLE,
        RUNTIME,
        UNCOPYABLE,
        ITERATOR,
        NATIVE_STATE,
        DISCARDED,
        OTHER,
    }

    /**
     * Immutable types: values, canonical instances, classes of stateless singletons. Exact classes.
     */
    private static final Set<Class<?>> IMMUTABLE_TYPES = unmodifiableSet(
        java.math.BigDecimal.class, java.math.BigInteger.class, java.math.MathContext.class,
        Boolean.class, Byte.class, Character.class, Class.class, Double.class, Float.class, Integer.class, Long.class,
        Short.class, String.class,
        java.io.File.class,
        java.net.Inet4Address.class, java.net.Inet6Address.class, java.net.InetSocketAddress.class,
        java.net.NetworkInterface.class, java.net.URI.class, java.net.URL.class,
        java.time.Duration.class, java.time.Instant.class, java.time.LocalDate.class, java.time.LocalDateTime.class,
        java.time.LocalTime.class, java.time.MonthDay.class, java.time.OffsetDateTime.class,
        java.time.OffsetTime.class, java.time.Period.class, java.time.Year.class, java.time.YearMonth.class,
        java.time.ZonedDateTime.class, java.time.format.DateTimeFormatter.class,
        java.time.temporal.WeekFields.class,
        java.util.Currency.class, java.util.Locale.class, java.util.UUID.class, java.util.regex.Pattern.class,
        Collections.emptyEnumeration().getClass(), Collections.emptyIterator().getClass(),
        Collections.emptyList().getClass(), Collections.emptyListIterator().getClass(),
        Collections.emptyMap().getClass(), Collections.emptySet().getClass(),
        // emptyNavigableMap() and emptySortedMap(), the only instance of a private class, same for the sets
        Collections.emptyNavigableMap().getClass(), Collections.emptyNavigableSet().getClass(),
        Spliterators.emptySpliterator().getClass(), Spliterators.emptyIntSpliterator().getClass(),
        Spliterators.emptyLongSpliterator().getClass(), Spliterators.emptyDoubleSpliterator().getClass(),
        String.CASE_INSENSITIVE_ORDER.getClass(),
        // two constants compared by identity
        java.nio.ByteOrder.class
    );

    /**
     * Immutable types with all their subtypes: canonical or immutable instances of not public classes.
     */
    private static final List<Class<?>> IMMUTABLE_SUPER_TYPES = unmodifiableList(
        java.nio.charset.Charset.class,
        java.nio.file.Path.class,
        java.time.ZoneId.class,
        java.time.chrono.Chronology.class,
        // the fields and units of WeekFields, IsoFields, JulianFields: canonical, without equals()
        java.time.temporal.TemporalField.class,
        java.time.temporal.TemporalUnit.class,
        // canonical constants compared by identity: attribute keys of text (TextAttribute, DateFormat.Field, ...),
        // Unicode blocks
        java.text.AttributedCharacterIterator.Attribute.class,
        Character.Subset.class
    );

    /**
     * Immutable types with all their subtypes, given by name: canonical constants compared by identity in modules the
     * cloner does not require. A copy would not be equal to the constant, maps keyed by the constants would not find
     * them in the clone (rendering hints, attributes of styled text). Also fonts: a font used for text refers to the
     * font of the platform, which keeps its glyphs by soft references. Also color spaces, color profiles and color
     * models: a profile owns a native profile, which the JDK frees with the object (a copy would use freed memory),
     * and the JDK compares the color space of an image with its own sRGB instance by identity. A cursor keeps its native
     * one as a number, freed with the original.
     */
    private static final List<String> IMMUTABLE_SUPER_TYPE_NAMES = Collections.unmodifiableList(Arrays.asList(
        "java.awt.RenderingHints$Key", "sun.awt.SunHints$Value", "java.awt.Font", "java.awt.Cursor",
        "java.awt.color.ColorSpace", "java.awt.color.ICC_Profile", "java.awt.image.ColorModel",
        "javax.swing.text.StyleConstants", "javax.swing.text.html.HTML$Tag", "javax.swing.text.html.HTML$Attribute",
        "javax.swing.text.html.CSS$Attribute",
        "javax.print.attribute.EnumSyntax",
        "java.util.logging.Level"
    ));

    /**
     * Types copied with their public {@code clone()} method. Exact classes.
     */
    private static final Set<Class<?>> CLONEABLE_TYPES = unmodifiableSet(
        java.util.BitSet.class,
        java.util.Date.class,
        java.util.GregorianCalendar.class,
        ClassUtils.classForName("java.util.JumboEnumSet"),
        ClassUtils.classForName("java.util.RegularEnumSet"),
        java.text.ChoiceFormat.class,
        java.text.DateFormat.class,
        java.text.DateFormatSymbols.class,
        java.text.DecimalFormat.class,
        java.text.DecimalFormatSymbols.class,
        java.text.MessageFormat.class,
        java.text.SimpleDateFormat.class
    );

    /**
     * Types copied with their public {@code clone()} method, with their subtypes of the JDK and those which override
     * {@code clone()}: the engines of the cryptography, whose providers copy the state of the operation themselves,
     * also when it is in native memory. Another subtype, e.g. a test double of an application, is copied by its fields:
     * {@code clone()} of the type refuses it, or copies it shallow if it is {@link Cloneable}.
     */
    private static final List<String> CLONEABLE_SUPER_TYPE_NAMES = Collections.unmodifiableList(Arrays.asList(
        "java.security.MessageDigest", "javax.crypto.Mac"
    ));

    /**
     * Prefixes of the names of the classes of the JDK which keep the state of an operation in native memory: the
     * cryptography of OpenJ9 by OpenSSL. A digest of them is copied by its {@code clone()}.
     */
    private static final List<String> NATIVE_STATE_NAME_PREFIXES = Collections.unmodifiableList(Arrays.asList(
        "com.sun.crypto.provider.Native", "sun.security.ec.Native", "sun.security.provider.NativeDigest",
        "sun.security.provider.NativeMD5", "sun.security.provider.NativeSHA"
    ));

    /**
     * Prefix of the names of the classes of the provider OpenJCEPlus of the JDKs of IBM, whose engines keep the ids of
     * native contexts of their operations. Its keys are shared, its key generators have no operation in progress.
     */
    private static final String OPEN_JCE_PLUS = "com.ibm.crypto.plus.provider.";

    /**
     * Engines of cryptography which keep the state of an operation.
     */
    private static final List<Class<?>> CRYPTO_ENGINES = unmodifiableList(javax.crypto.CipherSpi.class,
        java.security.SignatureSpi.class, javax.crypto.KeyAgreementSpi.class);

    /**
     * Objects of the running JVM with all their subtypes, shared: class loaders, reflection objects, keys of
     * thread-local and class values. Their identity is what matters, a copy would be another object. Also generators
     * of secure random numbers and resource bundles.
     */
    private static final List<Class<?>> RUNTIME_SUPER_TYPES = unmodifiableList(
        ClassLoader.class, Runtime.class,
        java.lang.reflect.AccessibleObject.class, java.lang.reflect.Parameter.class,
        java.lang.invoke.MethodHandle.class, java.lang.invoke.MethodType.class,
        java.lang.invoke.MethodHandles.Lookup.class,
        ThreadLocal.class, ClassValue.class,
        // thread safe; a copy would repeat the numbers of the original, e.g. the same keys and nonces of DRBG
        java.security.SecureRandom.class,
        // loaded once and cached by the JDK, the cache key holds a reference
        java.util.ResourceBundle.class,
        // cached by the JDK by class: an object stream finds the descriptors it has written by identity
        java.io.ObjectStreamClass.class,
        // singletons and registered objects of the JVM: a copy would be another file system, package, linked call
        // site, provider or protection domain; a provider accepts only the services registered with it
        java.nio.file.FileSystem.class, java.nio.file.spi.FileSystemProvider.class, Package.class,
        java.lang.invoke.CallSite.class, java.util.concurrent.ThreadLocalRandom.class, java.security.Provider.class,
        java.security.Provider.Service.class, java.security.ProtectionDomain.class
    );

    /**
     * Singletons of the JVM given by name: {@code jdk.internal.misc.Unsafe} is not exported, {@code sun.misc.Unsafe}
     * is in the module {@code jdk.unsupported}, which an application may not have. They have no state of their own, a
     * copy would be a second instance.
     */
    private static final Set<String> RUNTIME_TYPE_NAMES = Collections.unmodifiableSet(new HashSet<>(Arrays.asList(
        "sun.misc.Unsafe", "jdk.internal.misc.Unsafe"
    )));

    /**
     * Keys of thread-local values which belong to one object, given by name (private classes), exact classes: copied
     * with their object, so the clone gets its own key. The read hold counts of a {@code ReentrantReadWriteLock} are
     * those of the lock, a clone sharing them would count the holds of the original.
     */
    private static final Set<String> OWN_THREAD_LOCAL_NAMES = Collections.unmodifiableSet(new HashSet<>(Arrays.asList(
        "java.util.concurrent.locks.ReentrantReadWriteLock$Sync$ThreadLocalHoldCounter"
    )));

    /**
     * Iterators and spliterators with all their subtypes, given by name (private classes), which keep a position in
     * the structure of a collection which the cloner builds again from its elements: nodes of a linked list, an
     * index of the array of a deque, a bucket and an entry of a hash table. A copy would unlink nodes which are not
     * in the clone, fail on the modification count or skip and repeat elements; the iterator of a hash set would
     * belong to another table than the set. An iterator of an {@code ArrayBlockingQueue} works only while its queue
     * knows it, and the clone of the queue does not, see {@link #DISCARDED_TYPE_NAMES}. The iterators of array lists
     * and of collections copied by their fields are right in the clone.
     */
    private static final List<String> ITERATOR_SUPER_TYPE_NAMES = Collections.unmodifiableList(Arrays.asList(
        "java.util.LinkedList$ListItr", "java.util.LinkedList$DescendingIterator", "java.util.LinkedList$LLSpliterator",
        "java.util.ArrayDeque$DeqIterator", "java.util.ArrayDeque$DescendingIterator",
        "java.util.ArrayDeque$DeqSpliterator",
        "java.util.HashMap$HashIterator", "java.util.HashMap$HashMapSpliterator",
        "java.util.LinkedHashMap$LinkedHashIterator",
        "java.util.Hashtable$Enumerator",
        "java.util.concurrent.ConcurrentHashMap$Traverser",
        "java.util.IdentityHashMap$IdentityHashMapIterator", "java.util.IdentityHashMap$IdentityHashMapSpliterator",
        "java.util.concurrent.ArrayBlockingQueue$Itr",
        // an index of the probe table of Set.of() and Map.of(), which the clone fills otherwise; anonymous classes on
        // JDK 9 and 10, absent later
        "java.util.ImmutableCollections$SetN$SetNIterator", "java.util.ImmutableCollections$MapN$MapNIterator",
        "java.util.ImmutableCollections$SetN$1", "java.util.ImmutableCollections$MapN$1$1"
    ));

    /**
     * Bookkeeping of a container about its iterators, given by name (private classes): the iterators of the original
     * are not copied with the container, and a list of weak references to them could not be copied.
     */
    private static final Set<String> DISCARDED_TYPE_NAMES = Collections.unmodifiableSet(new HashSet<>(Arrays.asList(
        "java.util.concurrent.ArrayBlockingQueue$Itrs"
    )));

    /**
     * Caches of an object which it builds again, with all their subtypes, given by name. The surface manager of an
     * image caches native surfaces over the pixels of the image: with a copy of it drawing on the clone would paint
     * the original. A color conversion ({@code ColorConvertOp}) caches a transform with a handle of native memory, which
     * is freed with the original.
     */
    private static final List<String> DISCARDED_SUPER_TYPE_NAMES = Collections.unmodifiableList(Arrays.asList(
        "sun.awt.image.SurfaceManager", "sun.java2d.cmm.ColorTransform"
    ));

    /**
     * Objects of the running JVM with all their subtypes, given by name: they appeared in later JDKs or in modules the
     * cloner does not require. Arenas and scopes of memory segments own native memory: a copy would free it again
     * (double free) and a segment of a copied scope would outlive the memory; with the scope shared, a copied native
     * segment is one more view of the same memory, as the original. Linkers and symbol lookups are singletons of the
     * JVM with caches.
     */
    private static final List<String> RUNTIME_SUPER_TYPE_NAMES = Collections.unmodifiableList(Arrays.asList(
        "java.lang.foreign.Arena", "java.lang.foreign.MemorySegment$Scope", "java.lang.foreign.Linker",
        "java.lang.foreign.SymbolLookup",
        // a key, as a thread local: a copy would be another key, not bound where the original is
        "java.lang.ScopedValue",
        // a node is a view of the store of the preferences: a copy would write to the store of the original
        "java.util.prefs.Preferences",
        // the managed beans of the platform (MemoryMXBean, ...)
        "java.lang.management.PlatformManagedObject"
    ));

    /**
     * Live objects of the JVM and the operating system with all their subtypes: threads, references, open files,
     * sockets, processes, executors, futures. A clone cannot get its own one, and sharing the original must be chosen
     * explicitly.
     */
    private static final List<Class<?>> UNCOPYABLE_SUPER_TYPES = unmodifiableList(
        Thread.class, ThreadGroup.class, Process.class,
        java.lang.ref.Reference.class, java.lang.ref.ReferenceQueue.class,
        java.io.FileDescriptor.class, java.io.FileInputStream.class, java.io.FileOutputStream.class,
        java.io.RandomAccessFile.class,
        java.net.Socket.class, java.net.ServerSocket.class, java.net.DatagramSocket.class,
        java.nio.channels.Channel.class, java.nio.channels.Selector.class, java.nio.channels.FileLock.class,
        // keep the descriptors of the operating system as numbers: a copy would read memory freed by the original
        java.nio.file.DirectoryStream.class, java.nio.file.WatchService.class, java.nio.file.WatchKey.class,
        java.util.Timer.class, java.util.concurrent.ExecutorService.class,
        // results of running computations: a copy of a pending one would never complete
        java.util.concurrent.Future.class, java.util.concurrent.CompletionStage.class,
        // keep the addresses of native memory as numbers on JDK 8: a copy would free it again; the zip and gzip streams
        // hold them; on later JDKs they are refused by their cleaners, less clearly
        java.util.zip.Deflater.class, java.util.zip.Inflater.class, java.util.zip.ZipFile.class
    );

    /**
     * Connections of databases and what runs on them, with all their subtypes, given by name: the cloner does not
     * require the module {@code java.sql}. A copy would work in the session of the original, free the same native
     * database twice (SQLite) or copy the whole database (HSQLDB in memory). Also the drawing contexts and the native
     * surfaces of the module {@code java.desktop}: a copy would draw on the surface of the original; and its reader
     * and writer of JPEG, which keep the address of native memory as a number.
     */
    private static final List<String> UNCOPYABLE_SUPER_TYPE_NAMES = Collections.unmodifiableList(Arrays.asList(
        "java.sql.Connection", "java.sql.Statement", "java.sql.ResultSet", "javax.sql.PooledConnection",
        "java.awt.Graphics", "sun.java2d.SurfaceData",
        "com.sun.imageio.plugins.jpeg.JPEGImageReader", "com.sun.imageio.plugins.jpeg.JPEGImageWriter"
    ));

    /**
     * A row set is a result set; a disconnected one ({@code CachedRowSet}) holds data, a connected one fails on its
     * connection.
     */
    private static final String ROW_SET = "javax.sql.RowSet";

    /**
     * Kinds of classes, computed once by {@link #kindOf(Class)}.
     */
    private final ClassValue<Kind> kinds = new ClassValue<Kind>() {
        @Override
        protected Kind computeValue(Class<?> type) {
            return kindOf(type);
        }
    };

    /**
     * Determines the kind of the class. A newer JDK version overrides it for its own types and delegates the others
     * to the older version.
     *
     * @param type class
     * @return kind of the class
     */
    Kind kindOf(Class<?> type) {
        if (isListedImmutable(type)) {
            return Kind.IMMUTABLE;
        }
        if (isListedCloneable(type)) {
            return Kind.CLONEABLE;
        }
        if (OWN_THREAD_LOCAL_NAMES.contains(type.getName())) {
            return Kind.OTHER;
        }
        if (isListedRuntime(type)) {
            return Kind.RUNTIME;
        }
        return remainingKindOf(type);
    }

    /**
     * Determines the kind of a class which is neither shared nor copied by its {@code clone()}: refused, discarded or
     * copied by its fields.
     */
    private static Kind remainingKindOf(Class<?> type) {
        if (isListedUncopyable(type)) {
            return Kind.UNCOPYABLE;
        }
        if (keepsNativeStateByName(type)) {
            return Kind.NATIVE_STATE;
        }
        if (isSubtypeByName(type, ITERATOR_SUPER_TYPE_NAMES)) {
            return Kind.ITERATOR;
        }
        return isListedDiscarded(type) ? Kind.DISCARDED : Kind.OTHER;
    }

    private static boolean isListedCloneable(Class<?> type) {
        return CLONEABLE_TYPES.contains(type)
            || (isSubtypeByName(type, CLONEABLE_SUPER_TYPE_NAMES)
                && (ClassUtils.isJdkClass(type) || overridesClone(type)));
    }

    /**
     * Tells whether a subclass of an engine of the cryptography declares its own {@code clone()}.
     */
    private static boolean overridesClone(Class<?> type) {
        for (Class<?> current = type; !CLONEABLE_SUPER_TYPE_NAMES.contains(current.getName());
            current = current.getSuperclass()) {
            for (java.lang.reflect.Method method : current.getDeclaredMethods()) {
                if ("clone".equals(method.getName()) && method.getParameterCount() == 0) {
                    return true;
                }
            }
        }
        return false;
    }

    private static boolean isListedDiscarded(Class<?> type) {
        return DISCARDED_TYPE_NAMES.contains(type.getName()) || isSubtypeByName(type, DISCARDED_SUPER_TYPE_NAMES);
    }

    private static boolean keepsNativeStateByName(Class<?> type) {
        String name = type.getName();
        for (String prefix : NATIVE_STATE_NAME_PREFIXES) {
            if (name.startsWith(prefix)) {
                return ClassUtils.isJdkClass(type);
            }
        }
        return name.startsWith(OPEN_JCE_PLUS) && isSubtype(type, CRYPTO_ENGINES);
    }

    private static boolean isListedImmutable(Class<?> type) {
        return IMMUTABLE_TYPES.contains(type) || isSubtype(type, IMMUTABLE_SUPER_TYPES)
            || isSubtypeByName(type, IMMUTABLE_SUPER_TYPE_NAMES) || isKeyOfJdk(type);
    }

    /**
     * Tells whether instances of the class are keys, secret, private or public, of the providers of the JDK. Only
     * {@code destroy()} changes a key. Keys made of a password (PBKDF2, PBE) have a cleaner on later JDKs, which wipes
     * the password and cannot be copied. On OpenJ9 a used RSA key and the keys of OpenJCEPlus keep the addresses of
     * native keys as numbers, freed with the original: a copy would crash the JVM. The other ones are shared as well,
     * for one rule on all JDKs. The class loader of the application loads OpenJCEPlus.
     */
    private static boolean isKeyOfJdk(Class<?> type) {
        return java.security.Key.class.isAssignableFrom(type)
            && (ClassUtils.isJdkClass(type) || type.getName().startsWith(OPEN_JCE_PLUS));
    }

    private static boolean isListedRuntime(Class<?> type) {
        return isSubtype(type, RUNTIME_SUPER_TYPES) || RUNTIME_TYPE_NAMES.contains(type.getName())
            || isSubtypeByName(type, RUNTIME_SUPER_TYPE_NAMES);
    }

    /**
     * Uncopyable types and database resources, except row sets.
     */
    private static boolean isListedUncopyable(Class<?> type) {
        return isSubtype(type, UNCOPYABLE_SUPER_TYPES)
            || (isSubtypeByName(type, UNCOPYABLE_SUPER_TYPE_NAMES) && !ClassUtils.isSubtype(type, ROW_SET));
    }

    /**
     * Tells whether the class is a subtype of one of the types given by name.
     *
     * @param type class
     * @param superTypeNames names of the types
     * @return {@code true} if the class is a subtype of one of the types
     */
    private static boolean isSubtypeByName(Class<?> type, List<String> superTypeNames) {
        return superTypeNames.stream().anyMatch(name -> ClassUtils.isSubtype(type, name));
    }

    /**
     * Tells whether the class is a subtype of one of the types.
     *
     * @param type class
     * @param superTypes types
     * @return {@code true} if the class is a subtype of one of the types
     */
    static boolean isSubtype(Class<?> type, List<Class<?>> superTypes) {
        return superTypes.stream().anyMatch(superType -> superType.isAssignableFrom(type));
    }

    /**
     * Creates an unmodifiable list.
     *
     * @param types types
     * @return unmodifiable list
     */
    static List<Class<?>> unmodifiableList(Class<?>... types) {
        return Collections.unmodifiableList(Arrays.asList(types));
    }

    private static Set<Class<?>> unmodifiableSet(Class<?>... types) {
        return Collections.unmodifiableSet(new HashSet<>(Arrays.asList(types)));
    }

    @Override
    public boolean isImmutable(Class<?> type) {
        return kinds.get(type) == Kind.IMMUTABLE;
    }

    @Override
    public boolean isCloneable(Class<?> type) {
        return kinds.get(type) == Kind.CLONEABLE;
    }

    @Override
    public boolean isRuntime(Class<?> type) {
        return kinds.get(type) == Kind.RUNTIME;
    }

    @Override
    public boolean isUncopyable(Class<?> type) {
        return kinds.get(type) == Kind.UNCOPYABLE;
    }

    @Override
    public boolean isIteratorOfRebuilt(Class<?> type) {
        return kinds.get(type) == Kind.ITERATOR;
    }

    @Override
    public boolean keepsNativeState(Class<?> type) {
        return kinds.get(type) == Kind.NATIVE_STATE;
    }

    @Override
    public boolean isDiscarded(Class<?> type) {
        return kinds.get(type) == Kind.DISCARDED;
    }

    @Override
    public boolean isDiscarded(Field field) {
        // encoders of UTF-16, UTF-32 and others check a replacement by a decoder, also the default one
        return field.getDeclaringClass() == java.nio.charset.CharsetEncoder.class
            && field.getType() == java.lang.ref.WeakReference.class;
    }

    @Override
    public boolean isHidden(Class<?> type) {
        // lambda classes are synthetic VM anonymous classes
        return type.isSynthetic() && type.getName().contains("$$Lambda");
    }

}
