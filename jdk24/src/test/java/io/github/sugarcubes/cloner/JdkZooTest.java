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
package io.github.sugarcubes.cloner;

import java.awt.AlphaComposite;
import java.awt.BasicStroke;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.GradientPaint;
import java.awt.Graphics;
import java.awt.GridBagConstraints;
import java.awt.Insets;
import java.awt.Point;
import java.awt.Polygon;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.Toolkit;
import java.awt.color.ColorSpace;
import java.awt.color.ICC_Profile;
import java.awt.datatransfer.DataFlavor;
import java.awt.datatransfer.StringSelection;
import java.awt.event.ActionEvent;
import java.awt.font.FontRenderContext;
import java.awt.font.TextAttribute;
import java.awt.font.TextLayout;
import java.awt.geom.AffineTransform;
import java.awt.geom.Area;
import java.awt.geom.Ellipse2D;
import java.awt.geom.GeneralPath;
import java.awt.image.BufferedImage;
import java.awt.image.ConvolveOp;
import java.awt.image.Kernel;
import java.beans.Introspector;
import java.beans.PropertyChangeSupport;
import java.beans.PropertyDescriptor;
import java.io.BufferedInputStream;
import java.io.BufferedReader;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.CharArrayWriter;
import java.io.DataOutputStream;
import java.io.FileDescriptor;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.ObjectOutputStream;
import java.io.PipedInputStream;
import java.io.PipedOutputStream;
import java.io.PrintStream;
import java.io.PrintWriter;
import java.io.PushbackReader;
import java.io.RandomAccessFile;
import java.io.StringReader;
import java.io.StringWriter;
import java.lang.foreign.Arena;
import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.Linker;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.ValueLayout;
import java.lang.invoke.ConstantCallSite;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.invoke.MutableCallSite;
import java.lang.management.ManagementFactory;
import java.lang.reflect.Proxy;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.math.MathContext;
import java.math.RoundingMode;
import java.net.CookieManager;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.CharBuffer;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.WatchService;
import java.security.GeneralSecurityException;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.KeyStore;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.security.Security;
import java.security.Signature;
import java.sql.Timestamp;
import java.text.AttributedString;
import java.text.BreakIterator;
import java.text.ChoiceFormat;
import java.text.Collator;
import java.text.DateFormat;
import java.text.DecimalFormat;
import java.text.MessageFormat;
import java.text.NumberFormat;
import java.text.SimpleDateFormat;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.TemporalAdjusters;
import java.util.AbstractMap;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.BitSet;
import java.util.Calendar;
import java.util.Collections;
import java.util.Comparator;
import java.util.Currency;
import java.util.Date;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Formatter;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.Hashtable;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.PriorityQueue;
import java.util.Properties;
import java.util.Random;
import java.util.Scanner;
import java.util.Set;
import java.util.SplittableRandom;
import java.util.Stack;
import java.util.StringJoiner;
import java.util.Timer;
import java.util.TimeZone;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.UUID;
import java.util.Vector;
import java.util.WeakHashMap;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedDeque;
import java.util.concurrent.ConcurrentSkipListMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.DelayQueue;
import java.util.concurrent.Delayed;
import java.util.concurrent.Exchanger;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ForkJoinPool;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.LinkedTransferQueue;
import java.util.concurrent.Phaser;
import java.util.concurrent.Semaphore;
import java.util.concurrent.SynchronousQueue;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicIntegerArray;
import java.util.concurrent.atomic.AtomicIntegerFieldUpdater;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicMarkableReference;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.atomic.AtomicReferenceArray;
import java.util.concurrent.atomic.AtomicStampedReference;
import java.util.concurrent.atomic.DoubleAdder;
import java.util.concurrent.atomic.LongAccumulator;
import java.util.concurrent.atomic.LongAdder;
import java.util.concurrent.locks.ReentrantLock;
import java.util.concurrent.locks.ReentrantReadWriteLock;
import java.util.concurrent.locks.StampedLock;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.Logger;
import java.util.logging.SimpleFormatter;
import java.util.logging.StreamHandler;
import java.util.random.RandomGenerator;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import java.util.zip.Adler32;
import java.util.zip.CRC32;
import java.util.zip.Deflater;
import java.util.zip.GZIPOutputStream;
import java.util.zip.Inflater;
import java.util.zip.ZipEntry;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.Mac;
import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import javax.management.ObjectName;
import javax.swing.AbstractAction;
import javax.swing.Action;
import javax.swing.BorderFactory;
import javax.swing.DefaultListModel;
import javax.swing.ImageIcon;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.JTable;
import javax.swing.JTextArea;
import javax.swing.JTextPane;
import javax.swing.JTree;
import javax.swing.KeyStroke;
import javax.swing.SwingWorker;
import javax.swing.UIManager;
import javax.swing.plaf.FontUIResource;
import javax.swing.table.DefaultTableModel;
import javax.swing.text.SimpleAttributeSet;
import javax.swing.text.StyleConstants;
import javax.swing.tree.DefaultMutableTreeNode;
import javax.swing.undo.UndoManager;
import javax.xml.datatype.DatatypeFactory;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.transform.TransformerFactory;
import javax.xml.xpath.XPathFactory;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DynamicNode;
import org.junit.jupiter.api.TestFactory;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.w3c.dom.Document;
import org.w3c.dom.Element;

import io.github.sugarcubes.cloner.util.ValueClasses;
import jdk.jfr.Recording;

/**
 * Clones about 280 objects of the JDK: the language and the invocation API, foreign memory, collections, concurrency,
 * time, text, I/O, the network, security, XML, management, AWT and Swing (headless). Each object has its expected
 * outcome: a copy which behaves as the original and does not share its state, the original itself, or
 * {@link UncopyableObjectException} on live objects. Catches the changes of the internals of a new JDK.
 *
 * @author Maxim Butov
 */
class JdkZooTest {

    private static final Map<CloningMode, Cloner> CLONERS = JdkZoo.cloners();

    private static JdkZoo zoo;

    enum Planet {

        MERCURY,
        VENUS {
            @Override
            public String toString() {
                return "Venus";
            }
        }

    }

    record Pair(String name, List<Integer> values) {
    }

    static final class Counter {

        volatile int value;

    }

    static final class Job implements Delayed {

        private final long delay;

        Job(long delay) {
            this.delay = delay;
        }

        @Override
        public long getDelay(TimeUnit unit) {
            return unit.convert(delay, TimeUnit.SECONDS);
        }

        @Override
        public int compareTo(Delayed other) {
            return Long.compare(delay, ((Job) other).delay);
        }

    }

