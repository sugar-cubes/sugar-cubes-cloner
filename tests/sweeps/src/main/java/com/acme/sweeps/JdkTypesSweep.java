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
package com.acme.sweeps;

import java.io.*;
import java.lang.reflect.*;
import java.math.*;
import java.net.*;
import java.nio.*;
import java.nio.charset.*;
import java.security.*;
import java.text.*;
import java.time.*;
import java.time.chrono.*;
import java.time.format.*;
import java.time.temporal.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import java.util.concurrent.locks.*;
import java.util.function.*;
import java.util.regex.*;
import java.util.stream.*;

import io.github.sugarcubes.cloner.*;

/**
 * Sweep over JDK types which are not collections: the object is cloned, then the same use (which mutates and reports)
 * runs on the clone and on the original; the reports must be equal, so the clone has the state of the original and
 * does not share it. Args: toolset, mode.
 */
public final class JdkTypesSweep {

    /**
     * Where the report is printed: the test reads it here, the standard output stays what it is.
     */
    public static java.io.PrintStream report = System.out;

    private JdkTypesSweep() {
    }

    static Cloner cloner;
    static int ok, bad, failed;
    static final Set<String> EXPECT_FAIL = new HashSet<>();

    interface Make<T> { T make() throws Throwable; }
    interface Use<T> { Object use(T object) throws Throwable; }

    static String shortMessage(Throwable e) {
        String m = String.valueOf(e.getMessage()).replaceAll("\\s+", " ");
        Throwable c = e.getCause();
        return e.getClass().getSimpleName() + ": " + (m.length() > 170 ? m.substring(0, 170) + "..." : m)
            + (c != null ? " <- " + c.getClass().getSimpleName() : "");
    }

    static String render(Object o) {
        if (o instanceof Object[]) {
            return Arrays.deepToString((Object[]) o);
        }
        if (o instanceof byte[]) {
            return Arrays.toString((byte[]) o);
        }
        if (o instanceof int[]) {
            return Arrays.toString((int[]) o);
        }
        if (o instanceof char[]) {
            return new String((char[]) o);
        }
        return String.valueOf(o);
    }

    static <T> String run(Use<T> use, T object) {
        try {
            return render(use.use(object));
        }
        catch (Throwable e) {
            return "!" + e;
        }
    }

    /** Clone, use the clone, use the original: the reports are equal. */
    static <T> void c(String name, Make<T> make, Use<T> use) {
        T original;
        try {
            original = make.make();
        }
        catch (Throwable e) {
            report.println("SKIP " + name + " | " + shortMessage(e));
            return;
        }
        T clone;
        try {
            clone = cloner.clone(original);
        }
        catch (Throwable e) {
            failed++;
            report.println("CLONEFAIL " + name + " | " + shortMessage(e));
            return;
        }
        String cloneReport = run(use, clone);
        String originalReport = run(use, original);
        if (cloneReport.equals(originalReport)) {
            ok++;
        }
        else {
            bad++;
            report.println("DIFF " + name + " | original: " + originalReport + " | clone: " + cloneReport);
        }
    }

    /** The clone is the same instance. */
    static void same(String name, Make<Object> make) {
        try {
            Object original = make.make();
            Object[] holder = cloner.clone(new Object[] {original});
            if (holder[0] == original) {
                ok++;
            }
            else {
                bad++;
                report.println("DIFF " + name + " | not the same instance: " + original.getClass().getName());
            }
        }
        catch (Throwable e) {
            failed++;
            report.println("CLONEFAIL " + name + " | " + shortMessage(e));
        }
    }

    /** The clone is another instance. */
    static void copied(String name, Make<Object> make) {
        try {
            Object original = make.make();
            Object[] holder = cloner.clone(new Object[] {original});
            if (holder[0] != original && holder[0].getClass() == original.getClass()) {
                ok++;
            }
            else {
                bad++;
                report.println("DIFF " + name + " | the same instance: " + original.getClass().getName());
            }
        }
        catch (Throwable e) {
            failed++;
            report.println("CLONEFAIL " + name + " | " + shortMessage(e));
        }
    }

    /** Cloning fails with UncopyableObjectException. */
    static void uncopyable(String name, Make<Object> make) {
        try {
            Object original = make.make();
            cloner.clone(new Object[] {original});
            bad++;
            report.println("DIFF " + name + " | cloned, expected UncopyableObjectException");
        }
        catch (UncopyableObjectException e) {
            ok++;
        }
        catch (Throwable e) {
            bad++;
            report.println("DIFF " + name + " | expected UncopyableObjectException, got " + shortMessage(e));
        }
    }

    enum Color { RED, GREEN { @Override String code() { return "g"; } }; String code() { return "x"; } }

    interface Greeter { String greet(String name); int count(); }

    static final class Counter implements InvocationHandler, Serializable {
        int calls;
        final List<String> names = new ArrayList<>();
        @Override public Object invoke(Object proxy, Method method, Object[] args) {
            switch (method.getName()) {
                case "greet": calls++; names.add((String) args[0]); return "hello " + args[0] + " " + calls;
                case "count": return calls;
                case "toString": return "proxy" + names;
                case "hashCode": return 1;
                case "equals": return proxy == args[0];
                default: return null;
            }
        }
    }

    @java.lang.annotation.Retention(java.lang.annotation.RetentionPolicy.RUNTIME)
    @interface Marker { String value() default "m"; int[] numbers() default {1, 2}; }

    @Marker(value = "x", numbers = {3})
    static class Annotated { }

    static final class Box { Object value; Box(Object value) { this.value = value; } }

    static class Holder {
        final List<String> items = new ArrayList<>(Arrays.asList("a", "b"));
        int base = 10;
        final Supplier<Integer> size = () -> items.size() + base;
        final Function<String, String> bound = this::decorate;
        final Runnable adder = () -> items.add("x");
        final Supplier<String> staticRef = Holder::constant;
        final Function<String, Integer> unbound = String::length;
        final Comparator<String> jdk = Comparator.comparing(String::length);
        final Predicate<String> composed = ((Predicate<String>) String::isEmpty).negate().and(s -> s.length() < base);
        String decorate(String s) { return "<" + s + items.size() + ">"; }
        static String constant() { return "const"; }
    }

    static Object call(Object target, String method, Class<?>[] types, Object... args) throws Throwable {
        try {
            Method m = target.getClass().getMethod(method, types);
            m.setAccessible(true);
            return m.invoke(target, args);
        }
        catch (InvocationTargetException e) {
            throw e.getCause();
        }
    }

    public static void main(String[] args) throws Throwable {
        String toolsetName = args.length > 0 ? args[0] : "defaults";
        String mode = args.length > 1 ? args[1] : "SEQUENTIAL";
        ok = 0;
        bad = 0;
        failed = 0;
        Toolset toolset;
        switch (toolsetName) {
            case "defaults": toolset = Toolsets.defaults(); break;
            case "conservative": toolset = Toolsets.conservative(); break;
            case "reflection": toolset = Toolsets.reflection(); break;
            case "unsafe": toolset = Toolsets.unsafe(); break;
            default: throw new IllegalArgumentException(toolsetName);
        }
        report.println("# java " + System.getProperty("java.version") + " toolset " + toolset + " mode " + mode);
        cloner = Cloners.builder().toolset(toolset).mode(CloningMode.valueOf(mode)).build();
        TimeZone.setDefault(TimeZone.getTimeZone("Europe/Berlin"));
        Locale.setDefault(Locale.US);
        System.setProperty("java.awt.headless", "true");

        langAndArrays();
        utilTypes();
        iterators();
        streams();
        concurrent();
        time();
        text();
        regex();
        ioNio();
        net();
        reflectAndLambdas();
        security();
        desktopAndXml();
        shared();
        uncopyables();

        report.println("# ok " + ok + ", diff " + bad + ", clone failed " + failed);
    }

    static void langAndArrays() {
        c("StringBuilder", () -> new StringBuilder("abc"), s -> s.append("d").reverse().insert(0, 'x') + " " + s.length());
        c("StringBuilder utf16", () -> new StringBuilder("abЖ"), s -> s.append("dЗ").reverse() + " " + s.length());
        c("StringBuilder empty", () -> new StringBuilder(), s -> s.append("d").toString());
        c("StringBuffer", () -> new StringBuffer("abc"), s -> { s.toString(); return s.append("d").reverse() + " " + s.length(); });
        c("StringBuffer cached", () -> { StringBuffer s = new StringBuffer("abc"); s.toString(); return s; }, s -> s.append("d") + "|" + s);
        c("int[][]", () -> new int[][] {{1, 2}, {3}}, a -> { a[0][0] = 9; return Arrays.deepToString(a); });
        c("Object[] nested", () -> new Object[] {"a", new Object[] {1, new StringBuilder("x")}, null}, a -> { ((StringBuilder) ((Object[]) a[1])[1]).append("y"); return Arrays.deepToString(a); });
        c("Object[] self", () -> { Object[] a = new Object[2]; a[0] = a; a[1] = "x"; return a; }, a -> a[0] == a);
        c("String[]", () -> new String[] {"a", "b"}, a -> { a[0] = "z"; return a; });
        c("enum[]", () -> Color.values(), a -> { a[0] = Color.GREEN; return a; });
        c("Integer[]", () -> new Integer[] {1, 1000, null}, a -> { a[2] = 5; return a; });
        c("char[]", () -> "hello".toCharArray(), a -> { a[0] = 'j'; return a; });
        c("array covariance", () -> (Object[]) new Number[] {1, 2L, new BigDecimal("3.5")}, a -> a.getClass().getSimpleName() + Arrays.toString(a));
        c("multi empty", () -> new String[0][0], a -> a.length);
        c("array of arrays shared row", () -> { int[] row = {1}; return new int[][] {row, row}; }, a -> { a[0][0] = 7; return a[1][0] + " " + (a[0] == a[1]); });
        c("Optional", () -> Optional.of(new StringBuilder("o")), o -> o.get().append("p") + " " + o.isPresent());
        c("Optional.empty", () -> new Object[] {Optional.empty(), OptionalInt.empty(), OptionalLong.empty(), OptionalDouble.empty()},
            a -> (a[0] == Optional.empty()) + " " + ((Optional<?>) a[0]).isPresent() + " " + a[1].equals(OptionalInt.empty()) + " " + a[0].equals(Optional.empty()));
        c("OptionalInt", () -> OptionalInt.of(5), o -> o.getAsInt() + " " + o);
        c("enum identity", () -> new Object[] {Color.RED, Color.GREEN, TimeUnit.DAYS}, a -> (a[0] == Color.RED) + " " + (a[1] == Color.GREEN) + " " + ((Color) a[1]).code());
        c("Class identity", () -> new Object[] {String.class, int.class, int[].class}, a -> a[0] == String.class && a[1] == int.class);
        c("boxed", () -> new Object[] {1, 100000, 1L, 2.5, 'c', true, (byte) 1, (short) 2, 3.5f, "s"}, a -> Arrays.toString(a));
        c("BigInteger/BigDecimal", () -> new Object[] {new BigInteger("123456789012345678901234567890"), new BigDecimal("1.50"), MathContext.DECIMAL64, RoundingMode.HALF_UP},
            a -> ((BigInteger) a[0]).multiply(BigInteger.TEN) + " " + ((BigDecimal) a[1]).setScale(1, (RoundingMode) a[3]) + " " + a[2]);
        c("StackTraceElement", () -> new Throwable().getStackTrace()[0], e -> e.toString() + e.hashCode() + e.getLineNumber());
        c("ProcessBuilder", () -> new ProcessBuilder("true").inheritIO().directory(new File("/tmp")), pb -> {
            pb.environment().put("ZOO", "1");
            Process p = pb.start();
            return p.waitFor() + " " + pb.command() + " " + pb.redirectInput() + pb.redirectOutput() + " " + pb.environment().get("ZOO");
        });
        c("ProcessBuilder.Redirect", () -> new Object[] {ProcessBuilder.Redirect.INHERIT, ProcessBuilder.Redirect.PIPE, ProcessBuilder.Redirect.DISCARD, ProcessBuilder.Redirect.to(new File("/tmp/x")), ProcessBuilder.Redirect.appendTo(new File("/tmp/y"))},
            a -> (a[0] == ProcessBuilder.Redirect.INHERIT) + " " + (a[1] == ProcessBuilder.Redirect.PIPE) + " " + (a[2] == ProcessBuilder.Redirect.DISCARD) + " " + a[3] + a[4] + a[3].equals(ProcessBuilder.Redirect.to(new File("/tmp/x"))));
        c("Runtime.Version", () -> Runtime.version(), v -> v.toString() + v.feature() + v.equals(Runtime.version()));
        c("StackWalker", () -> StackWalker.getInstance(StackWalker.Option.RETAIN_CLASS_REFERENCE), w -> w.walk(s -> s.count()) > 0);
        c("ModuleDescriptor", () -> Object.class.getModule().getDescriptor(), d -> d.name() + d.exports().size() + d.equals(Object.class.getModule().getDescriptor()));
        c("Character.Subset/UnicodeBlock", () -> new Object[] {Character.UnicodeBlock.CYRILLIC, Character.UnicodeScript.LATIN}, a -> a[0] == Character.UnicodeBlock.of('Ж'));
        c("ThreadLocal holder", () -> { ThreadLocal<String> t = new ThreadLocal<>(); t.set("v"); return new Object[] {t, ThreadLocal.withInitial(() -> "i"), new InheritableThreadLocal<String>()}; },
            a -> ((ThreadLocal<?>) a[0]).get() + " " + ((ThreadLocal<?>) a[1]).get());
        c("Iterable anonymous class", () -> new Object() { int n = 1; List<String> l = new ArrayList<>(Arrays.asList("q")); @Override public String toString() { l.add("w"); return n++ + l.toString(); } }, Object::toString);
        c("Math/Number holders", () -> new Number[] {new AtomicInteger(3), new LongAdder(), new BigDecimal("2")}, a -> { ((AtomicInteger) a[0]).incrementAndGet(); ((LongAdder) a[1]).add(5); return Arrays.toString(a); });
        c("StringJoiner", () -> new StringJoiner(",", "[", "]").add("a").setEmptyValue("none"), j -> j.add("b").toString() + j.length());
        c("StringJoiner empty", () -> new StringJoiner(",", "[", "]").setEmptyValue("none"), j -> j.toString() + j.add("b"));
    }