    @BeforeAll
    static void createZoo() throws Exception {
        zoo = new JdkZoo();
        lang(zoo);
        foreign(zoo);
        collections(zoo);
        concurrency(zoo);
        timeAndText(zoo);
        io(zoo);
        security(zoo);
        misc(zoo);
        awt(zoo);
        swing(zoo);
        canonicalConstants(zoo);
    }

    @TestFactory
    List<DynamicNode> objects() {
        return zoo.tests(CLONERS);
    }

    @ParameterizedTest
    @EnumSource(CloningMode.class)
    void objectsTogether(CloningMode mode) throws Exception {
        zoo.verifyTogether(mode, CLONERS.get(mode));
    }

    private static void lang(JdkZoo zoo) {
        zoo.section("java.lang, java.lang.invoke");
        zoo.copied("new Object()", Object::new);
        zoo.copied("StringBuilder", () -> new StringBuilder("abc"), (c, o) -> {
            c.append("d");
            Assertions.assertEquals("abc", o.toString());
        });
        zoo.copied("StringBuffer", () -> new StringBuffer("abc"), (c, o) -> Assertions.assertEquals("abc", c.toString()));
        zoo.copied("int[][]", () -> new int[][] {{1, 2}, {3}},
            (c, o) -> Assertions.assertTrue(Arrays.deepEquals(o, c)));
        zoo.copiedWithoutEquals("Object[] with itself", () -> {
            Object[] array = new Object[2];
            array[0] = array;
            array[1] = "x";
            return array;
        }, (c, o) -> Assertions.assertSame(c, c[0]));
        zoo.shared("enum constant with a body", () -> Planet.VENUS);
        zoo.copied("record", () -> new Pair("p", new ArrayList<>(List.of(1, 2))),
            (c, o) -> Assertions.assertNotSame(o.values(), c.values()));
        zoo.copied("exception with a cause, suppressed and stack trace", () -> {
            IllegalStateException e = new IllegalStateException("outer", new IOException("inner"));
            e.addSuppressed(new IllegalArgumentException("suppressed"));
            return e;
        }, (c, o) -> {
            Assertions.assertArrayEquals(o.getStackTrace(), c.getStackTrace());
            Assertions.assertEquals("inner", c.getCause().getMessage());
            Assertions.assertEquals(1, c.getSuppressed().length);
        });
        zoo.copied("StackTraceElement", () -> new Throwable().getStackTrace()[0]);
        // refused as value classes, JDK 28 with --enable-preview
        boolean optional = !ValueClasses.isValue(Optional.class);
        zoo.copiedIf(optional, "Optional", () -> Optional.of(new ArrayList<>(List.of(1))), null);
        zoo.copiedIf(optional, "OptionalInt", () -> OptionalInt.of(1), null);
        zoo.shared("Class", () -> String.class);
        zoo.shared("ClassLoader", JdkZooTest.class::getClassLoader);
        zoo.shared("Module", String.class::getModule);
        zoo.shared("Package", String.class::getPackage);
        zoo.shared("Runtime", Runtime::getRuntime);
        // has fields of Optional
        zoo.copiedIf(optional, "Runtime.Version", Runtime::version, null);
        zoo.uncopyable("Thread.currentThread()", Thread::currentThread);
        zoo.uncopyable("virtual thread, not started", () -> Thread.ofVirtual().unstarted(() -> { }));
        zoo.uncopyable("ThreadGroup", () -> Thread.currentThread().getThreadGroup());
        zoo.copied("Thread.Builder", () -> Thread.ofPlatform().name("worker"));
        zoo.shared("ThreadLocal", () -> ThreadLocal.withInitial(() -> "x"));
        zoo.shared("InheritableThreadLocal", InheritableThreadLocal::new);
        // a preview API in JDK 24, final in JDK 25
        zoo.shared("ScopedValue", () -> Class.forName("java.lang.ScopedValue").getMethod("newInstance").invoke(null));
        zoo.shared("ClassValue", () -> new ClassValue<String>() {
            @Override
            protected String computeValue(Class<?> type) {
                return type.getSimpleName();
            }
        });
        // constants of their classes, see "Shared: constants of the JDK" in jdk-types.md
        zoo.shared("StackWalker", StackWalker::getInstance);
        // a copy by fields has no method of the JVM behind it: getMethodName() crashed the JVM
        zoo.shared("StackWalker.StackFrame", () -> StackWalker.getInstance().walk(frames -> frames.findFirst().get()));
        zoo.shared("ProcessHandle.current()", ProcessHandle::current);
        zoo.copied("ProcessBuilder", () -> new ProcessBuilder("true"),
            (c, o) -> Assertions.assertEquals(o.command(), c.command()));
        zoo.copied("System.getenv()", System::getenv);
        zoo.copied("System.getProperties()", System::getProperties);
        zoo.shared("System.Logger", () -> System.getLogger("zoo"));
        zoo.shared("Character.UnicodeBlock", () -> Character.UnicodeBlock.BASIC_LATIN);
        zoo.shared("non-capturing lambda", () -> (Function<String, String>) String::trim);
        zoo.copied("capturing lambda", () -> {
            List<String> list = new ArrayList<>(List.of("a"));
            return (Supplier<Integer>) list::size;
        }, (c, o) -> Assertions.assertEquals(1, c.get()));
        // equals() of the proxy returns null from the handler
        zoo.copiedWithoutEquals("proxy with a lambda handler", () -> (Runnable) Proxy.newProxyInstance(
            JdkZooTest.class.getClassLoader(), new Class<?>[] {Runnable.class}, (proxy, method, args) -> null),
            (c, o) -> c.run());
        zoo.copied("annotation", () -> JdkZooTest.class.getDeclaredMethod("objects").getAnnotation(TestFactory.class),
            (c, o) -> Assertions.assertEquals(TestFactory.class, c.annotationType()));
        zoo.shared("MethodHandle", () -> MethodHandles.lookup().findVirtual(String.class, "length",
            MethodType.methodType(int.class)));
        zoo.shared("MethodType", () -> MethodType.methodType(int.class, String.class));
        zoo.shared("MethodHandles.Lookup", MethodHandles::lookup);
        zoo.shared("VarHandle", () -> MethodHandles.lookup().findVarHandle(Counter.class, "value", int.class));
        zoo.shared("ConstantCallSite", () -> new ConstantCallSite(MethodHandles.constant(String.class, "c")));
        zoo.shared("MutableCallSite", () -> new MutableCallSite(MethodType.methodType(String.class)));
    }

    private static void foreign(JdkZoo zoo) {
        zoo.section("java.lang.foreign");
        // equals() compares the arrays by identity
        zoo.copiedWithoutEquals("MemorySegment of an array", () -> MemorySegment.ofArray(new int[] {1, 2, 3}),
            (c, o) -> {
                c.setAtIndex(ValueLayout.JAVA_INT, 0, 42);
                Assertions.assertEquals(1, o.getAtIndex(ValueLayout.JAVA_INT, 0));
            });
        zoo.copied("MemorySegment of Arena.global()", () -> Arena.global().allocate(8), (c, o) -> {
            c.set(ValueLayout.JAVA_LONG, 0, 42);
            Assertions.assertEquals(42, o.get(ValueLayout.JAVA_LONG, 0));
        });
        zoo.copied("MemorySegment of Arena.ofAuto()", () -> Arena.ofAuto().allocate(8));
        zoo.shared("Arena.ofConfined()", Arena::ofConfined, Arena::close);
        zoo.shared("Arena.ofShared()", Arena::ofShared, Arena::close);
        zoo.shared("Linker.nativeLinker()", Linker::nativeLinker);
        zoo.shared("downcall handle of strlen", () -> Linker.nativeLinker().downcallHandle(
            Linker.nativeLinker().defaultLookup().find("strlen").orElseThrow(),
            FunctionDescriptor.of(ValueLayout.JAVA_LONG, ValueLayout.ADDRESS)));
    }

    private static void collections(JdkZoo zoo) {
        zoo.section("java.util");
        zoo.copied("ArrayList", () -> new ArrayList<>(List.of(1, 2)), (c, o) -> {
            c.add(3);
            Assertions.assertEquals(2, o.size());
        });
        zoo.copied("LinkedList", () -> new LinkedList<>(List.of(1, 2)));
        zoo.copied("ArrayDeque", () -> new ArrayDeque<>(List.of(1, 2)), (c, o) -> {
            Assertions.assertEquals(2, c.pollLast());
            Assertions.assertEquals(2, o.size());
        });
        zoo.copied("PriorityQueue with a comparator", () -> {
            PriorityQueue<String> queue = new PriorityQueue<>(Comparator.reverseOrder());
            queue.addAll(List.of("a", "c", "b"));
            return queue;
        }, (c, o) -> Assertions.assertEquals("c", c.poll()));
        zoo.copied("HashMap", () -> new HashMap<>(Map.of("a", 1, "b", 2)));
        zoo.copied("LinkedHashMap in access order", () -> {
            LinkedHashMap<String, Integer> map = new LinkedHashMap<>(16, 0.75f, true);
            map.put("a", 1);
            map.put("b", 2);
            return map;
        }, (c, o) -> {
            c.get("a");
            Assertions.assertEquals(List.of("b", "a"), List.copyOf(c.keySet()));
            Assertions.assertEquals(List.of("a", "b"), List.copyOf(o.keySet()));
        });
        zoo.copied("TreeMap with a comparator lambda", () -> {
            TreeMap<String, Integer> map = new TreeMap<>(Comparator.comparing(String::length).thenComparing(s -> s));
            map.put("ccc", 3);
            map.put("a", 1);
            return map;
        }, (c, o) -> {
            c.put("bb", 2);
            Assertions.assertEquals(List.of("a", "bb", "ccc"), List.copyOf(c.keySet()));
        });
        zoo.copied("TreeSet", () -> new TreeSet<>(Set.of(3, 1, 2)));
        zoo.uncopyable("WeakHashMap", () -> new WeakHashMap<>(Map.of("a", 1)));
        // equals() compares the keys by identity, the keys are copied
        zoo.copiedWithoutEquals("IdentityHashMap", () -> {
            IdentityHashMap<Object, String> map = new IdentityHashMap<>();
            map.put(new Object(), "x");
            return map;
        }, (c, o) -> Assertions.assertEquals(1, c.size()));
        zoo.copied("EnumMap", () -> new EnumMap<>(Map.of(TimeUnit.SECONDS, "s")));
        zoo.copied("EnumSet", () -> EnumSet.of(TimeUnit.SECONDS, TimeUnit.DAYS));
        zoo.copied("BitSet", () -> BitSet.valueOf(new long[] {5}));
        zoo.copied("Hashtable", () -> new Hashtable<>(Map.of("a", 1)));
        zoo.copied("Vector", () -> new Vector<>(List.of(1)));
        zoo.copied("Stack", () -> {
            Stack<Integer> stack = new Stack<>();
            stack.push(1);
            return stack;
        });
        zoo.copied("Properties with defaults", () -> {
            Properties defaults = new Properties();
            defaults.setProperty("d", "1");
            Properties properties = new Properties(defaults);
            properties.setProperty("p", "2");
            return properties;
        }, (c, o) -> Assertions.assertEquals("12", c.getProperty("d") + c.getProperty("p")));
        zoo.copied("Collections.unmodifiableList", () -> Collections.unmodifiableList(new ArrayList<>(List.of(1))));
        zoo.copied("Collections.synchronizedMap", () -> Collections.synchronizedMap(new HashMap<>(Map.of("a", 1))),
            (c, o) -> Assertions.assertEquals(1, c.get("a")));
        zoo.copied("Collections.checkedList", () -> Collections.checkedList(new ArrayList<>(List.of("a")),
            String.class));
        zoo.copied("Collections.nCopies", () -> Collections.nCopies(3, "x"));
        zoo.copied("Collections.singletonMap", () -> Collections.singletonMap("k", "v"));
        zoo.copied("Arrays.asList", () -> Arrays.asList(1, 2, 3));
        zoo.copied("List.of(5)", () -> List.of(1, 2, 3, 4, 5));
        zoo.copied("Set.of(4)", () -> Set.of(1, 2, 3, 4));
        zoo.copied("Map.of(3)", () -> Map.of(1, 1, 2, 2, 3, 3));
        zoo.copied("Map.entry", () -> Map.entry("k", "v"));
        zoo.copied("AbstractMap.SimpleEntry", () -> new AbstractMap.SimpleEntry<>("k", "v"));
        zoo.copied("subList", () -> new ArrayList<>(List.of(1, 2, 3, 4)).subList(1, 3), (c, o) -> {
            c.add(9);
            Assertions.assertEquals(2, o.size());
        });
        zoo.copied("HashMap.keySet()", () -> new HashMap<>(Map.of("a", 1, "b", 2)).keySet(), (c, o) -> {
            c.remove("a");
            Assertions.assertEquals(2, o.size());
        });
        zoo.copied("HashMap.entrySet()", () -> new HashMap<>(Map.of("a", 1)).entrySet());
        zoo.copied("List.reversed()", () -> new ArrayList<>(List.of(1, 2, 3)).reversed(),
            (c, o) -> Assertions.assertEquals(3, c.getFirst()));
        zoo.copied("iterator in the middle", () -> {
            Iterator<Integer> iterator = new ArrayList<>(List.of(1, 2, 3)).iterator();
            iterator.next();
            return iterator;
        }, (c, o) -> Assertions.assertEquals(o.next(), c.next()));
        zoo.copied("Stream, not consumed", () -> Stream.of(1, 2, 3).map(i -> i * 2),
            (c, o) -> Assertions.assertEquals(o.toList(), c.toList()));
        zoo.copied("IntStream.range", () -> IntStream.range(0, 5), (c, o) -> Assertions.assertEquals(10, c.sum()));
        zoo.copied("Spliterator", () -> List.of(1, 2, 3).spliterator());
        zoo.copied("Random", () -> new Random(42), (c, o) -> Assertions.assertEquals(o.nextInt(), c.nextInt()));
        zoo.copied("SplittableRandom", () -> new SplittableRandom(42),
            (c, o) -> Assertions.assertEquals(o.nextInt(), c.nextInt()));
        zoo.copied("RandomGenerator L64X128MixRandom", () -> RandomGenerator.of("L64X128MixRandom"),
            (c, o) -> Assertions.assertEquals(o.nextInt(), c.nextInt()));
        zoo.shared("ThreadLocalRandom.current()", ThreadLocalRandom::current);
        zoo.shared("UUID", UUID::randomUUID);
        zoo.shared("Locale", () -> Locale.GERMANY);
        zoo.shared("Currency", () -> Currency.getInstance("EUR"));
        zoo.copied("Date", Date::new);
        zoo.copied("Calendar", Calendar::getInstance);
        zoo.copied("TimeZone", () -> TimeZone.getTimeZone("Europe/Minsk"));
        zoo.copied("Scanner over a string after a token", () -> {
            Scanner scanner = new Scanner("1 2 3");
            scanner.nextInt();
            return scanner;
        }, (c, o) -> Assertions.assertEquals(o.nextInt(), c.nextInt()));
        zoo.copied("StringJoiner", () -> new StringJoiner(",").add("a"), (c, o) -> {
            c.add("b");
            Assertions.assertEquals("a,b", c.toString());
            Assertions.assertEquals("a", o.toString());
        });
        zoo.copied("Formatter over a StringBuilder", () -> new Formatter(new StringBuilder()).format("%d", 1),
            (c, o) -> {
                c.format("%d", 2);
                Assertions.assertEquals("12", c.toString());
                Assertions.assertEquals("1", o.toString());
            });
        zoo.copied("HexFormat", () -> HexFormat.ofDelimiter(":"));
        zoo.shared("Base64.Encoder", Base64::getEncoder);
        zoo.uncopyable("Timer", () -> new Timer(true), Timer::cancel);
    }