    static void utilTypes() {
        c("BitSet", () -> { BitSet b = new BitSet(); b.set(1); b.set(100); return b; }, b -> { b.set(5); b.flip(1); return b + " " + b.cardinality() + " " + b.length(); });
        c("BitSet subclass", () -> { BitSet b = new BitSet() { }; b.set(1); b.set(100); return b; }, b -> { b.set(5); b.flip(1); return b + " " + b.cardinality(); });
        c("Date", () -> new Date(1700000000000L), d -> { d.setTime(d.getTime() + 1000); return d.toString() + d.getTime() + d.getHours(); });
        c("Date normalized", () -> { Date d = new Date(1700000000000L); d.getYear(); return d; }, d -> { d.setMonth(3); d.setHours(5); return d.toString() + d.getTime(); });
        c("java.sql.Date", () -> new java.sql.Date(1700000000000L), d -> { d.setTime(d.getTime() + 86400000); return d.toString() + d.toLocalDate(); });
        c("java.sql.Timestamp", () -> { java.sql.Timestamp t = new java.sql.Timestamp(1700000000000L); t.setNanos(123456789); return t; }, t -> { t.setNanos(5); return t.toString() + t.getTime() + t.toInstant(); });
        c("java.sql.Time", () -> new java.sql.Time(1700000000000L), t -> t.toString() + t.toLocalTime());
        c("Date subclass", () -> new Date(1700000000000L) { }, d -> { d.setTime(d.getTime() + 1000); d.setMinutes(3); return d.toString() + d.getTime(); });
        c("GregorianCalendar", () -> new GregorianCalendar(2024, Calendar.FEBRUARY, 29, 10, 20, 30), cal -> { cal.add(Calendar.DAY_OF_MONTH, 1); cal.set(Calendar.HOUR_OF_DAY, 5); return cal.getTime().getTime() + " " + cal.get(Calendar.MONTH) + " " + cal.get(Calendar.ERA) + cal.getTimeZone().getID(); });
        c("GregorianCalendar unset", () -> { Calendar cal = new GregorianCalendar(TimeZone.getTimeZone("Asia/Tokyo"), Locale.JAPAN); cal.clear(); cal.set(2020, 0, 15); return cal; }, cal -> { cal.roll(Calendar.MONTH, 3); return cal.getTime().getTime() + " " + cal.get(Calendar.DAY_OF_WEEK) + cal.isLenient() + cal.getFirstDayOfWeek(); });
        c("GregorianCalendar BCE", () -> { GregorianCalendar cal = new GregorianCalendar(1, 0, 1); cal.set(Calendar.ERA, GregorianCalendar.BC); cal.setGregorianChange(new Date(Long.MIN_VALUE)); return cal; }, cal -> { cal.add(Calendar.YEAR, 1); return cal.getTime().getTime() + " " + cal.get(Calendar.ERA) + " " + cal.get(Calendar.YEAR); });
        c("GregorianCalendar subclass", () -> new GregorianCalendar(2024, Calendar.FEBRUARY, 29) { }, cal -> { cal.add(Calendar.DAY_OF_MONTH, 1); cal.set(Calendar.HOUR_OF_DAY, 5); return cal.getTime().getTime() + " " + cal.get(Calendar.MONTH); });
        c("JapaneseImperialCalendar", () -> { Calendar cal = Calendar.getInstance(TimeZone.getTimeZone("UTC"), new Locale("ja", "JP", "JP")); cal.setTimeInMillis(1700000000000L); return cal; },
            cal -> { cal.set(Calendar.HOUR_OF_DAY, 5); String a = cal.get(Calendar.ERA) + "/" + cal.get(Calendar.YEAR); cal.add(Calendar.YEAR, -40); cal.set(Calendar.MINUTE, 1); return a + " " + cal.getTime().getTime() + " " + cal.get(Calendar.ERA) + "/" + cal.get(Calendar.YEAR) + cal.getDisplayName(Calendar.ERA, Calendar.LONG, Locale.ENGLISH); });
        c("BuddhistCalendar", () -> { Calendar cal = Calendar.getInstance(TimeZone.getTimeZone("UTC"), new Locale("th", "TH")); cal.setTimeInMillis(1700000000000L); return cal; },
            cal -> { cal.set(Calendar.HOUR_OF_DAY, 5); cal.add(Calendar.YEAR, -40); return cal.getTime().getTime() + " " + cal.get(Calendar.YEAR) + cal.getClass().getSimpleName(); });
        c("Calendar.Builder", () -> new Calendar.Builder().setDate(2020, 1, 2).setTimeZone(TimeZone.getTimeZone("UTC")), b -> b.setTimeOfDay(1, 2, 3).build().getTime().getTime());
        c("TimeZone", () -> TimeZone.getTimeZone("America/New_York"), z -> { String a = z.getID() + z.getOffset(1700000000000L) + z.inDaylightTime(new Date(1690000000000L)) + z.equals(TimeZone.getTimeZone("America/New_York")); z.setRawOffset(1); return a + z.getRawOffset() + TimeZone.getTimeZone("America/New_York").getRawOffset(); });
        c("SimpleTimeZone", () -> new SimpleTimeZone(3600000, "X", Calendar.MARCH, -1, Calendar.SUNDAY, 3600000, Calendar.OCTOBER, -1, Calendar.SUNDAY, 3600000), z -> { String a = "" + z.getOffset(1700000000000L) + z.inDaylightTime(new Date(1690000000000L)); z.setStartYear(2030); return a + z.getOffset(1690000000000L) + z.hashCode(); });
        c("Random", () -> new Random(42), r -> r.nextInt() + " " + r.nextLong() + " " + r.nextGaussian() + " " + r.nextGaussian());
        c("Random used", () -> { Random r = new Random(42); r.nextGaussian(); return r; }, r -> r.nextGaussian() + " " + r.nextInt());
        c("SplittableRandom", () -> new SplittableRandom(42), r -> r.nextInt() + " " + r.split().nextLong());
        c("Random subclass", () -> new Random(7) { }, r -> r.nextInt() + " " + r.ints(3).boxed().collect(Collectors.toList()));
        c("UUID/Locale/Currency", () -> new Object[] {UUID.fromString("123e4567-e89b-12d3-a456-426614174000"), Locale.FRANCE, Currency.getInstance("EUR"), new Locale.Builder().setLanguage("sr").setScript("Latn").build()},
            a -> a[2] == Currency.getInstance("EUR") && a[1] == Locale.FRANCE ? Arrays.toString(a) : "not shared");
        c("Locale.Builder", () -> new Locale.Builder().setLanguage("de"), b -> b.setRegion("AT").build().toString());
        c("Scanner", () -> { Scanner s = new Scanner("1 two 3.5\nline two\nlast"); s.nextInt(); return s; }, s -> s.next() + "|" + s.nextDouble() + "|" + s.nextLine() + "|" + s.nextLine() + "|" + s.hasNext() + s.next());
        c("StringTokenizer", () -> { StringTokenizer t = new StringTokenizer("a,b;c", ",;"); t.nextToken(); return t; }, t -> t.nextToken() + t.countTokens() + t.nextToken() + t.hasMoreTokens());
        c("Formatter", () -> new Formatter(new StringBuilder("x"), Locale.GERMANY), f -> f.format("%,.2f %s", 1234.5, "a").toString() + f.locale());
        c("Properties defaults", () -> { Properties d = new Properties(); d.setProperty("a", "1"); Properties p = new Properties(d); p.setProperty("b", "2"); return p; },
            p -> { String a = p.getProperty("a") + p.getProperty("b") + p.stringPropertyNames() + p.size(); p.setProperty("a", "3"); p.remove("b"); StringWriter w = new StringWriter(); p.list(new PrintWriter(w, true)); return a + p.getProperty("a") + p.getProperty("b") + w.toString().replace('\n', ' '); });
        c("Base64", () -> new Object[] {Base64.getEncoder().withoutPadding(), Base64.getMimeDecoder(), Base64.getUrlEncoder()}, a -> ((Base64.Encoder) a[0]).encodeToString(new byte[] {1, 2}) + new String(((Base64.Decoder) a[1]).decode("YWJj")));
        c("IntSummaryStatistics", () -> IntStream.of(1, 5, 9).summaryStatistics(), s -> { s.accept(20); return s.toString(); });
        c("DoubleSummaryStatistics", () -> DoubleStream.of(1.5, 2.5).summaryStatistics(), s -> { s.accept(20); return s.toString(); });
        c("EventObject", () -> new EventObject(new StringBuilder("src")), e -> ((StringBuilder) e.getSource()).append("!").toString());
        c("PropertyChangeSupport", () -> {
            StringBuilder log = new StringBuilder();
            Object[] holder = new Object[2];
            java.beans.PropertyChangeSupport s = new java.beans.PropertyChangeSupport(log);
            s.addPropertyChangeListener(new Listener(log));
            s.addPropertyChangeListener("p", new Listener(log));
            holder[0] = s;
            holder[1] = log;
            return holder;
        }, h -> { ((java.beans.PropertyChangeSupport) h[0]).firePropertyChange("p", 1, 2); return h[1] + " " + ((java.beans.PropertyChangeSupport) h[0]).getPropertyChangeListeners().length + (((java.beans.PropertyChangeSupport) h[0]).hasListeners("p")); });
        c("Observable", () -> { StringBuilder log = new StringBuilder(); Obs o = new Obs(); o.addObserver(new Watcher(log)); return new Object[] {o, log}; }, h -> { ((Obs) h[0]).fire("x"); return h[1].toString() + ((Obs) h[0]).countObservers(); });
        c("AbstractMap.SimpleEntry", () -> new AbstractMap.SimpleEntry<>("k", new StringBuilder("v")), e -> { e.getValue().append("w"); return e.toString(); });
        c("Map.entry", () -> Map.entry("k", new StringBuilder("v")), e -> { e.getValue().append("w"); return e.toString() + e.getKey(); });
        c("Collections.reverseOrder identity", () -> new Object[] {Collections.reverseOrder(), Comparator.naturalOrder(), Comparator.reverseOrder(), Collections.reverseOrder(String.CASE_INSENSITIVE_ORDER), String.CASE_INSENSITIVE_ORDER},
            a -> (a[0] == Collections.reverseOrder()) + " " + (a[1] == Comparator.naturalOrder()) + " " + (a[2] == Comparator.reverseOrder()) + " " + a[3].equals(Collections.reverseOrder(String.CASE_INSENSITIVE_ORDER))
                + " " + ((Object) Collections.reverseOrder((Comparator<Object>) a[0]) == (Object) Comparator.naturalOrder()) + (a[4] == String.CASE_INSENSITIVE_ORDER));
        c("Collections.emptyXxx identity", () -> new Object[] {Collections.emptyList(), Collections.emptyMap(), Collections.emptySet(), Collections.emptyIterator(), Collections.emptyEnumeration(), Collections.emptyListIterator(), Collections.emptySortedSet(), Collections.emptyNavigableMap(), List.of(), Set.of(), Map.of()},
            a -> a[0] == Collections.emptyList() && a[1] == Collections.emptyMap() && a[2] == Collections.emptySet() && a[3] == Collections.emptyIterator() && a[4] == Collections.emptyEnumeration() && a[5] == Collections.emptyListIterator()
                && a[6] == Collections.emptySortedSet() && a[7] == Collections.emptyNavigableMap() && a[8] == List.of() && a[9] == Set.of() && a[10] == Map.of());
        c("CRC32/Adler32", () -> { java.util.zip.CRC32 crc = new java.util.zip.CRC32(); crc.update(new byte[] {1, 2, 3}); java.util.zip.Adler32 ad = new java.util.zip.Adler32(); ad.update(5); return new java.util.zip.Checksum[] {crc, ad}; },
            a -> { a[0].update(7); a[1].update(7); return a[0].getValue() + " " + a[1].getValue(); });
        c("ZipEntry", () -> { java.util.zip.ZipEntry e = new java.util.zip.ZipEntry("a/b.txt"); e.setTime(1700000000000L); e.setExtra(new byte[] {1, 0, 0, 0}); e.setComment("c"); return e; }, e -> { e.setComment("d"); return e.getName() + e.getTime() + e.getComment() + Arrays.toString(e.getExtra()); });
        c("jar.Manifest", () -> { java.util.jar.Manifest m = new java.util.jar.Manifest(); m.getMainAttributes().put(java.util.jar.Attributes.Name.MANIFEST_VERSION, "1.0"); m.getMainAttributes().putValue("X-Y", "z"); m.getEntries().put("e", new java.util.jar.Attributes()); return m; },
            m -> { m.getMainAttributes().putValue("New", "n"); ByteArrayOutputStream o = new ByteArrayOutputStream(); m.write(o); return o.toString().replace("\r\n", "|") + m.getMainAttributes().getValue("x-y") + m.getMainAttributes().get(java.util.jar.Attributes.Name.MANIFEST_VERSION); });
        c("logging.LogRecord", () -> { java.util.logging.LogRecord r = new java.util.logging.LogRecord(java.util.logging.Level.WARNING, "msg {0}"); r.setParameters(new Object[] {new StringBuilder("p")}); r.setMillis(1700000000000L); r.setLoggerName("zoo"); r.setThrown(new RuntimeException("t")); return r; },
            r -> { ((StringBuilder) r.getParameters()[0]).append("q"); return new java.util.logging.SimpleFormatter().formatMessage(r) + (r.getLevel() == java.util.logging.Level.WARNING) + r.getMillis() + r.getThrown().getMessage(); });
        c("logging.Level/Logger shared", () -> new Object[] {java.util.logging.Logger.getLogger("zoo.x"), java.util.logging.Level.FINE, System.getLogger("zoo.sys")}, a -> a[0] == java.util.logging.Logger.getLogger("zoo.x") && a[1] == java.util.logging.Level.FINE);
        c("ServiceLoader", () -> ServiceLoader.load(java.nio.charset.spi.CharsetProvider.class), l -> l.iterator().hasNext());
        c("Timer task", () -> new TimerTask() { int runs; @Override public void run() { runs++; } @Override public String toString() { return "runs " + runs; } }, t -> { t.run(); return t.toString() + t.cancel(); });
        c("ResourceBundle", () -> ResourceBundle.getBundle("sun.util.resources.CurrencyNames", Locale.US), b -> b.keySet().size() > 0);
    }