    private static void concurrency(JdkZoo zoo) {
        zoo.section("java.util.concurrent");
        zoo.copied("ConcurrentHashMap", () -> new ConcurrentHashMap<>(Map.of("a", 1)));
        zoo.copied("ConcurrentSkipListMap with a comparator", () -> {
            ConcurrentSkipListMap<String, Integer> map = new ConcurrentSkipListMap<>(Comparator.reverseOrder());
            map.put("a", 1);
            map.put("b", 2);
            return map;
        }, (c, o) -> Assertions.assertEquals("b", c.firstKey()));
        zoo.copied("CopyOnWriteArrayList", () -> new CopyOnWriteArrayList<>(List.of(1)));
        zoo.copied("LinkedBlockingQueue", () -> new LinkedBlockingQueue<>(List.of(1, 2)), (c, o) -> {
            Assertions.assertEquals(1, c.poll());
            Assertions.assertEquals(2, o.size());
        });
        zoo.copied("ArrayBlockingQueue", () -> new ArrayBlockingQueue<>(4, false, List.of(1, 2)), (c, o) -> {
            c.offer(3);
            Assertions.assertEquals(3, c.size());
            Assertions.assertEquals(2, o.size());
        });
        zoo.copied("DelayQueue", () -> {
            DelayQueue<Job> queue = new DelayQueue<>();
            queue.add(new Job(100));
            return queue;
        }, (c, o) -> Assertions.assertEquals(1, c.size()));
        zoo.copied("SynchronousQueue", SynchronousQueue::new);
        zoo.copied("LinkedTransferQueue", () -> new LinkedTransferQueue<>(List.of(1)));
        zoo.copied("ConcurrentLinkedDeque", () -> new ConcurrentLinkedDeque<>(List.of(1, 2)));
        zoo.copied("AtomicInteger", () -> new AtomicInteger(1), (c, o) -> {
            c.incrementAndGet();
            Assertions.assertEquals(1, o.get());
        });
        zoo.copied("AtomicLong", () -> new AtomicLong(1));
        zoo.copied("AtomicBoolean", () -> new AtomicBoolean(true));
        zoo.copied("AtomicReference", () -> new AtomicReference<>(new ArrayList<>(List.of(1))), (c, o) -> {
            Assertions.assertNotSame(o.get(), c.get());
            Assertions.assertEquals(o.get(), c.get());
        });
        zoo.copied("AtomicIntegerArray", () -> new AtomicIntegerArray(new int[] {1, 2}));
        zoo.copied("AtomicReferenceArray", () -> new AtomicReferenceArray<>(new String[] {"a"}));
        zoo.copied("AtomicStampedReference", () -> new AtomicStampedReference<>("a", 7),
            (c, o) -> Assertions.assertEquals(7, c.getStamp()));
        zoo.copied("AtomicMarkableReference", () -> new AtomicMarkableReference<>("a", true),
            (c, o) -> Assertions.assertTrue(c.isMarked()));
        zoo.copied("LongAdder", () -> {
            LongAdder adder = new LongAdder();
            adder.add(5);
            return adder;
        }, (c, o) -> Assertions.assertEquals(5, c.sum()));
        zoo.copied("DoubleAdder", DoubleAdder::new);
        zoo.copied("LongAccumulator with a lambda", () -> {
            LongAccumulator accumulator = new LongAccumulator(Long::max, 0);
            accumulator.accumulate(5);
            return accumulator;
        }, (c, o) -> {
            c.accumulate(9);
            Assertions.assertEquals(9, c.get());
            Assertions.assertEquals(5, o.get());
        });
        zoo.copied("AtomicIntegerFieldUpdater", () -> AtomicIntegerFieldUpdater.newUpdater(Counter.class, "value"),
            (c, o) -> {
                Counter counter = new Counter();
                c.incrementAndGet(counter);
                Assertions.assertEquals(1, counter.value);
            });
        zoo.copied("ReentrantLock, unlocked", ReentrantLock::new, (c, o) -> {
            c.lock();
            try {
                Assertions.assertTrue(o.tryLock());
                o.unlock();
            }
            finally {
                c.unlock();
            }
        });
        zoo.uncopyable("ReentrantLock, held by this thread", () -> {
            ReentrantLock lock = new ReentrantLock();
            lock.lock();
            return lock;
        }, ReentrantLock::unlock);
        zoo.copied("Condition of a lock", () -> new ReentrantLock().newCondition());
        zoo.copied("ReentrantReadWriteLock", ReentrantReadWriteLock::new);
        zoo.copied("StampedLock", StampedLock::new, (c, o) -> Assertions.assertNotEquals(0, c.tryOptimisticRead()));
        zoo.copied("Semaphore", () -> new Semaphore(3), (c, o) -> {
            c.acquire();
            Assertions.assertEquals(2, c.availablePermits());
            Assertions.assertEquals(3, o.availablePermits());
        });
        zoo.copied("CountDownLatch", () -> new CountDownLatch(2), (c, o) -> {
            c.countDown();
            Assertions.assertEquals(1, c.getCount());
            Assertions.assertEquals(2, o.getCount());
        });
        zoo.copied("CyclicBarrier with an action", () -> new CyclicBarrier(2, () -> { }));
        zoo.copied("Phaser", () -> new Phaser(1));
        zoo.copied("Exchanger", Exchanger::new);
        zoo.shared("TimeUnit", () -> TimeUnit.SECONDS);
        zoo.uncopyable("CompletableFuture, completed", () -> CompletableFuture.completedFuture("x"));
        zoo.uncopyable("Executors.newSingleThreadExecutor()", Executors::newSingleThreadExecutor,
            ExecutorService::shutdown);
        zoo.uncopyable("ForkJoinPool.commonPool()", ForkJoinPool::commonPool);
    }

    private static void timeAndText(JdkZoo zoo) {
        zoo.section("java.time, java.text, java.math, java.util.regex");
        zoo.shared("Instant", Instant::now);
        zoo.shared("ZonedDateTime", ZonedDateTime::now);
        zoo.shared("ZoneId", () -> ZoneId.of("Europe/Minsk"));
        zoo.copied("ZoneRules", () -> ZoneId.of("Europe/Minsk").getRules());
        zoo.shared("Duration", () -> Duration.ofSeconds(5));
        zoo.shared("Clock.systemUTC()", Clock::systemUTC);
        zoo.copied("Clock.fixed()", () -> Clock.fixed(Instant.EPOCH, ZoneId.of("UTC")));
        zoo.shared("DateTimeFormatter", () -> DateTimeFormatter.ofPattern("yyyy-MM-dd"));
        zoo.shared("TemporalAdjuster", TemporalAdjusters::lastDayOfMonth);
        zoo.copied("SimpleDateFormat", () -> new SimpleDateFormat("yyyy"));
        zoo.copied("DecimalFormat", () -> new DecimalFormat("#.00"));
        zoo.copied("NumberFormat of a currency", () -> NumberFormat.getCurrencyInstance(Locale.GERMANY),
            (c, o) -> Assertions.assertEquals(o.format(12.5), c.format(12.5)));
        zoo.copied("CompactNumberFormat", NumberFormat::getCompactNumberInstance,
            (c, o) -> Assertions.assertEquals(o.format(12500), c.format(12500)));
        zoo.copied("MessageFormat", () -> new MessageFormat("{0} items"),
            (c, o) -> Assertions.assertEquals("3 items", c.format(new Object[] {3})));
        zoo.copied("ChoiceFormat", () -> new ChoiceFormat("0#none|1#one|1<many"));
        zoo.copied("Collator", () -> Collator.getInstance(Locale.GERMAN),
            (c, o) -> Assertions.assertEquals(o.compare("a", "b"), c.compare("a", "b")));
        zoo.copied("BreakIterator with a text", () -> {
            BreakIterator iterator = BreakIterator.getWordInstance();
            iterator.setText("one two");
            return iterator;
        }, (c, o) -> Assertions.assertEquals(3, c.next()));
        zoo.copied("AttributedString", () -> {
            AttributedString text = new AttributedString("bold");
            text.addAttribute(TextAttribute.WEIGHT, TextAttribute.WEIGHT_BOLD);
            return text;
        }, (c, o) -> Assertions.assertEquals(TextAttribute.WEIGHT_BOLD, c.getIterator().getAttribute(
            TextAttribute.WEIGHT)));
        zoo.shared("BigDecimal", () -> new BigDecimal("1.50"));
        zoo.shared("BigInteger", () -> BigInteger.TWO.pow(100));
        zoo.shared("MathContext", () -> new MathContext(5, RoundingMode.HALF_UP));
        zoo.shared("Pattern", () -> Pattern.compile("a+b"));
        zoo.copied("Matcher after the first find", () -> {
            Matcher matcher = Pattern.compile("\\d+").matcher("1 22 333");
            matcher.find();
            return matcher;
        }, (c, o) -> {
            Assertions.assertTrue(c.find());
            Assertions.assertEquals("22", c.group());
            Assertions.assertTrue(o.find());
            Assertions.assertEquals("22", o.group());
        });
        zoo.copied("java.sql.Timestamp", () -> new Timestamp(0));
    }