    static final class Listener implements java.beans.PropertyChangeListener {
        final StringBuilder log;
        Listener(StringBuilder log) { this.log = log; }
        @Override public void propertyChange(java.beans.PropertyChangeEvent e) { log.append(e.getPropertyName()).append(e.getNewValue()).append(e.getSource() == log); }
    }

    @SuppressWarnings("deprecation")
    static final class Obs extends Observable {
        void fire(Object arg) { setChanged(); notifyObservers(arg); }
    }

    @SuppressWarnings("deprecation")
    static final class Watcher implements Observer {
        final StringBuilder log;
        Watcher(StringBuilder log) { this.log = log; }
        @Override public void update(Observable o, Object arg) { log.append(arg); }
    }

    static <T> String rest(Iterator<T> it) {
        StringBuilder s = new StringBuilder();
        while (it.hasNext()) {
            s.append(it.next()).append(' ');
        }
        return s.toString();
    }

    /** A collection with an iterator which stands after the first element. */
    static <C extends Iterable<String>> Object[] iterated(C collection) {
        Iterator<String> it = collection.iterator();
        it.next();
        return new Object[] {collection, it};
    }

    @SuppressWarnings("unchecked")
    static void iterators() {
        List<String> abc = Arrays.asList("a", "b", "c", "d");
        Use<Object[]> removeAndRest = h -> { Iterator<String> it = (Iterator<String>) h[1]; it.remove(); return rest(it) + h[0]; };
        Use<Object[]> restOnly = h -> rest((Iterator<String>) h[1]) + h[0];
        c("iterator ArrayList", () -> iterated(new ArrayList<>(abc)), removeAndRest);
        c("iterator LinkedList", () -> iterated(new LinkedList<>(abc)), removeAndRest);
        c("iterator ArrayDeque", () -> iterated(new ArrayDeque<>(abc)), removeAndRest);
        c("iterator Vector", () -> iterated(new Vector<>(abc)), removeAndRest);
        c("iterator TreeSet", () -> iterated(new TreeSet<>(abc)), removeAndRest);
        c("iterator LinkedHashSet", () -> iterated(new LinkedHashSet<>(abc)), removeAndRest);
        c("iterator PriorityQueue", () -> iterated(new PriorityQueue<>(abc)), removeAndRest);
        c("iterator CopyOnWriteArrayList", () -> iterated(new CopyOnWriteArrayList<>(abc)), restOnly);
        c("iterator ConcurrentLinkedQueue", () -> iterated(new ConcurrentLinkedQueue<>(abc)), removeAndRest);
        c("iterator ConcurrentLinkedDeque", () -> iterated(new ConcurrentLinkedDeque<>(abc)), removeAndRest);
        c("iterator LinkedBlockingQueue", () -> iterated(new LinkedBlockingQueue<>(abc)), removeAndRest);
        c("iterator LinkedBlockingDeque", () -> iterated(new LinkedBlockingDeque<>(abc)), removeAndRest);
        c("iterator ConcurrentSkipListSet", () -> iterated(new ConcurrentSkipListSet<>(abc)), removeAndRest);
        c("iterator PriorityBlockingQueue", () -> iterated(new PriorityBlockingQueue<>(abc)), removeAndRest);
        c("iterator LinkedTransferQueue", () -> iterated(new LinkedTransferQueue<>(abc)), removeAndRest);
        c("iterator List.of", () -> iterated(List.of("a", "b", "c", "d")), restOnly);
        c("iterator Arrays.asList", () -> iterated(Arrays.asList("a", "b", "c", "d")), restOnly);
        c("iterator unmodifiableList", () -> iterated(Collections.unmodifiableList(new ArrayList<>(abc))), restOnly);
        c("iterator subList", () -> iterated(new ArrayList<>(abc).subList(1, 4)), removeAndRest);
        c("iterator TreeMap.keySet", () -> { TreeMap<String, Integer> m = new TreeMap<>(); abc.forEach(x -> m.put(x, 1)); Iterator<String> it = m.keySet().iterator(); it.next(); return new Object[] {m, it}; }, removeAndRest);
        c("iterator LinkedHashMap.keySet", () -> { Map<String, Integer> m = new LinkedHashMap<>(); abc.forEach(x -> m.put(x, 1)); Iterator<String> it = m.keySet().iterator(); it.next(); return new Object[] {m, it}; }, removeAndRest);
        c("listIterator ArrayList", () -> { List<String> l = new ArrayList<>(abc); ListIterator<String> it = l.listIterator(2); return new Object[] {l, it}; },
            h -> { ListIterator<String> it = (ListIterator<String>) h[1]; it.add("x"); String p = it.previous(); it.set("y"); return p + rest(it) + h[0]; });
        c("listIterator LinkedList", () -> { List<String> l = new LinkedList<>(abc); ListIterator<String> it = l.listIterator(2); return new Object[] {l, it}; },
            h -> { ListIterator<String> it = (ListIterator<String>) h[1]; it.add("x"); String p = it.previous(); it.set("y"); return p + rest(it) + h[0]; });
        c("Enumeration Vector", () -> { Vector<String> v = new Vector<>(abc); Enumeration<String> e = v.elements(); e.nextElement(); return new Object[] {v, e}; }, h -> { ((Vector<String>) h[0]).add("z"); return Collections.list((Enumeration<String>) h[1]).toString(); });
        c("Enumeration Hashtable", () -> { Hashtable<String, String> t = new Hashtable<>(); t.put("only", "v"); return new Object[] {t, t.keys()}; }, h -> Collections.list((Enumeration<String>) h[1]).toString());
        c("Spliterator ArrayList", () -> { List<String> l = new ArrayList<>(abc); Spliterator<String> s = l.spliterator(); s.tryAdvance(x -> { }); return new Object[] {l, s}; },
            h -> { StringBuilder b = new StringBuilder(); ((Spliterator<String>) h[1]).forEachRemaining(b::append); return b.toString() + ((Spliterator<String>) h[1]).estimateSize(); });
        c("iterator alone ArrayList", () -> { Iterator<String> it = new ArrayList<>(abc).iterator(); it.next(); return it; }, it -> { it.remove(); return rest(it); });
        c("iterator alone HashMap single", () -> { Map<String, String> m = new HashMap<>(); m.put("k", "v"); return m.entrySet().iterator(); }, it -> { Map.Entry<String, String> e = it.next(); it.remove(); return e + "" + it.hasNext(); });
        c("descendingIterator ArrayDeque", () -> { ArrayDeque<String> d = new ArrayDeque<>(abc); Iterator<String> it = d.descendingIterator(); it.next(); return new Object[] {d, it}; }, removeAndRest);
        c("iterator ArrayBlockingQueue alone queue", () -> { ArrayBlockingQueue<String> q = new ArrayBlockingQueue<>(10, false, abc); Iterator<String> it = q.iterator(); it.next(); return new Object[] {q}; },
            h -> { ArrayBlockingQueue<String> q = (ArrayBlockingQueue<String>) h[0]; q.poll(); q.add("e"); Iterator<String> it = q.iterator(); it.next(); it.remove(); return rest(it) + q + rest(q.iterator()); });
        uncopyable("iterator of ArrayBlockingQueue in the graph", () -> iterated(new ArrayBlockingQueue<>(10, false, abc)));
        c("exhausted iterator of ArrayBlockingQueue", () -> { ArrayBlockingQueue<String> q = new ArrayBlockingQueue<>(10, false, abc); Iterator<String> it = q.iterator(); rest(it); return new Object[] {q, "x"}; }, h -> h[0].toString());
    }

    static void streams() {
        c("Stream pipeline", () -> new ArrayList<>(Arrays.asList("a", "bb", "ccc")).stream().filter(s -> s.length() > 1).map(String::toUpperCase), s -> s.collect(Collectors.toList()));
        c("Stream of mutable", () -> Stream.of(new StringBuilder("a"), new StringBuilder("b")), s -> s.map(b -> b.append("!")).collect(Collectors.toList()));
        c("IntStream.range", () -> IntStream.range(0, 5).map(x -> x * 2), s -> s.sum());
        c("Stream.iterate", () -> Stream.iterate(1, x -> x * 2).limit(5), s -> s.collect(Collectors.toList()));
        c("Stream sorted distinct", () -> Stream.of("b", "a", "b").sorted().distinct(), s -> s.collect(Collectors.joining()));
        c("Stream.Builder", () -> Stream.<String>builder().add("a").add("b"), b -> b.add("c").build().collect(Collectors.toList()));
        c("Stream consumed", () -> { Stream<String> s = Stream.of("a"); s.count(); return s; }, s -> s.count());
        c("Stream onClose", () -> { StringBuilder log = new StringBuilder(); Stream<String> s = Stream.of("a").onClose(() -> log.append("closed")); return new Object[] {s, log}; }, h -> { ((Stream<?>) h[0]).close(); return h[1].toString(); });
        c("Collector", () -> Collectors.groupingBy(String::length, TreeMap::new, Collectors.joining("+")), col -> Stream.of("a", "bb", "c").collect(col));
        c("Collectors.toList collector", () -> Collectors.<String>toList(), col -> Stream.of("a", "bb", "c").collect(col));
        c("Collectors.partitioningBy result", () -> Stream.of(1, 2, 3).collect(Collectors.partitioningBy(x -> x > 1)), m -> { m.get(true).add(9); return m.toString() + m.get(false) + m.size(); });
        c("Collectors.groupingByConcurrent result", () -> Stream.of("a", "bb", "c").collect(Collectors.groupingByConcurrent(String::length)), m -> { m.get(1).add("z"); return new TreeMap<>(m).toString(); });
        c("Stream.toArray result", () -> Stream.of("a", "b").toArray(String[]::new), a -> a);
        c("Spliterators iterator", () -> Spliterators.iterator(Arrays.asList("a", "b").spliterator()), JdkTypesSweep::rest);
        c("PrimitiveIterator", () -> IntStream.of(1, 2, 3).iterator(), it -> it.nextInt() + it.next());
        c("Stream concat", () -> Stream.concat(Stream.of("a"), new ArrayList<>(Arrays.asList("b")).stream()), s -> s.collect(Collectors.toList()));
        c("Stream flatMap peek", () -> { List<String> seen = new ArrayList<>(); return new Object[] {Stream.of("ab", "cd").flatMap(x -> x.chars().mapToObj(ch -> "" + (char) ch)).peek(seen::add), seen}; }, h -> ((Stream<?>) h[0]).count() + h[1].toString());
        c("parallel Stream", () -> new ArrayList<>(Arrays.asList(1, 2, 3, 4)).parallelStream().map(x -> x + 1), s -> s.reduce(0, Integer::sum));
        c("Supplier of Stream", () -> { List<String> l = new ArrayList<>(Arrays.asList("x")); return (Supplier<Stream<String>>) l::stream; }, s -> s.get().collect(Collectors.toList()));
    }