    private static void io(JdkZoo zoo) throws IOException {
        zoo.section("java.io, java.nio, java.net, java.util.zip");
        Path file = Files.createTempFile("zoo", ".txt");
        file.toFile().deleteOnExit();
        Files.writeString(file, "line 1\nline 2\n");
        zoo.copied("ByteArrayInputStream after 2 bytes", () -> {
            ByteArrayInputStream in = new ByteArrayInputStream(new byte[] {1, 2, 3, 4});
            in.readNBytes(2);
            return in;
        }, (c, o) -> Assertions.assertEquals(o.read(), c.read()));
        zoo.copied("ByteArrayOutputStream", () -> {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            out.write(1);
            return out;
        }, (c, o) -> Assertions.assertEquals(1, c.size()));
        zoo.copied("StringReader after a char", () -> {
            StringReader reader = new StringReader("abc");
            reader.read();
            return reader;
        }, (c, o) -> Assertions.assertEquals('b', c.read()));
        zoo.copied("BufferedReader over a StringReader", () -> new BufferedReader(new StringReader("a\nb")),
            (c, o) -> Assertions.assertEquals("a", c.readLine()));
        zoo.copied("PushbackReader", () -> new PushbackReader(new StringReader("ab")));
        zoo.copied("StringWriter", StringWriter::new);
        zoo.copied("PrintWriter over a StringWriter", () -> new PrintWriter(new StringWriter()));
        zoo.copied("CharArrayWriter", CharArrayWriter::new);
        zoo.copied("DataOutputStream", () -> new DataOutputStream(new ByteArrayOutputStream()));
        zoo.copied("ObjectOutputStream over a byte array", () -> new ObjectOutputStream(new ByteArrayOutputStream()),
            (c, o) -> c.writeObject("x"));
        zoo.copied("PipedInputStream, connected", () -> new PipedInputStream(new PipedOutputStream()));
        // the streams of System.out and System.in, which the test runner replaces
        zoo.uncopyable("PrintStream over the standard output", () -> new PrintStream(
            new FileOutputStream(FileDescriptor.out)));
        zoo.uncopyable("BufferedInputStream over the standard input", () -> new BufferedInputStream(
            new FileInputStream(FileDescriptor.in)));
        zoo.shared("File", file::toFile);
        zoo.uncopyable("FileInputStream", () -> new FileInputStream(file.toFile()), FileInputStream::close);
        zoo.uncopyable("RandomAccessFile", () -> new RandomAccessFile(file.toFile(), "r"), RandomAccessFile::close);
        zoo.uncopyable("FileChannel", () -> FileChannel.open(file), FileChannel::close);
        zoo.uncopyable("Files.lines(), a stream over a file", () -> Files.lines(file), Stream::close);
        // the descriptors of the operating system are numbers in their fields: the clone of an open directory stream
        // hung or crashed after the original was closed, close() of a cloned watch service never returned
        zoo.uncopyable("DirectoryStream", () -> Files.newDirectoryStream(file.getParent()), DirectoryStream::close);
        zoo.uncopyable("Files.list(), a stream over a directory", () -> Files.list(file.getParent()), Stream::close);
        zoo.uncopyable("WatchService", () -> FileSystems.getDefault().newWatchService(), WatchService::close);
        zoo.shared("Path", () -> file);
        zoo.shared("FileSystems.getDefault()", FileSystems::getDefault);
        zoo.copied("ByteBuffer, heap, position 2", () -> ByteBuffer.wrap(new byte[] {1, 2, 3, 4}).position(2),
            (c, o) -> {
                c.put((byte) 9);
                Assertions.assertEquals(3, o.get(2));
            });
        zoo.uncopyable("ByteBuffer, direct", () -> ByteBuffer.allocateDirect(8));
        zoo.uncopyable("ByteBuffer, direct, slice", () -> ByteBuffer.allocateDirect(8).slice(2, 4));
        zoo.copied("ByteBuffer, read-only", () -> ByteBuffer.allocate(4).asReadOnlyBuffer());
        zoo.uncopyable("MappedByteBuffer", () -> {
            try (FileChannel channel = FileChannel.open(file)) {
                return channel.map(FileChannel.MapMode.READ_ONLY, 0, 4);
            }
        });
        zoo.copied("CharBuffer over a string", () -> CharBuffer.wrap("abc"));
        zoo.shared("ByteOrder", ByteOrder::nativeOrder);
        zoo.copied("CharsetEncoder", StandardCharsets.UTF_8::newEncoder,
            (c, o) -> Assertions.assertEquals(2, c.encode(CharBuffer.wrap("ab")).remaining()));
        zoo.shared("URI", () -> URI.create("https://example.com/a"));
        zoo.shared("InetAddress", InetAddress::getLoopbackAddress);
        zoo.shared("InetSocketAddress, unresolved", () -> InetSocketAddress.createUnresolved("example.com", 80));
        zoo.uncopyable("Socket, not connected", Socket::new, Socket::close);
        zoo.uncopyable("ServerSocket, bound", () -> new ServerSocket(0), ServerSocket::close);
        zoo.uncopyable("HttpClient", HttpClient::newHttpClient, HttpClient::close);
        // has fields of Optional, a value class on JDK 28 with --enable-preview
        zoo.copiedIf(!ValueClasses.isValue(Optional.class), "HttpRequest",
            () -> HttpRequest.newBuilder(URI.create("https://example.com")).GET().build(), null);
        zoo.uncopyable("URLConnection, not connected", () -> URI.create("https://example.com").toURL()
            .openConnection());
        zoo.copied("CookieManager", CookieManager::new);
        zoo.copied("CRC32 after an update", () -> {
            CRC32 crc = new CRC32();
            crc.update(new byte[] {1, 2});
            return crc;
        }, (c, o) -> Assertions.assertEquals(o.getValue(), c.getValue()));
        zoo.copied("Adler32", Adler32::new);
        zoo.uncopyable("Deflater", Deflater::new, Deflater::end);
        zoo.uncopyable("Inflater", Inflater::new, Inflater::end);
        zoo.uncopyable("GZIPOutputStream", () -> new GZIPOutputStream(new ByteArrayOutputStream()),
            GZIPOutputStream::close);
        zoo.copied("ZipEntry", () -> new ZipEntry("a.txt"));
    }

    private static void security(JdkZoo zoo) throws GeneralSecurityException {
        zoo.section("java.security, javax.crypto");
        zoo.shared("SecureRandom", SecureRandom::new);
        zoo.copied("MessageDigest after an update", () -> {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            digest.update("abc".getBytes(StandardCharsets.UTF_8));
            return digest;
        }, (c, o) -> Assertions.assertArrayEquals(o.digest(), c.digest()));
        KeyPair keyPair = KeyPairGenerator.getInstance("RSA").generateKeyPair();
        zoo.copied("RSA KeyPair", () -> keyPair, (c, o) -> {
            Signature signature = Signature.getInstance("SHA256withRSA");
            signature.initSign(c.getPrivate());
            signature.update(new byte[] {1});
            byte[] signed = signature.sign();
            signature.initVerify(o.getPublic());
            signature.update(new byte[] {1});
            Assertions.assertTrue(signature.verify(signed));
        });
        zoo.copied("Signature, initialized", () -> {
            Signature signature = Signature.getInstance("SHA256withRSA");
            signature.initSign(keyPair.getPrivate());
            return signature;
        });
        SecretKey key = KeyGenerator.getInstance("AES").generateKey();
        zoo.shared("SecretKey", () -> key);
        zoo.copied("Cipher AES/ECB, initialized", () -> {
            Cipher cipher = Cipher.getInstance("AES/ECB/PKCS5Padding");
            cipher.init(Cipher.ENCRYPT_MODE, key);
            return cipher;
        }, (c, o) -> Assertions.assertArrayEquals(o.doFinal(new byte[] {1}), c.doFinal(new byte[] {1})));
        zoo.copied("Mac after an update", () -> {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(new byte[] {1, 2, 3}, "HmacSHA256"));
            mac.update(new byte[] {1});
            return mac;
        }, (c, o) -> Assertions.assertArrayEquals(o.doFinal(), c.doFinal()));
        zoo.copied("KeyStore, loaded", () -> {
            KeyStore store = KeyStore.getInstance("PKCS12");
            store.load(null, null);
            return store;
        }, (c, o) -> Assertions.assertEquals(0, c.size()));
        zoo.shared("Provider SUN", () -> Security.getProvider("SUN"));
        zoo.shared("ProtectionDomain of a class", JdkZooTest.class::getProtectionDomain);
    }

    private static void misc(JdkZoo zoo) {
        zoo.section("logging, beans, XML, management, JFR");
        zoo.shared("java.util.logging.Logger", () -> Logger.getLogger("zoo"));
        zoo.shared("Level", () -> Level.INFO);
        zoo.copied("LogRecord", () -> new LogRecord(Level.INFO, "message"));
        // a ConsoleHandler writes to System.err, which the test runner replaces
        zoo.uncopyable("StreamHandler over the standard error", () -> new StreamHandler(
            new FileOutputStream(FileDescriptor.err), new SimpleFormatter()));
        zoo.copied("PropertyChangeSupport with a listener", () -> {
            PropertyChangeSupport support = new PropertyChangeSupport("bean");
            support.addPropertyChangeListener(event -> { });
            return support;
        }, (c, o) -> Assertions.assertEquals(1, c.getPropertyChangeListeners().length));
        zoo.uncopyable("PropertyDescriptor", () -> new PropertyDescriptor("x", Point.class, "getX", null));
        zoo.uncopyable("BeanInfo", () -> Introspector.getBeanInfo(Point.class));
        zoo.copied("DOM Document", () -> {
            Document document = DocumentBuilderFactory.newInstance().newDocumentBuilder().newDocument();
            Element root = document.createElement("root");
            root.setAttribute("a", "1");
            root.appendChild(document.createElement("child")).setTextContent("text");
            document.appendChild(root);
            return document;
        }, (c, o) -> {
            c.getDocumentElement().setAttribute("a", "2");
            Assertions.assertEquals("text", c.getDocumentElement().getTextContent());
            Assertions.assertEquals("1", o.getDocumentElement().getAttribute("a"));
        });
        zoo.copied("DocumentBuilderFactory", DocumentBuilderFactory::newInstance);
        zoo.copied("XPath", () -> XPathFactory.newInstance().newXPath());
        zoo.copied("Transformer", () -> TransformerFactory.newInstance().newTransformer());
        zoo.copied("XMLGregorianCalendar", () -> DatatypeFactory.newInstance().newXMLGregorianCalendar("2026-12-04"));
        zoo.copied("ObjectName", () -> new ObjectName("zoo:type=Test"));
        zoo.shared("MemoryMXBean", ManagementFactory::getMemoryMXBean);
        zoo.shared("RuntimeMXBean", ManagementFactory::getRuntimeMXBean);
        zoo.uncopyable("MBeanServer", ManagementFactory::getPlatformMBeanServer);
        zoo.uncopyable("Recording of JFR, new", Recording::new, Recording::close);
    }

    private static void awt(JdkZoo zoo) {
        zoo.section("AWT, headless");
        zoo.copied("Color", () -> new Color(10, 20, 30, 40));
        zoo.shared("Color.RED", () -> Color.RED);
        zoo.shared("Font", () -> new Font("Dialog", Font.BOLD, 12));
        zoo.shared("Font with attributes", () -> new Font(Map.of(TextAttribute.WEIGHT, TextAttribute.WEIGHT_BOLD,
            TextAttribute.SIZE, 14f)));
        // refers to the font of the platform, which keeps its glyphs by soft references
        zoo.shared("Font used for text", () -> {
            Font font = new Font("Dialog", Font.PLAIN, 12);
            new TextLayout("text", font, new FontRenderContext(null, true, true));
            return font;
        });
        zoo.shared("FontUIResource", () -> new FontUIResource("Dialog", Font.PLAIN, 12));
        zoo.copied("Point", () -> new Point(1, 2));
        zoo.copied("Dimension", () -> new Dimension(3, 4));
        zoo.copied("Rectangle", () -> new Rectangle(1, 2, 3, 4));
        zoo.copied("Insets", () -> new Insets(1, 2, 3, 4));
        zoo.copied("Polygon", () -> new Polygon(new int[] {0, 1, 2}, new int[] {0, 2, 0}, 3),
            (c, o) -> Assertions.assertTrue(c.contains(1, 1)));
        zoo.copied("BasicStroke", () -> new BasicStroke(2f));
        zoo.copied("GradientPaint", () -> new GradientPaint(0, 0, Color.RED, 10, 10, Color.BLUE));
        zoo.shared("AlphaComposite", () -> AlphaComposite.SrcOver);
        zoo.copied("AffineTransform", () -> AffineTransform.getRotateInstance(1));
        zoo.copied("GeneralPath", () -> {
            GeneralPath path = new GeneralPath();
            path.moveTo(0, 0);
            path.lineTo(5, 5);
            return path;
        }, (c, o) -> Assertions.assertEquals(o.getBounds2D(), c.getBounds2D()));
        zoo.copied("Area", () -> new Area(new Ellipse2D.Double(0, 0, 10, 10)),
            (c, o) -> Assertions.assertTrue(c.contains(5, 5)));
        zoo.copied("RenderingHints", () -> new RenderingHints(RenderingHints.KEY_ANTIALIASING,
            RenderingHints.VALUE_ANTIALIAS_ON), (c, o) -> Assertions.assertSame(RenderingHints.VALUE_ANTIALIAS_ON,
                c.get(RenderingHints.KEY_ANTIALIASING)));
        zoo.copied("BufferedImage ARGB", () -> {
            BufferedImage image = new BufferedImage(4, 4, BufferedImage.TYPE_INT_ARGB);
            image.setRGB(1, 1, 0xff00ff00);
            return image;
        }, (c, o) -> {
            c.setRGB(1, 1, 0xffff0000);
            Assertions.assertEquals(0xff00ff00, o.getRGB(1, 1));
        });
        zoo.uncopyable("Graphics2D of a BufferedImage", () -> new BufferedImage(4, 4, BufferedImage.TYPE_INT_RGB)
            .createGraphics(), Graphics::dispose);
        zoo.copied("FontRenderContext", () -> new FontRenderContext(null, true, true));
        zoo.uncopyable("TextLayout", () -> new TextLayout("text", new Font("Dialog", Font.PLAIN, 12),
            new FontRenderContext(null, true, true)));
        zoo.uncopyable("Toolkit", Toolkit::getDefaultToolkit);
        zoo.shared("Cursor", () -> Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        zoo.shared("ColorSpace sRGB", () -> ColorSpace.getInstance(ColorSpace.CS_sRGB));
        zoo.shared("ICC_Profile", () -> ICC_Profile.getInstance(ColorSpace.CS_sRGB));
        zoo.copied("ConvolveOp", () -> new ConvolveOp(new Kernel(1, 1, new float[] {1f})));
        zoo.shared("DataFlavor", () -> DataFlavor.stringFlavor);
        zoo.copied("StringSelection", () -> new StringSelection("text"),
            (c, o) -> Assertions.assertEquals("text", c.getTransferData(DataFlavor.stringFlavor)));
        zoo.copied("GridBagConstraints", GridBagConstraints::new);
    }

    private static void swing(JdkZoo zoo) {
        zoo.section("Swing, headless");
        // components reach the thread group of their AppContext, which newer JDKs have not
        boolean noAppContext = !hasClass("sun.awt.AppContext");
        zoo.copiedIf(noAppContext, "JButton", () -> new JButton("ok"),
            (c, o) -> Assertions.assertEquals("ok", c.getText()));
        zoo.copiedIf(noAppContext, "JPanel with children and a listener", () -> {
            JPanel panel = new JPanel(new BorderLayout());
            JButton button = new JButton("ok");
            button.addActionListener(event -> button.setText("clicked"));
            panel.add(button, BorderLayout.CENTER);
            panel.add(new JLabel("label"), BorderLayout.NORTH);
            panel.setBorder(BorderFactory.createTitledBorder("title"));
            return panel;
        }, (c, o) -> {
            Assertions.assertEquals(2, c.getComponentCount());
            Assertions.assertSame(c, c.getComponent(0).getParent());
            JButton button = (JButton) c.getComponent(0);
            button.doClick();
            Assertions.assertEquals("clicked", button.getText());
            Assertions.assertEquals("ok", ((JButton) o.getComponent(0)).getText());
        });
        zoo.copiedIf(noAppContext, "JTable with a model", () -> new JTable(new DefaultTableModel(
            new Object[][] {{"a", 1}}, new Object[] {"name", "value"})), (c, o) -> {
                c.setValueAt("b", 0, 0);
                Assertions.assertEquals("b", c.getValueAt(0, 0));
                Assertions.assertEquals("a", o.getValueAt(0, 0));
            });
        zoo.copiedIf(noAppContext, "JTree", () -> new JTree(new DefaultMutableTreeNode("root")),
            (c, o) -> Assertions.assertEquals("root", c.getModel().getRoot().toString()));
        zoo.copiedIf(noAppContext, "JList", () -> {
            DefaultListModel<String> model = new DefaultListModel<>();
            model.addElement("a");
            return new JList<>(model);
        }, (c, o) -> Assertions.assertEquals("a", c.getModel().getElementAt(0)));
        zoo.uncopyable("JComboBox", () -> new JComboBox<>(new String[] {"a", "b"}));
        zoo.uncopyable("JTextArea", () -> new JTextArea("text"));
        zoo.uncopyable("JTextPane with a bold style", () -> {
            JTextPane pane = new JTextPane();
            SimpleAttributeSet bold = new SimpleAttributeSet();
            StyleConstants.setBold(bold, true);
            pane.getStyledDocument().insertString(0, "bold", bold);
            return pane;
        });
        zoo.copied("SimpleAttributeSet, bold", () -> {
            SimpleAttributeSet set = new SimpleAttributeSet();
            StyleConstants.setBold(set, true);
            return set;
        }, (c, o) -> Assertions.assertTrue(StyleConstants.isBold(c)));
        zoo.copied("ImageIcon", () -> new ImageIcon(new BufferedImage(2, 2, BufferedImage.TYPE_INT_RGB)),
            (c, o) -> Assertions.assertEquals(2, c.getIconWidth()));
        zoo.copied("AbstractAction", () -> new AbstractAction("act") {
            @Override
            public void actionPerformed(ActionEvent event) {
            }
        }, (c, o) -> Assertions.assertEquals("act", c.getValue(Action.NAME)));
        zoo.copied("KeyStroke", () -> KeyStroke.getKeyStroke("control S"));
        zoo.copied("UndoManager", UndoManager::new);
        zoo.copied("UIManager.getLookAndFeel()", UIManager::getLookAndFeel);
        zoo.copied("javax.swing.Timer, not started", () -> new javax.swing.Timer(1000, event -> { }));
        zoo.uncopyable("SwingWorker", () -> new SwingWorker<String, Void>() {
            @Override
            protected String doInBackground() {
                return "x";
            }
        });
    }

    private static boolean hasClass(String name) {
        try {
            Class.forName(name, false, JdkZooTest.class.getClassLoader());
            return true;
        }
        catch (ClassNotFoundException e) {
            return false;
        }
    }

    private static void canonicalConstants(JdkZoo zoo) {
        zoo.section("canonical constants compared by identity");
        zoo.shared("RenderingHints.KEY_ANTIALIASING", () -> RenderingHints.KEY_ANTIALIASING);
        zoo.shared("TextAttribute.WEIGHT", () -> TextAttribute.WEIGHT);
        zoo.shared("StyleConstants.Bold", () -> StyleConstants.Bold);
        zoo.shared("DateFormat.Field.YEAR", () -> DateFormat.Field.YEAR);
        zoo.shared("NumberFormat.Field.INTEGER", () -> NumberFormat.Field.INTEGER);
        zoo.shared("Character.UnicodeScript", () -> Character.UnicodeScript.LATIN);
        zoo.copied("map with keys of RenderingHints", () -> new HashMap<>(Map.of(RenderingHints.KEY_RENDERING,
            RenderingHints.VALUE_RENDER_QUALITY)), (c, o) -> Assertions.assertSame(
                RenderingHints.VALUE_RENDER_QUALITY, c.get(RenderingHints.KEY_RENDERING)));
    }

}