    static void concurrent() {
        c("AtomicInteger", () -> new AtomicInteger(5), a -> a.incrementAndGet() + " " + a.compareAndSet(6, 9) + a);
        c("AtomicLong", () -> new AtomicLong(5), a -> a.addAndGet(7) + " " + a.accumulateAndGet(3, Long::sum));
        c("AtomicBoolean", () -> new AtomicBoolean(true), a -> a.getAndSet(false) + " " + a);
        c("AtomicReference", () -> new AtomicReference<>(new StringBuilder("r")), a -> a.get().append("s") + " " + a.compareAndSet(a.get(), new StringBuilder("n")) + a);
        c("AtomicReference self", () -> { AtomicReference<Object> a = new AtomicReference<>(); a.set(a); return a; }, a -> a.get() == a);
        c("AtomicIntegerArray", () -> new AtomicIntegerArray(new int[] {1, 2}), a -> a.incrementAndGet(0) + a.toString());
        c("AtomicLongArray", () -> new AtomicLongArray(new long[] {1, 2}), a -> a.incrementAndGet(0) + a.toString());
        c("AtomicReferenceArray", () -> new AtomicReferenceArray<>(new StringBuilder[] {new StringBuilder("a")}), a -> a.get(0).append("b") + a.toString());
        c("AtomicStampedReference", () -> new AtomicStampedReference<>("v", 1), a -> a.compareAndSet("v", "w", 1, 2) + a.getReference() + a.getStamp());
        c("AtomicMarkableReference", () -> new AtomicMarkableReference<>("v", false), a -> a.attemptMark("v", true) + a.getReference() + a.isMarked());
        c("LongAdder", () -> { LongAdder a = new LongAdder(); a.add(5); return a; }, a -> { a.increment(); return a.sum() + a.toString(); });
        c("LongAdder contended", () -> { LongAdder a = new LongAdder(); IntStream.range(0, 100000).parallel().forEach(i -> a.increment()); return a; }, a -> { a.increment(); long s = a.sum(); a.reset(); return s + " " + a.sum(); });
        c("LongAccumulator", () -> { LongAccumulator a = new LongAccumulator(Long::max, 0); a.accumulate(7); return a; }, a -> { a.accumulate(3); a.accumulate(11); return a.get(); });
        c("DoubleAdder", () -> { DoubleAdder a = new DoubleAdder(); a.add(1.5); return a; }, a -> { a.add(1); return a.sum(); });
        c("AtomicIntegerFieldUpdater", () -> AtomicIntegerFieldUpdater.newUpdater(Vol.class, "v"), u -> { Vol v = new Vol(); return u.incrementAndGet(v) + v.v; });
        c("Semaphore", () -> { Semaphore s = new Semaphore(3, true); s.acquire(); return s; }, s -> { s.acquire(); s.release(3); return s.availablePermits() + " " + s.isFair() + s.tryAcquire(4) + s.tryAcquire(5); });
        c("CountDownLatch", () -> { CountDownLatch l = new CountDownLatch(2); l.countDown(); return l; }, l -> { l.countDown(); return l.getCount() + " " + l.await(1, TimeUnit.MILLISECONDS); });
        c("CyclicBarrier", () -> new CyclicBarrier(1, null), b -> b.await() + " " + b.getParties() + b.isBroken());
        c("Phaser", () -> { Phaser p = new Phaser(1); p.arrive(); return p; }, p -> p.arrive() + " " + p.getPhase() + p.getRegisteredParties() + p.arriveAndDeregister() + p.isTerminated());
        c("Exchanger", () -> new Exchanger<String>(), e -> { try { return e.exchange("x", 1, TimeUnit.MILLISECONDS); } catch (TimeoutException t) { return "timeout"; } });
        c("ReentrantLock", () -> new ReentrantLock(true), l -> { l.lock(); l.lock(); String a = l.getHoldCount() + " " + l.isFair() + l.isLocked(); l.unlock(); l.unlock(); return a + l.isLocked() + l.tryLock(); });
        c("ReentrantLock after contention", () -> { ReentrantLock l = new ReentrantLock(); contend(l); return l; }, l -> { contend(l); return l.isLocked() + " " + l.hasQueuedThreads() + l.tryLock() + l.getHoldCount(); });
        c("ReentrantLock with condition", () -> { ReentrantLock l = new ReentrantLock(); return new Object[] {l, l.newCondition()}; }, h -> {
            ReentrantLock l = (ReentrantLock) h[0];
            Condition cond = (Condition) h[1];
            CountDownLatch waiting = new CountDownLatch(1);
            AtomicBoolean woken = new AtomicBoolean();
            Thread t = new Thread(() -> { l.lock(); try { waiting.countDown(); woken.set(cond.await(5, TimeUnit.SECONDS)); } catch (InterruptedException e) { } finally { l.unlock(); } });
            t.start();
            waiting.await();
            l.lock();
            try { cond.signalAll(); } finally { l.unlock(); }
            t.join();
            return woken.get() + " " + l.hasWaiters(cond);
        });
        c("ReentrantReadWriteLock", () -> { ReentrantReadWriteLock l = new ReentrantReadWriteLock(true); l.readLock().lock(); l.readLock().unlock(); l.writeLock().lock(); l.writeLock().unlock(); return l; }, l -> {
            l.readLock().lock(); l.readLock().lock();
            String a = l.getReadHoldCount() + " " + l.getReadLockCount() + l.isFair() + l.writeLock().tryLock();
            l.readLock().unlock(); l.readLock().unlock();
            boolean w = l.writeLock().tryLock();
            String b = " " + w + l.isWriteLockedByCurrentThread() + l.getWriteHoldCount();
            l.writeLock().unlock();
            return a + b + l.getReadLockCount() + otherThreadReads(l);
        });
        c("ReentrantReadWriteLock subclass", () -> new ReentrantReadWriteLock() { }, l -> { l.readLock().lock(); String a = "" + l.getReadHoldCount() + l.getReadLockCount(); l.readLock().unlock(); return a + l.writeLock().tryLock(); });
        c("ReadLock+WriteLock without the lock", () -> { ReentrantReadWriteLock l = new ReentrantReadWriteLock(); return new Lock[] {l.readLock(), l.writeLock()}; }, a -> { a[0].lock(); boolean w = a[1].tryLock(); a[0].unlock(); boolean w2 = a[1].tryLock(); return w + " " + w2; });
        c("StampedLock", () -> new StampedLock(), l -> { long s = l.tryOptimisticRead(); long w = l.writeLock(); String a = l.validate(s) + " " + l.isWriteLocked(); l.unlockWrite(w); long r = l.readLock(); a += l.getReadLockCount(); l.unlockRead(r); return a + l.isReadLocked(); });
        c("StampedLock read-held", () -> { StampedLock l = new StampedLock(); l.readLock(); return l; }, l -> l.isReadLocked() + " " + l.getReadLockCount() + " " + (l.tryWriteLock() != 0) + l.tryUnlockRead() + (l.tryWriteLock() != 0));
        c("SynchronousQueue", () -> new SynchronousQueue<String>(true), q -> {
            ExecutorService e = Executors.newSingleThreadExecutor();
            try { Future<String> f = e.submit(() -> q.poll(5, TimeUnit.SECONDS)); boolean offered = q.offer("x", 5, TimeUnit.SECONDS); return offered + f.get(); } finally { e.shutdownNow(); }
        });
        c("LinkedTransferQueue used", () -> { LinkedTransferQueue<String> q = new LinkedTransferQueue<>(); q.add("a"); q.poll(); q.add("b"); q.add("c"); return q; }, q -> q.poll() + q.tryTransfer("z") + q.size() + q.peek() + q);
        c("ConcurrentLinkedDeque used", () -> { ConcurrentLinkedDeque<String> q = new ConcurrentLinkedDeque<>(Arrays.asList("a", "b", "c", "d")); q.remove("b"); q.pollFirst(); q.pollLast(); return q; }, q -> { q.addFirst("x"); q.addLast("y"); return q.toString() + q.pollLast() + q.size() + rest(q.descendingIterator()); });
        c("ConcurrentLinkedQueue used", () -> { ConcurrentLinkedQueue<String> q = new ConcurrentLinkedQueue<>(Arrays.asList("a", "b", "c", "d")); q.remove("b"); q.poll(); return q; }, q -> { q.add("y"); return q.toString() + q.poll() + q.size(); });
        c("DelayQueue", () -> { DelayQueue<Delay> q = new DelayQueue<>(); q.add(new Delay(2)); q.add(new Delay(1)); return q; }, q -> q.poll() + " " + q.size() + q.peek() + q.poll() + q.poll());
        c("ConcurrentHashMap contended", () -> { ConcurrentHashMap<Integer, Integer> m = new ConcurrentHashMap<>(); IntStream.range(0, 20000).parallel().forEach(i -> m.put(i, i)); return m; }, m -> { m.remove(5); return m.size() + " " + m.mappingCount() + m.get(19999) + m.values().stream().mapToLong(x -> x).sum(); });
        c("ConcurrentHashMap subclass contended", () -> { ConcurrentHashMap<Integer, Integer> m = new ConcurrentHashMap<Integer, Integer>() { }; IntStream.range(0, 20000).parallel().forEach(i -> m.put(i, i)); return m; }, m -> { m.remove(5); return m.size() + " " + m.mappingCount() + m.get(19999) + m.values().stream().mapToLong(x -> x).sum(); });
        c("ConcurrentHashMap treeified", () -> { ConcurrentHashMap<Collide, Integer> m = new ConcurrentHashMap<>(); for (int i = 0; i < 40; i++) { m.put(new Collide(i), i); } return m; }, m -> { m.remove(new Collide(5)); m.put(new Collide(77), 77); return m.size() + " " + m.get(new Collide(39)) + m.get(new Collide(77)) + m.containsKey(new Collide(5)); });
        c("HashMap treeified", () -> { HashMap<Collide, Integer> m = new HashMap<>(); for (int i = 0; i < 40; i++) { m.put(new Collide(i), i); } return m; }, m -> { m.remove(new Collide(5)); m.put(new Collide(77), 77); return m.size() + " " + m.get(new Collide(39)) + m.get(new Collide(77)) + m.containsKey(new Collide(5)); });
        c("HashMap subclass treeified", () -> { HashMap<Collide, Integer> m = new HashMap<Collide, Integer>() { }; for (int i = 0; i < 40; i++) { m.put(new Collide(i), i); } return m; }, m -> { for (int i = 0; i < 35; i++) { m.remove(new Collide(i)); } m.put(new Collide(77), 77); return m.size() + " " + m.get(new Collide(39)) + m.get(new Collide(77)) + m.containsKey(new Collide(5)); });
        c("CopyOnWriteArraySet", () -> new CopyOnWriteArraySet<>(Arrays.asList("a", "b")), s -> s.add("a") + " " + s.add("c") + s);
        c("TimeUnit/ThreadLocalRandom", () -> new Object[] {TimeUnit.SECONDS, ThreadLocalRandom.current()}, a -> a[1] == ThreadLocalRandom.current());
        c("ForkJoinTask unforked", () -> new Sum(new int[] {1, 2, 3}), t -> t.invoke());
        c("Callable adapter", () -> Executors.callable(() -> { }, "done"), x -> x.call());
    }

    static final class Sum extends RecursiveTask<Integer> {
        final int[] data;
        Sum(int[] data) { this.data = data; }
        @Override protected Integer compute() { return Arrays.stream(data).sum(); }
    }

    static final class Collide implements Comparable<Collide> {
        final int id;
        Collide(int id) { this.id = id; }
        @Override public int hashCode() { return 1; }
        @Override public boolean equals(Object o) { return o instanceof Collide && ((Collide) o).id == id; }
        @Override public int compareTo(Collide o) { return Integer.compare(id, o.id); }
    }

    static final class Delay implements Delayed {
        final int order;
        Delay(int order) { this.order = order; }
        @Override public long getDelay(TimeUnit unit) { return -1; }
        @Override public int compareTo(Delayed o) { return Integer.compare(order, ((Delay) o).order); }
        @Override public String toString() { return "D" + order; }
    }

    static final class Vol { volatile int v = 3; }

    static void contend(ReentrantLock l) throws Exception {
        l.lock();
        Thread t = new Thread(() -> { l.lock(); l.unlock(); });
        t.start();
        while (!l.hasQueuedThreads()) {
            Thread.yield();
        }
        l.unlock();
        t.join();
    }

    static String otherThreadReads(ReentrantReadWriteLock l) throws Exception {
        ExecutorService e = Executors.newSingleThreadExecutor();
        try {
            return e.submit(() -> { l.readLock().lock(); int n = l.getReadHoldCount(); l.readLock().unlock(); return " other" + n + l.getReadLockCount(); }).get();
        }
        finally {
            e.shutdownNow();
        }
    }

    static void time() {
        same("LocalDate", () -> LocalDate.of(2020, 1, 2));
        same("ZonedDateTime", () -> ZonedDateTime.of(2020, 1, 2, 3, 4, 5, 6, ZoneId.of("Europe/Paris")));
        same("Instant", () -> Instant.ofEpochSecond(5));
        same("Duration", () -> Duration.ofSeconds(5));
        same("ZoneOffset", () -> ZoneOffset.ofHours(3));
        same("ZoneId region", () -> ZoneId.of("Asia/Tokyo"));
        same("DateTimeFormatter", () -> DateTimeFormatter.ofPattern("yyyy-MM"));
        same("IsoChronology", () -> IsoChronology.INSTANCE);
        same("JapaneseChronology", () -> JapaneseChronology.INSTANCE);
        same("HijrahChronology", () -> HijrahChronology.INSTANCE);
        same("Clock.systemUTC", () -> Clock.systemUTC());
        same("DayOfWeek", () -> DayOfWeek.FRIDAY);
        same("ChronoField", () -> ChronoField.DAY_OF_MONTH);
        same("IsoFields.QUARTER_OF_YEAR", () -> IsoFields.QUARTER_OF_YEAR);
        same("IsoFields.WEEK_BASED_YEARS", () -> IsoFields.WEEK_BASED_YEARS);
        same("JulianFields.JULIAN_DAY", () -> JulianFields.JULIAN_DAY);
        same("TemporalQueries.localDate", () -> TemporalQueries.localDate());
        same("TemporalQueries.zone", () -> TemporalQueries.zone());
        same("TemporalQueries.chronology", () -> TemporalQueries.chronology());
        same("WeekFields.ISO", () -> WeekFields.ISO);
        same("WeekFields.SUNDAY_START", () -> WeekFields.SUNDAY_START);
        same("WeekFields.ISO.dayOfWeek", () -> WeekFields.ISO.dayOfWeek());
        same("DecimalStyle.STANDARD", () -> DecimalStyle.STANDARD);
        same("JapaneseEra.HEISEI", () -> JapaneseEra.HEISEI);
        same("JapaneseEra.of(3)", () -> JapaneseEra.of(3));
        same("JapaneseEra last", () -> JapaneseEra.values()[JapaneseEra.values().length - 1]);
        same("MinguoEra", () -> MinguoEra.ROC);
        same("ZoneOffset.UTC", () -> ZoneOffset.UTC);
        c("Clock.fixed", () -> Clock.fixed(Instant.ofEpochSecond(100), ZoneId.of("UTC")), cl -> cl.instant() + " " + cl.getZone() + cl.equals(Clock.fixed(Instant.ofEpochSecond(100), ZoneId.of("UTC"))) + cl.withZone(ZoneId.of("Asia/Tokyo")).getZone());
        c("Clock.offset/tick", () -> Clock.tick(Clock.offset(Clock.fixed(Instant.ofEpochSecond(100), ZoneOffset.UTC), Duration.ofMinutes(1)), Duration.ofHours(1)), cl -> cl.instant().toString() + cl.millis());
        c("Clock.systemDefaultZone", () -> Clock.systemDefaultZone(), cl -> cl.getZone() + " " + cl.equals(Clock.systemDefaultZone()) + (cl.millis() > 0));
        c("Clock.system(zone)", () -> Clock.system(ZoneId.of("Asia/Tokyo")), cl -> cl.getZone() + " " + cl.equals(Clock.system(ZoneId.of("Asia/Tokyo"))) + (cl.instant().getEpochSecond() > 1700000000L));
        c("JapaneseDate", () -> JapaneseDate.of(2019, 4, 30), d -> d.getEra() + " " + (d.getEra() == JapaneseEra.HEISEI) + d.plus(1, ChronoUnit.DAYS).getEra() + d + d.equals(JapaneseDate.of(2019, 4, 30)) + d.get(ChronoField.YEAR_OF_ERA) + d.format(DateTimeFormatter.ofPattern("GGGG y", Locale.ENGLISH)));
        c("HijrahDate", () -> HijrahDate.of(1445, 5, 1), d -> d.toString() + d.plus(40, ChronoUnit.DAYS) + d.getChronology() + d.lengthOfMonth() + d.equals(HijrahDate.of(1445, 5, 1)));
        c("MinguoDate", () -> MinguoDate.of(112, 5, 1), d -> d.toString() + d.plus(40, ChronoUnit.DAYS) + (d.getEra() == MinguoEra.ROC));
        c("ThaiBuddhistDate", () -> ThaiBuddhistDate.of(2566, 5, 1), d -> d.toString() + d.minus(600, ChronoUnit.YEARS).getEra() + d.isLeapYear());
        c("ChronoLocalDateTime", () -> JapaneseDate.of(2019, 4, 30).atTime(LocalTime.of(23, 0)), d -> d.plus(2, ChronoUnit.HOURS).toString() + d.toLocalDate().getEra() + d.atZone(ZoneId.of("Asia/Tokyo")).toInstant());
        c("ChronoZonedDateTime", () -> JapaneseDate.of(2019, 4, 30).atTime(LocalTime.of(23, 0)).atZone(ZoneId.of("Asia/Tokyo")), d -> d.plus(2, ChronoUnit.HOURS).toString() + d.toInstant() + d.getOffset());
        c("ChronoPeriod", () -> JapaneseChronology.INSTANCE.period(1, 2, 3), p -> p.plus(p).toString() + p.getChronology() + p.equals(JapaneseChronology.INSTANCE.period(1, 2, 3)));
        c("WeekFields.of", () -> WeekFields.of(DayOfWeek.WEDNESDAY, 3), w -> w.equals(WeekFields.of(DayOfWeek.WEDNESDAY, 3)) + " " + LocalDate.of(2024, 5, 5).get(w.weekOfYear()) + LocalDate.of(2024, 5, 5).with(w.dayOfWeek(), 1) + w.dayOfWeek().equals(WeekFields.of(DayOfWeek.WEDNESDAY, 3).dayOfWeek()) + (w == WeekFields.of(DayOfWeek.WEDNESDAY, 3)));
        c("WeekFields.of(Locale).dayOfWeek in a map", () -> { TemporalField f = WeekFields.of(Locale.US).dayOfWeek(); Map<TemporalField, String> m = new HashMap<>(); m.put(f, "dow"); return new Object[] {f, m}; },
            h -> ((Map<?, ?>) h[1]).get(h[0]) + " " + ((Map<?, ?>) h[1]).get(WeekFields.of(Locale.US).dayOfWeek()) + h[0].equals(WeekFields.of(Locale.US).dayOfWeek()));
        c("ValueRange", () -> ValueRange.of(1, 28, 31), r -> r.toString() + r.isValidValue(30) + r.equals(ValueRange.of(1, 28, 31)));
        c("ZoneRules", () -> ZoneId.of("Europe/Berlin").getRules(), r -> r.getOffset(Instant.ofEpochSecond(1700000000)) + " " + r.nextTransition(Instant.ofEpochSecond(1700000000)) + r.isDaylightSavings(Instant.ofEpochSecond(1690000000)) + r.equals(ZoneId.of("Europe/Berlin").getRules()) + r.getTransitionRules().size());
        c("ZoneOffsetTransition", () -> ZoneId.of("Europe/Berlin").getRules().nextTransition(Instant.ofEpochSecond(1700000000)), t -> t.toString() + t.isGap() + t.getDuration());
        c("DateTimeFormatterBuilder", () -> new DateTimeFormatterBuilder().appendPattern("yyyy").appendLiteral('/').optionalStart(), b -> b.appendPattern("MM").parseDefaulting(ChronoField.DAY_OF_MONTH, 1).toFormatter(Locale.US).format(LocalDate.of(2020, 3, 4)));
        c("TemporalAdjusters", () -> new Object[] {TemporalAdjusters.firstDayOfNextMonth(), TemporalAdjusters.next(DayOfWeek.MONDAY), TemporalAdjusters.dayOfWeekInMonth(2, DayOfWeek.FRIDAY), TemporalAdjusters.ofDateAdjuster(d -> d.plusDays(2))},
            a -> { LocalDate d = LocalDate.of(2024, 5, 5); StringBuilder s = new StringBuilder(); for (Object o : a) { s.append(d.with((TemporalAdjuster) o)).append(' '); } return s; });
        c("parsed TemporalAccessor", () -> DateTimeFormatter.ISO_OFFSET_DATE_TIME.parse("2020-01-02T03:04:05+01:00"), t -> LocalDate.from(t) + " " + t.get(ChronoField.OFFSET_SECONDS) + t.query(TemporalQueries.offset()) + t.isSupported(ChronoField.NANO_OF_DAY) + ZonedDateTime.from(t));
        c("Period/Year/Month values", () -> new Object[] {Period.of(1, 2, 3), Year.of(2020), YearMonth.of(2020, 2), MonthDay.of(2, 29), OffsetTime.of(1, 2, 3, 4, ZoneOffset.UTC), OffsetDateTime.MAX, LocalDateTime.MIN, LocalTime.NOON, Month.MAY},
            a -> Arrays.toString(a));
        c("ZoneId.systemDefault", () -> ZoneId.systemDefault(), z -> z == ZoneId.systemDefault() || z.equals(ZoneId.systemDefault()));
        c("java.time in a HashSet", () -> new HashSet<Object>(Arrays.asList(LocalDate.of(2020, 1, 1), JapaneseDate.of(2019, 4, 30), Duration.ofDays(1), HijrahDate.of(1445, 5, 1))),
            s -> s.contains(JapaneseDate.of(2019, 4, 30)) + " " + s.contains(HijrahDate.of(1445, 5, 1)) + s.contains(LocalDate.of(2020, 1, 1)) + s.remove(JapaneseDate.of(2019, 4, 30)) + s.size());
    }

    static void text() {
        Date date = new Date(1700000000000L);
        c("DecimalFormat", () -> new DecimalFormat("#,##0.00;(#)", DecimalFormatSymbols.getInstance(Locale.GERMANY)), f -> { String a = f.format(-1234.567) + f.parse("1.234,5"); f.setMaximumFractionDigits(4); f.setGroupingUsed(false); return a + f.format(1234.56789) + f.toPattern(); });
        c("NumberFormat instances", () -> new NumberFormat[] {NumberFormat.getInstance(Locale.FRANCE), NumberFormat.getCurrencyInstance(Locale.JAPAN), NumberFormat.getPercentInstance(Locale.US), NumberFormat.getIntegerInstance()},
            a -> { StringBuilder s = new StringBuilder(); for (NumberFormat f : a) { s.append(f.format(1234.567)).append(' '); f.setMinimumFractionDigits(3); s.append(f.format(2)).append(f.getCurrency()).append(' '); } return s; });
        c("CompactNumberFormat", () -> (NumberFormat) NumberFormat.class.getMethod("getCompactNumberInstance", Locale.class, Class.forName("java.text.NumberFormat$Style")).invoke(null, Locale.US, Enum.valueOf((Class) Class.forName("java.text.NumberFormat$Style"), "SHORT")),
            f -> { String a = f.format(1234567) + f.parse("2K"); f.setMaximumFractionDigits(2); return a + f.format(1234567) + f.equals(f.clone()); });
        c("DecimalFormat subclass", () -> new DecimalFormat("0.0") { }, f -> { f.setMaximumFractionDigits(3); return f.format(1.23456) + f.toPattern(); });
        c("DecimalFormatSymbols", () -> DecimalFormatSymbols.getInstance(Locale.GERMANY), s -> { char g = s.getGroupingSeparator(); s.setGroupingSeparator('_'); return g + "" + s.getGroupingSeparator() + s.getCurrency() + DecimalFormatSymbols.getInstance(Locale.GERMANY).getGroupingSeparator(); });
        c("SimpleDateFormat", () -> new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS zzzz G", Locale.UK), f -> { String a = f.format(date); f.setTimeZone(TimeZone.getTimeZone("Asia/Tokyo")); f.applyPattern("EEEE d MMMM yyyy HH:mm z"); return a + f.format(date) + f.parse("Wednesday 15 November 2023 07:13 JST").getTime() + f.toPattern(); });
        c("SimpleDateFormat used", () -> { SimpleDateFormat f = new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US); f.format(date); f.parse("2020-02-03 04:05"); return f; }, f -> f.format(date) + f.parse("2021-02-03 04:05").getTime() + f.getCalendar().getTime().getTime());
        c("SimpleDateFormat subclass", () -> new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US) { }, f -> { String a = f.format(date); f.setLenient(false); f.getCalendar().setTimeZone(TimeZone.getTimeZone("UTC")); return a + f.format(date) + f.parse("2021-02-03 04:05").getTime(); });
        c("SimpleDateFormat ja_JP_JP subclass", () -> new SimpleDateFormat("GGGG y MM dd", new Locale("ja", "JP", "JP")) { }, f -> f.format(date) + f.parse(f.format(date)).getTime());
        c("DateFormat instances", () -> new DateFormat[] {DateFormat.getDateInstance(DateFormat.LONG, Locale.FRANCE), DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.FULL, Locale.US), DateFormat.getTimeInstance(DateFormat.MEDIUM, new Locale("ja", "JP", "JP")), DateFormat.getDateInstance(DateFormat.FULL, new Locale("th", "TH", "TH"))},
            a -> { StringBuilder s = new StringBuilder(); for (DateFormat f : a) { s.append(f.format(date)).append('|'); f.setTimeZone(TimeZone.getTimeZone("UTC")); s.append(f.format(date)).append('|'); } return s; });
        c("DateFormatSymbols", () -> DateFormatSymbols.getInstance(Locale.GERMANY), s -> { String[] m = s.getMonths(); m[0] = "x"; s.setMonths(m); return s.getMonths()[0] + s.getWeekdays()[2] + DateFormatSymbols.getInstance(Locale.GERMANY).getMonths()[0] + s.getZoneStrings().length; });
        c("MessageFormat", () -> new MessageFormat("{0,number,#.#} at {1,date,yyyy} {2} {3,choice,0#none|1#one|1<many}", Locale.US), f -> { String a = f.format(new Object[] {1.25, date, "s", 5}); f.setFormatByArgumentIndex(0, new DecimalFormat("000")); return a + f.format(new Object[] {1.25, date, "s", 1}) + f.toPattern() + Arrays.toString(f.parse("001 at 2023 s one")); });
        c("ChoiceFormat", () -> new ChoiceFormat("0#no|1#one|2#many"), f -> { String a = f.format(1) + f.format(7); f.applyPattern("0#zero|5#five"); return a + f.format(7) + f.toPattern(); });
        c("Collator", () -> Collator.getInstance(Locale.GERMANY), col -> { String a = "" + col.compare("a", "ä") + col.compare("A", "a"); col.setStrength(Collator.PRIMARY); return a + col.compare("a", "ä") + col.compare("A", "a") + col.getCollationKey("abc").compareTo(col.getCollationKey("abd")) + col.equals(Collator.getInstance(Locale.GERMANY)); });
        c("RuleBasedCollator", () -> new RuleBasedCollator("< c < b < a"), col -> col.compare("a", "b") + " " + col.getRules() + col.getCollationKey("ab").compareTo(col.getCollationKey("ba")) + Arrays.toString(col.getCollationKey("a").toByteArray()));
        c("CollationKey", () -> Collator.getInstance(Locale.US).getCollationKey("hello"), k -> k.getSourceString() + k.compareTo(Collator.getInstance(Locale.US).getCollationKey("help")) + k.equals(Collator.getInstance(Locale.US).getCollationKey("hello")));
        c("BreakIterator word", () -> { BreakIterator b = BreakIterator.getWordInstance(Locale.US); b.setText("Hello brave new world."); b.first(); b.next(); return b; }, b -> { String a = b.current() + " " + b.next() + " " + b.next() + " " + b.following(12); b.setText("a b"); return a + b.last() + b.previous(); });
        c("BreakIterator sentence/line/char", () -> { BreakIterator[] a = {BreakIterator.getSentenceInstance(Locale.US), BreakIterator.getLineInstance(Locale.US), BreakIterator.getCharacterInstance()}; for (BreakIterator b : a) { b.setText("One two. Three é."); b.next(); } return a; },
            a -> { StringBuilder s = new StringBuilder(); for (BreakIterator b : a) { for (int i = b.current(); i != BreakIterator.DONE; i = b.next()) { s.append(i).append(' '); } s.append('|'); } return s; });
        c("StringCharacterIterator", () -> { StringCharacterIterator i = new StringCharacterIterator("abcdef", 1, 5, 2); i.next(); return i; }, i -> "" + i.current() + i.next() + i.last() + i.getIndex() + i.getEndIndex());
        c("AttributedString", () -> { AttributedString s = new AttributedString("styled text"); s.addAttribute(java.awt.font.TextAttribute.WEIGHT, java.awt.font.TextAttribute.WEIGHT_BOLD, 0, 6); s.addAttribute(java.awt.font.TextAttribute.LANGUAGE, Locale.UK); return s; },
            s -> { s.addAttribute(java.awt.font.TextAttribute.UNDERLINE, java.awt.font.TextAttribute.UNDERLINE_ON, 2, 4); AttributedCharacterIterator i = s.getIterator(); StringBuilder b = new StringBuilder(); for (char ch = i.first(); ch != CharacterIterator.DONE; ch = i.setIndex(i.getRunLimit())) { b.append(i.getIndex()).append(new TreeMap<>(asStrings(i.getAttributes()))).append(i.getAttribute(java.awt.font.TextAttribute.WEIGHT) == java.awt.font.TextAttribute.WEIGHT_BOLD); if (i.getRunLimit() >= i.getEndIndex()) { break; } } return b; });
        c("Format.Field", () -> new Object[] {NumberFormat.Field.INTEGER, DateFormat.Field.YEAR, MessageFormat.Field.ARGUMENT, java.awt.font.TextAttribute.FONT}, a -> a[0] == NumberFormat.Field.INTEGER && a[1] == DateFormat.Field.YEAR && a[2] == MessageFormat.Field.ARGUMENT && a[3] == java.awt.font.TextAttribute.FONT);
        c("formatToCharacterIterator", () -> new DecimalFormat("#,##0.0").formatToCharacterIterator(1234.5), i -> { StringBuilder b = new StringBuilder(); for (char ch = i.first(); ch != CharacterIterator.DONE; ch = i.next()) { b.append(ch).append(i.getAttributes().keySet().contains(NumberFormat.Field.INTEGER) ? "i" : "-"); } return b; });
        c("Bidi", () -> new Bidi("abc אבג def", Bidi.DIRECTION_LEFT_TO_RIGHT), b -> b.getRunCount() + " " + b.isMixed() + b.getLevelAt(5) + b.getRunLimit(0) + b.createLineBidi(2, 8).getRunCount());
        c("ParsePosition/FieldPosition", () -> new Object[] {new ParsePosition(3), new FieldPosition(NumberFormat.Field.FRACTION)}, a -> { ((ParsePosition) a[0]).setErrorIndex(2); new DecimalFormat("0.00").format(1.5, new StringBuffer(), (FieldPosition) a[1]); return a[0] + " " + ((FieldPosition) a[1]).getBeginIndex() + ((FieldPosition) a[1]).getEndIndex(); });
        c("Normalizer forms/Annotation", () -> new Object[] {Normalizer.Form.NFC, new Annotation("v")}, a -> a[0] == Normalizer.Form.NFC ? a[1].toString() : "copied");
    }

    static Map<String, String> asStrings(Map<?, ?> map) {
        Map<String, String> result = new HashMap<>();
        map.forEach((k, v) -> result.put(String.valueOf(k), String.valueOf(v)));
        return result;
    }

    static void regex() {
        c("Matcher mid-find", () -> { Matcher m = Pattern.compile("(?<w>\\w+)@(\\d+)").matcher("a@1 bb@22 ccc@333"); m.find(); return m; }, m -> { String a = m.group("w") + m.group(2) + m.start(); m.find(); a += m.group() + m.end(); m.find(); a += m.group(1) + m.hitEnd(); a += m.find(); m.reset("zz@9"); return a + m.matches() + m.group("w"); });
        c("Matcher appendReplacement", () -> { Matcher m = Pattern.compile("o").matcher("foo boo"); m.find(); return m; }, m -> { StringBuffer b = new StringBuffer(); do { m.appendReplacement(b, "0"); } while (m.find()); m.appendTail(b); return b; });
        c("Matcher region/usePattern", () -> { Matcher m = Pattern.compile("\\d+").matcher("12 ab 34 cd"); m.region(3, 11).useTransparentBounds(true); return m; }, m -> { String a = m.find() + m.group() + m.regionStart(); m.usePattern(Pattern.compile("[a-z]+")); return a + m.find() + m.group() + m.pattern() + m.hasTransparentBounds(); });
        c("MatchResult", () -> { Matcher m = Pattern.compile("(a)(b)?").matcher("xa"); m.find(); return m.toMatchResult(); }, r -> r.group() + r.start() + r.group(2) + r.groupCount());
        c("Pattern identity", () -> { Pattern p = Pattern.compile("a+", Pattern.CASE_INSENSITIVE); return new Object[] {p, p.matcher("AAA")}; }, a -> ((Matcher) a[1]).pattern() == a[0] ? "" + ((Matcher) a[1]).matches() + a[0] : "pattern copied");
        c("Matcher on StringBuilder", () -> { StringBuilder text = new StringBuilder("ab12"); return new Object[] {text, Pattern.compile("\\d+").matcher(text)}; }, a -> { ((StringBuilder) a[0]).append("345"); Matcher m = (Matcher) a[1]; m.reset(); return m.find() + m.group(); });
        c("Pattern.asPredicate/splitAsStream", () -> new Object[] {Pattern.compile("^a").asPredicate(), Pattern.compile(",").splitAsStream("a,b,c")}, a -> ((Predicate<String>) a[0]).test("ab") + " " + ((Stream<String>) a[1]).collect(Collectors.toList()));
    }

    static void ioNio() {
        c("ByteArrayInputStream", () -> { ByteArrayInputStream in = new ByteArrayInputStream(new byte[] {1, 2, 3, 4, 5}); in.read(); in.mark(0); return in; }, in -> { int a = in.read(); in.read(); in.reset(); return a + " " + in.read() + in.available(); });
        c("ByteArrayOutputStream", () -> { ByteArrayOutputStream out = new ByteArrayOutputStream(); out.write(1); return out; }, out -> { out.write(2); return Arrays.toString(out.toByteArray()) + out.size(); });
        c("StringWriter/PrintWriter", () -> { StringWriter w = new StringWriter(); PrintWriter p = new PrintWriter(w); p.print("a"); return new Object[] {w, p}; }, a -> { ((PrintWriter) a[1]).printf("%d", 5); ((PrintWriter) a[1]).flush(); return a[0].toString() + ((PrintWriter) a[1]).checkError(); });
        c("StringReader/BufferedReader", () -> { BufferedReader r = new BufferedReader(new StringReader("line1\nline2\nline3")); r.readLine(); return r; }, r -> r.readLine() + r.read() + r.readLine() + r.readLine());
        c("LineNumberReader/PushbackReader", () -> { LineNumberReader l = new LineNumberReader(new StringReader("a\nb\nc")); l.readLine(); PushbackReader p = new PushbackReader(new StringReader("xyz"), 2); p.read(); p.unread('q'); return new Reader[] {l, p}; },
            a -> ((LineNumberReader) a[0]).readLine() + ((LineNumberReader) a[0]).getLineNumber() + (char) a[1].read() + (char) a[1].read());
        c("DataInputStream", () -> { ByteArrayOutputStream b = new ByteArrayOutputStream(); DataOutputStream o = new DataOutputStream(b); o.writeInt(7); o.writeUTF("hi"); o.writeLong(9); DataInputStream in = new DataInputStream(new ByteArrayInputStream(b.toByteArray())); in.readInt(); return in; }, in -> in.readUTF() + in.readLong() + in.available());
        c("CharArrayWriter/Reader", () -> { CharArrayWriter w = new CharArrayWriter(); w.write("abc"); return new Object[] {w, new CharArrayReader("xyz".toCharArray(), 1, 2)}; }, a -> { ((CharArrayWriter) a[0]).append('d'); return a[0].toString() + (char) ((Reader) a[1]).read(); });
        c("StreamTokenizer", () -> { StreamTokenizer t = new StreamTokenizer(new StringReader("a 12 'q' b")); t.nextToken(); return t; }, t -> t.sval + t.nextToken() + t.nval + t.nextToken() + t.sval + t.nextToken() + t.sval + t.lineno());
        c("SequenceInputStream", () -> new SequenceInputStream(new ByteArrayInputStream(new byte[] {1}), new ByteArrayInputStream(new byte[] {2})), in -> in.read() + " " + in.read() + in.read());
        c("ObjectOutputStream on bytes", () -> { ByteArrayOutputStream b = new ByteArrayOutputStream(); ObjectOutputStream o = new ObjectOutputStream(b); o.writeObject("first"); return new Object[] {b, o}; },
            a -> { ObjectOutputStream o = (ObjectOutputStream) a[1]; o.writeObject("first"); o.writeObject(new ArrayList<>(Arrays.asList(1))); o.flush(); ObjectInputStream in = new ObjectInputStream(new ByteArrayInputStream(((ByteArrayOutputStream) a[0]).toByteArray())); return in.readObject() + "" + in.readObject() + in.readObject(); });
        c("PipedInputStream unconnected", () -> new PipedInputStream(), in -> { PipedOutputStream out = new PipedOutputStream(in); out.write(5); return in.read(); });
        c("File holder", () -> new Object[] {new File("/tmp/a"), java.nio.file.Paths.get("/tmp/b"), java.nio.file.FileSystems.getDefault(), java.nio.file.attribute.FileTime.fromMillis(5)}, a -> Arrays.toString(a) + (a[2] == java.nio.file.FileSystems.getDefault()));
        c("ByteBuffer heap", () -> { ByteBuffer b = ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN); b.putInt(0x01020304); return b; }, b -> { b.put((byte) 9); b.flip(); return b.getInt() + " " + b.order() + b.remaining() + Arrays.toString(b.array()) + b; });
        c("ByteBuffer views share", () -> { ByteBuffer b = ByteBuffer.wrap(new byte[] {1, 2, 3, 4, 5, 6, 7, 8}); return new Buffer[] {b, b.duplicate(), b.slice(), b.asReadOnlyBuffer(), b.asIntBuffer(), b.asCharBuffer()}; },
            a -> { ((ByteBuffer) a[0]).put(0, (byte) 77); return ((ByteBuffer) a[1]).get(0) + " " + ((ByteBuffer) a[2]).get(0) + ((ByteBuffer) a[3]).get(0) + " " + ((IntBuffer) a[4]).get(0) + a[3].isReadOnly() + (int) ((CharBuffer) a[5]).get(0); });
        c("CharBuffer.wrap string/IntBuffer", () -> new Buffer[] {CharBuffer.wrap("hello", 1, 4), IntBuffer.wrap(new int[] {1, 2, 3}, 1, 2), LongBuffer.allocate(2), DoubleBuffer.wrap(new double[] {1.5})}, a -> a[0].toString() + ((IntBuffer) a[1]).put(9).position() + Arrays.toString(((IntBuffer) a[1]).array()) + ((LongBuffer) a[2]).put(5L).flip() + ((DoubleBuffer) a[3]).get());
        c("Charset coder", () -> { CharsetEncoder e = StandardCharsets.UTF_8.newEncoder().onMalformedInput(CodingErrorAction.REPLACE); CharsetDecoder d = StandardCharsets.UTF_16.newDecoder(); return new Object[] {e, d, StandardCharsets.UTF_8}; },
            a -> Arrays.toString(((CharsetEncoder) a[0]).encode(CharBuffer.wrap("äb")).array()) + ((CharsetDecoder) a[1]).decode(ByteBuffer.wrap(new byte[] {(byte) 0xFE, (byte) 0xFF, 0, 65})) + (a[2] == StandardCharsets.UTF_8) + ((CharsetEncoder) a[0]).malformedInputAction());
        c("file attributes", () -> java.nio.file.Files.readAttributes(java.nio.file.Paths.get("/tmp"), java.nio.file.attribute.PosixFileAttributes.class), at -> at.isDirectory() + " " + at.owner().getName().isEmpty() + at.permissions().contains(java.nio.file.attribute.PosixFilePermission.OWNER_READ) + (at.fileKey() != null));
        c("OpenOptions/StandardCopyOption", () -> new Object[] {java.nio.file.StandardOpenOption.APPEND, java.nio.file.LinkOption.NOFOLLOW_LINKS, java.nio.file.attribute.PosixFilePermissions.fromString("rwxr-x---")}, a -> a[0] == java.nio.file.StandardOpenOption.APPEND ? a[2].toString().length() : -1);
    }

    static void net() {
        c("URI/URL/InetAddress", () -> new Object[] {URI.create("http://example.org/a?b#c"), new URL("http://example.org:8080/x"), InetAddress.getByAddress("h", new byte[] {10, 0, 0, 1}), new InetSocketAddress("127.0.0.1", 80), InetAddress.getByAddress(new byte[16]), InetSocketAddress.createUnresolved("nowhere.invalid", 1)},
            a -> Arrays.toString(a) + ((URL) a[1]).getPort() + ((InetSocketAddress) a[3]).getAddress().isLoopbackAddress());
        c("Proxy", () -> new Object[] {java.net.Proxy.NO_PROXY, new java.net.Proxy(java.net.Proxy.Type.HTTP, new InetSocketAddress("127.0.0.1", 3128))},
            a -> (a[0] == java.net.Proxy.NO_PROXY) + " " + a[1] + a[1].equals(new java.net.Proxy(java.net.Proxy.Type.HTTP, new InetSocketAddress("127.0.0.1", 3128))) + new URL("http://127.0.0.1:1/").openConnection((java.net.Proxy) a[0]).getClass().getSimpleName());
        c("HttpCookie", () -> { HttpCookie cookie = new HttpCookie("n", "v"); cookie.setMaxAge(100); cookie.setDomain(".example.org"); return cookie; }, k -> { k.setValue("w"); return k.toString() + k.getDomain() + k.getMaxAge() + k.hasExpired() + HttpCookie.domainMatches(k.getDomain(), "a.example.org"); });
        c("CookieManager", () -> { CookieManager m = new CookieManager(null, CookiePolicy.ACCEPT_ALL); m.getCookieStore().add(URI.create("http://example.org/"), new HttpCookie("a", "1")); return m; },
            m -> { m.getCookieStore().add(URI.create("http://example.org/"), new HttpCookie("b", "2")); return new TreeMap<>(m.get(URI.create("http://example.org/x"), new HashMap<>())).toString() + m.getCookieStore().getCookies().size() + m.getCookieStore().getURIs(); });
        c("URLConnection unopened", () -> new URL("http://127.0.0.1:1/x").openConnection(), u -> { u.setRequestProperty("A", "b"); u.setConnectTimeout(5); return u.getRequestProperty("A") + u.getURL() + u.getConnectTimeout(); });
        c("HttpRequest", () -> java.net.http.HttpRequest.newBuilder(URI.create("http://example.org/")).header("A", "b").timeout(Duration.ofSeconds(3)).POST(java.net.http.HttpRequest.BodyPublishers.ofString("body")).build(),
            r -> r.method() + r.uri() + r.headers().map() + r.timeout() + r.bodyPublisher().get().contentLength() + r.equals(java.net.http.HttpRequest.newBuilder(URI.create("http://example.org/")).header("A", "b").POST(java.net.http.HttpRequest.BodyPublishers.noBody()).build()));
        c("HttpRequest.Builder", () -> java.net.http.HttpRequest.newBuilder(URI.create("http://example.org/")).header("A", "b"), b -> b.header("C", "d").GET().build().headers().map().toString());
        c("NetworkInterface", () -> NetworkInterface.getByName("lo"), n -> n == NetworkInterface.getByName("lo") || n.equals(NetworkInterface.getByName("lo")));
    }

    @SuppressWarnings("unchecked")
    static void reflectAndLambdas() {
        c("Proxy with a stateful handler", () -> (Greeter) java.lang.reflect.Proxy.newProxyInstance(JdkTypesSweep.class.getClassLoader(), new Class<?>[] {Greeter.class}, new Counter()), g -> g.greet("a") + g.greet("b") + g.count() + g + java.lang.reflect.Proxy.isProxyClass(g.getClass()));
        c("Proxy with a lambda handler", () -> { List<String> log = new ArrayList<>(); return (Greeter) java.lang.reflect.Proxy.newProxyInstance(JdkTypesSweep.class.getClassLoader(), new Class<?>[] {Greeter.class}, (p, m, a) -> { log.add(m.getName()); return m.getName().equals("count") ? (Object) log.size() : m.getName() + log; }); },
            g -> g.greet("a") + g.count() + g.greet("b"));
        c("Proxy of a JDK interface", () -> { List<Object> seen = new ArrayList<>(); return (Comparator<String>) java.lang.reflect.Proxy.newProxyInstance(null, new Class<?>[] {Comparator.class}, new Recorder(seen)); }, cmp -> cmp.compare("a", "b") + " " + cmp.compare("x", "y"));
        c("annotation instance", () -> Annotated.class.getAnnotation(Marker.class), m -> m.value() + Arrays.toString(m.numbers()) + m.equals(Annotated.class.getAnnotation(Marker.class)) + m.annotationType().getSimpleName() + (m.hashCode() == Annotated.class.getAnnotation(Marker.class).hashCode()));
        c("reflection objects shared", () -> new Object[] {String.class.getMethod("length"), String.class.getDeclaredFields()[0], String.class.getConstructor(), JdkTypesSweep.class.getClassLoader(), Object.class.getModule(), JdkTypesSweep.class.getPackage(), java.lang.invoke.MethodHandles.lookup(), java.lang.invoke.MethodType.methodType(void.class), String.class.getMethod("length").getParameters()},
            a -> a[0] == a[0] && a[3] == JdkTypesSweep.class.getClassLoader() && a[4] == Object.class.getModule() ? "shared " + a[0] : "copied");
        c("MethodHandle/VarHandle", () -> new Object[] {java.lang.invoke.MethodHandles.lookup().findVirtual(String.class, "length", java.lang.invoke.MethodType.methodType(int.class)), java.lang.invoke.MethodHandles.arrayElementVarHandle(int[].class)},
            a -> { try { return (int) ((java.lang.invoke.MethodHandle) a[0]).invoke("four"); } catch (Throwable e) { return e; } });
        c("generic types", () -> new Object[] {Holder.class.getDeclaredField("items").getGenericType(), Map.class.getTypeParameters()[0], Collections.class.getMethod("max", Collection.class).getGenericReturnType(), List[].class.getMethod("clone").getGenericReturnType()},
            a -> a[0].toString() + a[1] + a[2] + a[0].equals(Holder.class.getDeclaredField("items").getGenericType()) + a[1].equals(Map.class.getTypeParameters()[0]) + ((ParameterizedType) a[0]).getActualTypeArguments()[0] + Arrays.toString(((TypeVariable<?>) a[1]).getBounds()));
        c("lambdas of a holder", () -> new Holder(), h -> {
            h.adder.run();
            h.base = 20;
            String a = h.size.get() + " " + h.bound.apply("q") + h.staticRef.get() + h.unbound.apply("four") + h.jdk.compare("a", "bb") + h.composed.test("abc") + h.composed.test("");
            return a + h.items;
        });
        c("lambda capturing primitives and arrays", () -> { int[] counter = {0}; long big = 1L << 40; double d = 1.5; char ch = 'c'; boolean flag = true; byte by = 3; short sh = 4; float f = 2.5f; String s = "s"; return (Supplier<String>) () -> (counter[0]++) + " " + big + d + ch + flag + by + sh + f + s; },
            s -> s.get() + s.get());
        c("lambda cycle", () -> { Supplier<Object>[] box = new Supplier[1]; box[0] = () -> box; return box[0]; }, s -> ((Object[]) s.get())[0] == s);
        c("lambda capturing a lambda", () -> { List<String> l = new ArrayList<>(); Consumer<String> add = l::add; Supplier<Integer> size = l::size; return (Function<String, Integer>) x -> { add.accept(x); return size.get(); }; }, f -> f.apply("a") + f.apply("b"));
        c("serializable lambda", () -> { StringBuilder b = new StringBuilder("s"); return (Supplier<String> & Serializable) () -> b.append("!").toString(); }, s -> s.get() + s.get());
        c("Function.andThen/compose/identity", () -> { List<String> log = new ArrayList<>(); Function<String, String> f = x -> { log.add(x); return x + log.size(); }; return new Object[] {f.andThen(String::toUpperCase).compose((String x) -> x + "c"), Function.identity(), log}; },
            a -> ((Function<String, String>) a[0]).apply("a") + ((Function<String, String>) a[0]).apply("b") + a[2] + (a[1] == Function.identity()));
        c("Comparator chain", () -> Comparator.comparing(String::length).thenComparing(Comparator.reverseOrder()).reversed(), cmp -> { List<String> l = new ArrayList<>(Arrays.asList("bb", "a", "ccc", "aa")); l.sort(cmp); return l; });
        c("Comparator.nullsFirst/comparingInt", () -> Comparator.nullsFirst(Comparator.comparingInt(String::length)), cmp -> { List<String> l = new ArrayList<>(Arrays.asList("bb", null, "a")); l.sort(cmp); return l; });
        c("Map.Entry.comparingByKey", () -> Map.Entry.<String, Integer>comparingByKey().thenComparing(Map.Entry.comparingByValue()), cmp -> cmp.compare(Map.entry("a", 1), Map.entry("a", 2)));
        c("BinaryOperator.minBy/Predicate.not", () -> new Object[] {BinaryOperator.minBy(Comparator.<String>naturalOrder()), Predicate.isEqual("x"), Predicate.not(String::isEmpty), UnaryOperator.identity()}, a -> ((BinaryOperator<String>) a[0]).apply("b", "a") + ((Predicate<String>) a[1]).test("x") + ((Predicate<String>) a[2]).test(""));
        c("Optional.map chain holder", () -> Optional.of("x").map(s -> new StringBuilder(s)), o -> o.get().append("y").toString());
        c("Runnable inner class", () -> { List<String> out = new ArrayList<>(); return new Object[] {out, new Runnable() { int n; @Override public void run() { out.add("run" + n++); } }}; }, a -> { ((Runnable) a[1]).run(); ((Runnable) a[1]).run(); return a[0].toString(); });
        c("local class capturing", () -> { StringBuilder captured = new StringBuilder("c"); class Local { String go() { return captured.append("!").toString(); } } return new Object[] {new Local(), captured}; }, a -> call(a[0], "go", new Class<?>[0]) + "" + a[1]);
        c("enum with body and state", () -> new Object[] {Color.GREEN, EnumSet.of(Color.GREEN), new EnumMap<>(Collections.singletonMap(Color.GREEN, "g"))}, a -> a[0] == Color.GREEN && ((Set<?>) a[1]).contains(Color.GREEN) ? a[2].toString() : "enum copied");
    }

    static final class Recorder implements InvocationHandler {
        final List<Object> seen;
        Recorder(List<Object> seen) { this.seen = seen; }
        @Override public Object invoke(Object proxy, Method method, Object[] args) { seen.add(args == null ? null : args[0]); return seen.size(); }
    }

    static void security() {
        c("MessageDigest", () -> { MessageDigest d = MessageDigest.getInstance("SHA-256"); d.update(new byte[] {1, 2, 3}); return d; }, d -> { d.update((byte) 4); return Arrays.toString(d.digest()) + d.getAlgorithm(); });
        c("MessageDigest MD5/SHA-1/SHA3", () -> { MessageDigest[] a = {MessageDigest.getInstance("MD5"), MessageDigest.getInstance("SHA-1"), MessageDigest.getInstance("SHA3-256"), MessageDigest.getInstance("SHA-512")}; for (MessageDigest d : a) { d.update("abc".getBytes()); } return a; },
            a -> { StringBuilder s = new StringBuilder(); for (MessageDigest d : a) { d.update((byte) 4); s.append(new BigInteger(1, d.digest()).toString(16)).append(' '); } return s; });
        c("Mac", () -> { javax.crypto.Mac m = javax.crypto.Mac.getInstance("HmacSHA256"); m.init(new javax.crypto.spec.SecretKeySpec(new byte[] {1, 2, 3, 4}, "HmacSHA256")); m.update((byte) 1); return m; }, m -> { m.update((byte) 2); return Arrays.toString(m.doFinal()); });
        c("SecretKeySpec/IvParameterSpec", () -> new Object[] {new javax.crypto.spec.SecretKeySpec(new byte[16], "AES"), new javax.crypto.spec.IvParameterSpec(new byte[] {1, 2})}, a -> a[0].equals(new javax.crypto.spec.SecretKeySpec(new byte[16], "AES")) + Arrays.toString(((javax.crypto.spec.IvParameterSpec) a[1]).getIV()));
        c("Cipher AES/GCM", () -> { javax.crypto.Cipher ci = javax.crypto.Cipher.getInstance("AES/GCM/NoPadding"); ci.init(javax.crypto.Cipher.ENCRYPT_MODE, new javax.crypto.spec.SecretKeySpec(new byte[16], "AES"), new javax.crypto.spec.GCMParameterSpec(128, new byte[12])); ci.update(new byte[] {1, 2, 3}); return ci; }, ci -> Arrays.toString(ci.doFinal(new byte[] {4})));
        c("Cipher AES/CBC", () -> { javax.crypto.Cipher ci = javax.crypto.Cipher.getInstance("AES/CBC/PKCS5Padding"); ci.init(javax.crypto.Cipher.ENCRYPT_MODE, new javax.crypto.spec.SecretKeySpec(new byte[16], "AES"), new javax.crypto.spec.IvParameterSpec(new byte[16])); ci.update(new byte[20]); return ci; }, ci -> Arrays.toString(ci.doFinal(new byte[] {4})));
        c("KeyPair EC", () -> { KeyPairGenerator g = KeyPairGenerator.getInstance("EC"); g.initialize(256); return g.generateKeyPair(); }, kp -> { Signature s = Signature.getInstance("SHA256withECDSA"); s.initSign(kp.getPrivate()); s.update((byte) 1); byte[] sig = s.sign(); Signature v = Signature.getInstance("SHA256withECDSA"); v.initVerify(kp.getPublic()); v.update((byte) 1); return v.verify(sig) + kp.getPublic().getAlgorithm() + kp.getPublic().getEncoded().length; });
        c("KeyPair RSA equals", () -> { KeyPairGenerator g = KeyPairGenerator.getInstance("RSA"); g.initialize(1024); KeyPair kp = g.generateKeyPair(); return new Object[] {kp, kp.getPublic().getEncoded()}; }, a -> Arrays.equals(((KeyPair) a[0]).getPublic().getEncoded(), (byte[]) a[1]) + ((KeyPair) a[0]).getPrivate().getFormat());
        c("Signature mid-update", () -> { KeyPairGenerator g = KeyPairGenerator.getInstance("EC"); g.initialize(256); KeyPair kp = g.generateKeyPair(); Signature s = Signature.getInstance("SHA256withECDSA"); s.initVerify(kp.getPublic()); s.update((byte) 1); Signature signer = Signature.getInstance("SHA256withECDSA"); signer.initSign(kp.getPrivate()); signer.update(new byte[] {1, 2}); return new Object[] {s, signer.sign()}; },
            a -> { ((Signature) a[0]).update((byte) 2); return ((Signature) a[0]).verify((byte[]) a[1]); });
        c("SecureRandom/Provider shared", () -> new Object[] {new SecureRandom(), Security.getProviders()[0]}, a -> a[1] == Security.getProviders()[0]);
        c("X500Principal/CodeSource", () -> new Object[] {new javax.security.auth.x500.X500Principal("CN=Duke, O=Java"), new CodeSource(new URL("file:/tmp/x.jar"), (java.security.cert.Certificate[]) null)}, a -> a[0].toString() + a[0].equals(new javax.security.auth.x500.X500Principal("CN=Duke,O=Java")) + a[1]);
        c("Permissions", () -> { Permissions p = new Permissions(); p.add(new java.io.FilePermission("/tmp/-", "read")); p.add(new RuntimePermission("x")); return p; }, p -> p.implies(new java.io.FilePermission("/tmp/a/b", "read")) + " " + p.implies(new RuntimePermission("y")) + Collections.list(p.elements()).size());
        c("KeyStore in memory", () -> { KeyStore ks = KeyStore.getInstance("PKCS12"); ks.load(null, null); ks.setEntry("k", new KeyStore.SecretKeyEntry(new javax.crypto.spec.SecretKeySpec(new byte[16], "AES")), new KeyStore.PasswordProtection("pw".toCharArray())); return ks; },
            ks -> { ks.deleteEntry("zz"); return ks.size() + " " + ks.containsAlias("k") + Arrays.toString(ks.getKey("k", "pw".toCharArray()).getEncoded()); });
    }

    static void desktopAndXml() {
        c("awt.Color", () -> new Object[] {java.awt.Color.RED, new java.awt.Color(1, 2, 3, 4), java.awt.Color.RED.darker()}, a -> (a[0] == java.awt.Color.RED) + " " + a[1] + ((java.awt.Color) a[1]).getAlpha() + a[2].equals(java.awt.Color.RED.darker()));
        c("awt geometry", () -> new Object[] {new java.awt.Point(1, 2), new java.awt.Rectangle(1, 2, 3, 4), new java.awt.Dimension(5, 6), new java.awt.Insets(1, 2, 3, 4), new java.awt.geom.AffineTransform(1, 0, 0, 1, 5, 5), new java.awt.geom.Point2D.Double(1.5, 2.5), new java.awt.Polygon(new int[] {0, 4, 4}, new int[] {0, 0, 4}, 3)},
            a -> { ((java.awt.Point) a[0]).translate(1, 1); ((java.awt.Rectangle) a[1]).grow(1, 1); ((java.awt.geom.AffineTransform) a[4]).rotate(Math.PI / 2); ((java.awt.Polygon) a[6]).addPoint(0, 4); return Arrays.toString(Arrays.copyOf(a, 6)) + Arrays.toString(((java.awt.Polygon) a[6]).xpoints) + ((java.awt.Polygon) a[6]).npoints + ((java.awt.Polygon) a[6]).contains(1, 2) + ((java.awt.Polygon) a[6]).getBounds(); });
        c("awt Path2D/Area/Stroke", () -> { java.awt.geom.Path2D p = new java.awt.geom.Path2D.Double(); p.moveTo(0, 0); p.lineTo(4, 0); p.lineTo(4, 4); return new Object[] {p, new java.awt.geom.Area(new java.awt.Rectangle(0, 0, 4, 4)), new java.awt.BasicStroke(2f, java.awt.BasicStroke.CAP_ROUND, java.awt.BasicStroke.JOIN_BEVEL, 1f, new float[] {1, 2}, 0)}; },
            a -> { ((java.awt.geom.Path2D) a[0]).closePath(); ((java.awt.geom.Area) a[1]).subtract(new java.awt.geom.Area(new java.awt.Rectangle(0, 0, 2, 2))); return ((java.awt.geom.Path2D) a[0]).getBounds2D() + " " + ((java.awt.geom.Path2D) a[0]).contains(3, 1) + ((java.awt.geom.Area) a[1]).contains(1, 1) + ((java.awt.geom.Area) a[1]).getBounds() + a[2].equals(new java.awt.BasicStroke(2f, 1, 2, 1f, new float[] {1, 2}, 0)); });
        c("awt Font/RenderingHints", () -> { java.awt.RenderingHints h = new java.awt.RenderingHints(java.awt.RenderingHints.KEY_ANTIALIASING, java.awt.RenderingHints.VALUE_ANTIALIAS_ON); return new Object[] {new java.awt.Font("Dialog", java.awt.Font.BOLD, 12), h}; },
            a -> { java.awt.RenderingHints h = (java.awt.RenderingHints) a[1]; h.put(java.awt.RenderingHints.KEY_RENDERING, java.awt.RenderingHints.VALUE_RENDER_SPEED); return a[0].toString() + (h.get(java.awt.RenderingHints.KEY_ANTIALIASING) == java.awt.RenderingHints.VALUE_ANTIALIAS_ON) + h.size(); });
        c("BufferedImage", () -> { java.awt.image.BufferedImage i = new java.awt.image.BufferedImage(4, 4, java.awt.image.BufferedImage.TYPE_INT_ARGB); i.setRGB(1, 1, 0xFF112233); return i; },
            i -> { i.setRGB(2, 2, 0xFF445566); java.awt.Graphics2D g = i.createGraphics(); g.setColor(java.awt.Color.RED); g.fillRect(0, 0, 1, 1); g.dispose(); java.awt.image.BufferedImage copy = new java.awt.image.BufferedImage(4, 4, java.awt.image.BufferedImage.TYPE_INT_RGB); copy.createGraphics().drawImage(i, 0, 0, null);
                return Integer.toHexString(i.getRGB(1, 1)) + Integer.toHexString(i.getRGB(2, 2)) + Integer.toHexString(i.getRGB(0, 0)) + Integer.toHexString(copy.getRGB(1, 1)) + i.getColorModel().getColorSpace().isCS_sRGB() + i.getType() + (i.getColorModel().getColorSpace() == java.awt.color.ColorSpace.getInstance(java.awt.color.ColorSpace.CS_sRGB)); });
        c("BufferedImage gray/indexed", () -> new java.awt.image.BufferedImage[] {new java.awt.image.BufferedImage(2, 2, java.awt.image.BufferedImage.TYPE_BYTE_GRAY), new java.awt.image.BufferedImage(2, 2, java.awt.image.BufferedImage.TYPE_BYTE_INDEXED), new java.awt.image.BufferedImage(2, 2, java.awt.image.BufferedImage.TYPE_3BYTE_BGR)},
            a -> { StringBuilder s = new StringBuilder(); for (java.awt.image.BufferedImage i : a) { i.setRGB(0, 0, 0xFF808080); s.append(Integer.toHexString(i.getRGB(0, 0))).append(i.getRaster().getDataBuffer().getSize()).append(' '); java.awt.image.BufferedImage t = new java.awt.image.BufferedImage(2, 2, 1); t.createGraphics().drawImage(i, 0, 0, null); s.append(Integer.toHexString(t.getRGB(0, 0))); } return s; });
        c("swing models", () -> { javax.swing.table.DefaultTableModel t = new javax.swing.table.DefaultTableModel(new Object[][] {{"a", 1}}, new Object[] {"n", "v"}); javax.swing.DefaultListModel<String> l = new javax.swing.DefaultListModel<>(); l.addElement("x"); javax.swing.tree.DefaultMutableTreeNode root = new javax.swing.tree.DefaultMutableTreeNode("root"); root.add(new javax.swing.tree.DefaultMutableTreeNode("child")); return new Object[] {t, l, new javax.swing.tree.DefaultTreeModel(root)}; },
            a -> { javax.swing.table.DefaultTableModel t = (javax.swing.table.DefaultTableModel) a[0]; t.addRow(new Object[] {"b", 2}); t.setValueAt("z", 0, 0); ((javax.swing.DefaultListModel<String>) a[1]).addElement("y"); javax.swing.tree.DefaultTreeModel m = (javax.swing.tree.DefaultTreeModel) a[2]; javax.swing.tree.DefaultMutableTreeNode r = (javax.swing.tree.DefaultMutableTreeNode) m.getRoot(); m.insertNodeInto(new javax.swing.tree.DefaultMutableTreeNode("c2"), r, 1);
                return t.getDataVector() + " " + a[1] + r.getChildCount() + r.getLastLeaf() + ((javax.swing.tree.DefaultMutableTreeNode) r.getFirstChild()).getParent() + r.depthFirstEnumeration().hasMoreElements(); });
        c("swing PlainDocument", () -> { javax.swing.text.PlainDocument d = new javax.swing.text.PlainDocument(); d.insertString(0, "hello\nworld", null); return d; }, d -> { d.insertString(5, "!", null); d.remove(0, 1); return d.getText(0, d.getLength()) + d.getDefaultRootElement().getElementCount() + d.getLength(); });
        c("swing DefaultStyledDocument", () -> { javax.swing.text.DefaultStyledDocument d = new javax.swing.text.DefaultStyledDocument(); javax.swing.text.SimpleAttributeSet bold = new javax.swing.text.SimpleAttributeSet(); javax.swing.text.StyleConstants.setBold(bold, true); d.insertString(0, "hello world", bold); return d; },
            d -> { javax.swing.text.SimpleAttributeSet it = new javax.swing.text.SimpleAttributeSet(); javax.swing.text.StyleConstants.setItalic(it, true); d.setCharacterAttributes(0, 5, it, false); d.insertString(11, "!", null); javax.swing.text.Element e = d.getCharacterElement(1); return d.getText(0, d.getLength()) + javax.swing.text.StyleConstants.isBold(e.getAttributes()) + javax.swing.text.StyleConstants.isItalic(e.getAttributes()) + javax.swing.text.StyleConstants.isItalic(d.getCharacterElement(7).getAttributes()) + e.getEndOffset(); });
        c("swing SimpleAttributeSet", () -> { javax.swing.text.SimpleAttributeSet s = new javax.swing.text.SimpleAttributeSet(); javax.swing.text.StyleConstants.setFontSize(s, 14); javax.swing.text.StyleConstants.setForeground(s, java.awt.Color.BLUE); return new Object[] {s, javax.swing.text.SimpleAttributeSet.EMPTY}; },
            a -> { javax.swing.text.SimpleAttributeSet s = (javax.swing.text.SimpleAttributeSet) a[0]; javax.swing.text.StyleConstants.setBold(s, true); return javax.swing.text.StyleConstants.getFontSize(s) + " " + (javax.swing.text.StyleConstants.getForeground(s) == java.awt.Color.BLUE) + s.getAttributeCount() + (a[1] == javax.swing.text.SimpleAttributeSet.EMPTY) + s.isDefined(javax.swing.text.StyleConstants.Bold); });
        c("swing undo/event list", () -> { javax.swing.undo.UndoManager u = new javax.swing.undo.UndoManager(); u.addEdit(new javax.swing.undo.AbstractUndoableEdit()); javax.swing.event.EventListenerList l = new javax.swing.event.EventListenerList(); l.add(java.awt.event.ActionListener.class, e -> { }); return new Object[] {u, l}; },
            a -> { javax.swing.undo.UndoManager u = (javax.swing.undo.UndoManager) a[0]; u.undo(); return u.canUndo() + " " + u.canRedo() + ((javax.swing.event.EventListenerList) a[1]).getListenerCount(); });
        c("DOM document", () -> javax.xml.parsers.DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(new ByteArrayInputStream("<a x='1'><b>text</b><c/></a>".getBytes())), d -> {
            org.w3c.dom.Element root = d.getDocumentElement(); root.setAttribute("y", "2"); root.appendChild(d.createElement("n")).setTextContent("new"); root.removeChild(root.getElementsByTagName("c").item(0));
            StringWriter w = new StringWriter(); javax.xml.transform.Transformer t = javax.xml.transform.TransformerFactory.newInstance().newTransformer(); t.setOutputProperty("omit-xml-declaration", "yes"); t.transform(new javax.xml.transform.dom.DOMSource(d), new javax.xml.transform.stream.StreamResult(w));
            return w + " " + d.getElementsByTagName("b").item(0).getTextContent() + (root.getOwnerDocument() == d) + root.getChildNodes().getLength(); });
        c("xml datatypes", () -> { javax.xml.datatype.DatatypeFactory f = javax.xml.datatype.DatatypeFactory.newInstance(); return new Object[] {f.newXMLGregorianCalendar("2020-01-02T03:04:05Z"), f.newDuration("P1DT2H"), new javax.xml.namespace.QName("urn:x", "local", "p")}; },
            a -> { javax.xml.datatype.XMLGregorianCalendar cal = (javax.xml.datatype.XMLGregorianCalendar) a[0]; cal.add((javax.xml.datatype.Duration) a[1]); return cal.toXMLFormat() + a[1] + a[2] + cal.toGregorianCalendar().getTimeInMillis() + (cal.getTimezone() == 0); });
        c("javax.management ObjectName", () -> new javax.management.ObjectName("d:type=T,name=n"), n -> n.getCanonicalName() + n.getKeyProperty("type") + n.equals(new javax.management.ObjectName("d:name=n,type=T")) + n.apply(new javax.management.ObjectName("d:type=T,name=n")) + n.isPattern());
        c("naming CompositeName", () -> new javax.naming.CompositeName("a/b/c"), n -> n.add("d").toString() + n.size() + n.getPrefix(2));
        c("prefs/rowset skipped: MemoryUsage", () -> new java.lang.management.MemoryUsage(1, 2, 3, 4), u -> u.toString());
    }

    static void shared() {
        same("String", () -> "s");
        same("Integer 100000", () -> 100000);
        same("Runtime", () -> Runtime.getRuntime());
        same("Thread context class loader", () -> Thread.currentThread().getContextClassLoader());
        same("ThreadLocal", () -> new ThreadLocal<String>());
        same("Charset", () -> StandardCharsets.UTF_8);
        same("Pattern", () -> Pattern.compile("x"));
        same("Path", () -> java.nio.file.Paths.get("/x"));
        same("Logger", () -> java.util.logging.Logger.getGlobal());
        same("SecureRandom", () -> new SecureRandom());
        same("ByteOrder", () -> ByteOrder.nativeOrder());
        same("non-capturing lambda", () -> (Runnable) () -> { });
        same("method reference", () -> (Function<String, String>) String::trim);
        same("Collections.emptyList", () -> Collections.emptyList());
        same("List.of()", () -> List.of());
        same("Optional.empty", () -> Optional.empty());
        same("Proxy.NO_PROXY", () -> java.net.Proxy.NO_PROXY);
        same("Redirect.INHERIT", () -> ProcessBuilder.Redirect.INHERIT);
        same("Collections.reverseOrder", () -> Collections.reverseOrder());
        same("Color.RED", () -> java.awt.Color.RED);
        same("TextAttribute", () -> java.awt.font.TextAttribute.WEIGHT);
        same("Level", () -> java.util.logging.Level.INFO);
        same("ProcessHandle", () -> ProcessHandle.current());
        same("MethodHandle", () -> java.lang.invoke.MethodHandles.identity(String.class));
        same("StackWalker default", () -> StackWalker.getInstance());
        same("Cloner", () -> Cloners.defaults());
        same("Toolset", () -> Toolsets.defaults());
        copied("new Object", () -> new Object());
        copied("StringBuilder", () -> new StringBuilder("x"));
        copied("Optional.of", () -> Optional.of(new StringBuilder("x")));
        copied("Date", () -> new Date());
        copied("AtomicInteger", () -> new AtomicInteger());
        copied("Random", () -> new Random());
        copied("int[1]", () -> new int[1]);
        same("int[0]", () -> new int[0]);
        copied("Color(1,2,3)", () -> new java.awt.Color(1, 2, 3));
        copied("ReentrantLock", () -> new ReentrantLock());
        copied("Object lock", () -> new Object[] {new Object()});
    }

    static void uncopyables() {
        uncopyable("Thread", () -> new Thread(() -> { }));
        uncopyable("current Thread", () -> Thread.currentThread());
        uncopyable("ThreadGroup", () -> Thread.currentThread().getThreadGroup());
        uncopyable("ExecutorService", () -> { ExecutorService e = Executors.newSingleThreadExecutor(); e.shutdown(); return e; });
        uncopyable("ForkJoinPool.commonPool", () -> ForkJoinPool.commonPool());
        uncopyable("CompletableFuture", () -> CompletableFuture.completedFuture("x"));
        uncopyable("FutureTask", () -> new FutureTask<>(() -> "x"));
        uncopyable("Timer", () -> { Timer t = new Timer(true); t.cancel(); return t; });
        uncopyable("WeakReference", () -> new java.lang.ref.WeakReference<>("x"));
        uncopyable("SoftReference", () -> new java.lang.ref.SoftReference<>("x"));
        uncopyable("ReferenceQueue", () -> new java.lang.ref.ReferenceQueue<>());
        uncopyable("WeakHashMap", () -> new WeakHashMap<>());
        uncopyable("FileDescriptor", () -> FileDescriptor.out);
        uncopyable("System.out", () -> System.out);
        uncopyable("Socket", () -> new Socket());
        uncopyable("ServerSocket", () -> new ServerSocket());
        uncopyable("direct ByteBuffer", () -> ByteBuffer.allocateDirect(4));
        uncopyable("Deflater", () -> new java.util.zip.Deflater());
        uncopyable("Cleaner", () -> java.lang.ref.Cleaner.create());
        uncopyable("held ReentrantLock", () -> { ReentrantLock l = new ReentrantLock(); l.lock(); return l; });
        uncopyable("write-held ReentrantReadWriteLock", () -> { ReentrantReadWriteLock l = new ReentrantReadWriteLock(); l.writeLock().lock(); return l; });
        uncopyable("read-held ReentrantReadWriteLock", () -> { ReentrantReadWriteLock l = new ReentrantReadWriteLock(); l.readLock().lock(); return l; });
        uncopyable("HttpClient", () -> java.net.http.HttpClient.newHttpClient());
        uncopyable("Process", () -> new ProcessBuilder("true").start());
        uncopyable("FileChannel", () -> java.nio.channels.FileChannel.open(java.nio.file.Paths.get("/tmp")));
        uncopyable("Selector", () -> java.nio.channels.Selector.open());
        uncopyable("ThreadLocal value of a thread: Thread holder", () -> new Object[] {new Thread[] {Thread.currentThread()}});
        uncopyable("Executors.defaultThreadFactory", () -> Executors.defaultThreadFactory());
    }

}
