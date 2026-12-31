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

import java.io.File;
import java.io.IOException;
import java.lang.reflect.Field;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.TimeUnit;
import java.util.function.IntFunction;
import java.util.stream.Stream;

import javax.tools.ToolProvider;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIf;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;

import io.github.sugarcubes.cloner.fields.FinalFieldWriter;
import io.github.sugarcubes.cloner.fields.UnsafeFieldAdapterImpl;
import io.github.sugarcubes.cloner.platform.JdkPlatform;
import io.github.sugarcubes.cloner.platform.LowLevelAccess;
import io.github.sugarcubes.cloner.spi.FieldAdapter;
import io.github.sugarcubes.cloner.unsafe.SunMiscUnsafeBridge;
import io.github.sugarcubes.cloner.unsafe.UnsafeBridge;
import io.github.sugarcubes.cloner.util.ValueClasses;

/**
 * Value classes (JEP 401): the JVM keeps an {@code Integer} or a {@code LocalDate} right in a field of an object, and
 * {@code Unsafe} reading it as a reference gives {@code null} or crashes the JVM. JDK 28 has them with
 * {@code --enable-preview} only: {@code -PtestJdk=28 -PtestJvmArgs=--enable-preview}.
 */
@EnabledIf("hasValueClasses")
class ValueClassesTest {

    static boolean hasValueClasses() {
        return ValueClasses.isValue(Integer.class);
    }

    /**
     * Small values, which the JVM keeps in the fields.
     */
    static class Order {

        final Integer id;

        final LocalDate date;

        final Short none;

        Long total;

        LocalDate paid;

        Byte nothing;

        final StringBuilder text = new StringBuilder("text");

        Order(int id) {
            this.id = id;
            this.date = LocalDate.of(2026, 1, id);
            this.none = null;
            this.total = id * 1_000_000_000_000L;
            this.paid = date.plusDays(1);
        }

        @Override
        public String toString() {
            return Arrays.asList(id, date, none, total, paid, nothing, text).toString();
        }

    }

    static class Special extends Order {

        final Boolean special = true;

        final Character letter = 'q';

        Special(int id) {
            super(id);
        }

        @Override
        public String toString() {
            return super.toString() + special + letter;
        }

    }

    /**
     * The fields are filled later than the object is created: a cycle.
     */
    static class Node {

        final Integer id;

        final Node next;

        Node previous;

        Node(int id, Node next) {
            this.id = id;
            this.next = next;
            if (next != null) {
                next.previous = this;
            }
        }

        @Override
        public String toString() {
            return id + (next != null ? "," + next : "");
        }

    }

    /**
     * Values in the fields of other types are references.
     */
    static class Untyped {

        final Object date = LocalDate.of(2026, 1, 2);

        Number number = 5L;

        Comparable<?> comparable = 7;

        @Override
        public String toString() {
            return date + " " + number + " " + comparable;
        }

    }

    record Line(Integer count, LocalDate date, StringBuilder text) {

    }

    static class WithOptional {

        final Optional<StringBuilder> value = Optional.of(new StringBuilder("a"));

    }

    private static final List<IntFunction<Object>> GRAPHS = List.of(
        Order::new,
        Special::new,
        id -> new Node(id, new Node(2, new Node(3, null))),
        id -> new Untyped(),
        id -> new Line(id, null, new StringBuilder("line")),
        id -> new Integer[] {id, null},
        id -> new LocalDate[] {LocalDate.of(2026, 1, id), null},
        id -> new Object[] {new Order(id), id, new ArrayList<>(List.of(id, new Special(id)))}
    );

    static Stream<Arguments> cloners() {
        return Arrays.stream(CloningMode.values()).flatMap(mode -> Stream.of(true, false).flatMap(generated ->
            Stream.of(Toolsets.defaults(), Toolsets.conservative())
                .map(toolset -> Arguments.of(mode, generated, toolset))));
    }

    private static Cloner cloner(CloningMode mode, boolean generated, Toolset toolset) {
        return Cloners.builder().mode(mode).generatedCopiers(generated).toolset(toolset).build();
    }

    private static String text(Object graph) {
        return graph instanceof Object[] array ? Arrays.deepToString(array) : graph.toString();
    }

    private static Field field(Class<?> type, String name) throws NoSuchFieldException {
        Field field = type.getDeclaredField(name);
        field.setAccessible(true);
        return field;
    }

    @Test
    void jvmKeepsValuesInTheFields() throws Exception {
        // the check of the test itself: without it the other tests prove nothing
        UnsafeBridge unsafe = JdkPlatform.current().lowLevelAccess().unsafeBridge();

        Assertions.assertTrue(unsafe.supportsFlatFields());
        for (String name : List.of("id", "date", "none", "paid", "nothing")) {
            Assertions.assertNotEquals(UnsafeBridge.NON_FLAT_LAYOUT, unsafe.fieldLayout(field(Order.class, name)), name);
        }
        Assertions.assertEquals(UnsafeBridge.NON_FLAT_LAYOUT, unsafe.fieldLayout(field(Order.class, "text")));
    }

    @ParameterizedTest
    @MethodSource("cloners")
    void fieldsOfValueClassesAreCloned(CloningMode mode, boolean generated, Toolset toolset) {
        Cloner cloner = cloner(mode, generated, toolset);
        for (IntFunction<Object> graph : GRAPHS) {
            Object original = graph.apply(5);

            Object clone = cloner.clone(original);

            Assertions.assertNotSame(original, clone);
            Assertions.assertEquals(text(original), text(clone));
        }
    }

    /**
     * The program of a child JVM without the opened packages of the tests: the cloner has {@code sun.misc.Unsafe}
     * only, as the users do.
     */
    public static final class Main {

        private Main() {
        }

        /**
         * Runs the program.
         *
         * @param args none, or the name of the class of the user, which has a constructor without parameters
         * @throws ReflectiveOperationException if there is no such class
         */
        public static void main(String[] args) throws ReflectiveOperationException {
            if (args.length != 0) {
                Object original = Class.forName(args[0]).getConstructor().newInstance();
                Object money = original.getClass().getMethod("money").invoke(null);
                cloners().map(Arguments::get).forEach(arguments -> checkUser(arguments, original, money));
            }
            for (CloningMode mode : CloningMode.values()) {
                for (boolean generated : new boolean[] {true, false}) {
                    Cloner cloner = cloner(mode, generated, Toolsets.defaults());
                    for (IntFunction<Object> graph : GRAPHS) {
                        Object original = graph.apply(5);
                        String clone = text(cloner.clone(original));
                        if (!clone.equals(text(original))) {
                            throw new IllegalStateException(text(original) + " became " + clone);
                        }
                    }
                }
            }
            System.out.println("cloned by " + JdkPlatform.current().lowLevelAccess().unsafeBridge().getClass());
        }

    }

    private static String runMain(String classPath, String... arguments) throws Exception {
        List<String> command = new ArrayList<>(List.of(new File(System.getProperty("java.home"), "bin/java").getPath(),
            "--enable-preview", "-cp", System.getProperty("java.class.path") + classPath));
        command.addAll(List.of(arguments));
        Process process = new ProcessBuilder(command).redirectErrorStream(true).start();
        String output = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);

        Assertions.assertTrue(process.waitFor(60, TimeUnit.SECONDS), output);
        Assertions.assertEquals(0, process.exitValue(), output);
        return output;
    }

    @Test
    void valueClassesAreClonedWithoutOpenedPackages(@TempDir Path directory) throws Exception {
        compile(directory);

        String output = runMain(File.pathSeparator + directory, Main.class.getName(), "Own");

        Assertions.assertTrue(output.contains("cloned by " + SunMiscUnsafeBridge.class), output);
    }

    /**
     * The program of a child JVM which denies the memory access of {@code Unsafe}, so the default toolset has the
     * reflection only.
     */
    public static final class Denied {

        private Denied() {
        }

        /**
         * Runs the program.
         *
         * @param args none
         * @throws ReflectiveOperationException if the class of the user is absent
         */
        public static void main(String[] args) throws ReflectiveOperationException {
            Object derived = Class.forName("Own").getMethod("derived").invoke(null);
            try {
                Cloners.clone(derived);
            }
            catch (UncopyableObjectException e) {
                System.out.println("refused: " + e.getMessage());
            }
        }

    }

    @Test
    void fieldsOfAbstractValueClassAreRefusedWithoutUnsafe(@TempDir Path directory) throws Exception {
        compile(directory);

        String output = runMain(File.pathSeparator + directory, "--sun-misc-unsafe-memory-access=deny",
            Denied.class.getName());

        Assertions.assertTrue(output.contains("refused: Cannot copy Own$Base in Own$Derived"), output);
        Assertions.assertTrue(output.contains("--add-opens java.base/jdk.internal.misc=ALL-UNNAMED"), output);
    }

    /**
     * Both kinds of {@code Unsafe}: the internal one, which the tests open to the cloner, and {@code sun.misc.Unsafe},
     * which the users have by default.
     */
    static Stream<UnsafeBridge> bridges() {
        return Stream.of(JdkPlatform.current().lowLevelAccess().unsafeBridge(), new SunMiscUnsafeBridge());
    }

    @ParameterizedTest
    @MethodSource("bridges")
    void adaptersOfUnsafeAccessFieldsOfValueClasses(UnsafeBridge unsafe) throws Throwable {
        LowLevelAccess access = JdkPlatform.current().lowLevelAccess();
        Order from = new Order(1);
        Order to = new Order(2);

        for (Field field : Order.class.getDeclaredFields()) {
            FieldAdapter adapter =
                UnsafeFieldAdapterImpl.factory(unsafe, access::valueFieldAdapter).newAdapter(field).orElseThrow();
            field.setAccessible(true);
            Object value = adapter.getObject(from);
            Assertions.assertEquals(field.get(from), value);

            adapter.setObject(to, null);
            Assertions.assertNull(adapter.getObject(to));
            adapter.setObject(to, value);
            Assertions.assertEquals(value, adapter.getObject(to));

            // the way of the generated copiers
            adapter.setObject(to, null);
            ((FinalFieldWriter) adapter).setter(Order.class).invoke(to, value);
            Assertions.assertEquals(value, adapter.getObject(to));
        }
        Assertions.assertEquals(from.toString(), to.toString());
    }

    @ParameterizedTest
    @EnumSource(CloningMode.class)
    void objectOfValueClassIsRefused(CloningMode mode) {
        Cloner cloner = Cloners.builder().mode(mode).build();

        for (Object original : List.of(Optional.of(new StringBuilder("a")), new WithOptional())) {
            UncopyableObjectException e =
                Assertions.assertThrows(UncopyableObjectException.class, () -> cloner.clone(original));

            Assertions.assertEquals(Optional.class, e.getType());
            Assertions.assertTrue(e.getMessage().contains("value class"), e.getMessage());
        }
    }

    @ParameterizedTest
    @EnumSource(CloningMode.class)
    void objectOfValueClassIsSharedIfChosen(CloningMode mode) {
        Cloner cloner = Cloners.builder().mode(mode).typeAction(Optional.class, CopyAction.ORIGINAL).build();
        WithOptional original = new WithOptional();

        WithOptional clone = cloner.clone(original);

        Assertions.assertNotSame(original, clone);
        Assertions.assertSame(original.value.get(), clone.value.get());
    }

    /**
     * The value classes of the user, which the compiler of the tests does not know.
     */
    private static final String SOURCE = """
        public class Own {
            static value record Point(short x, short y) { }
            static value class Money {
                final int amount;
                Money(int amount) { this.amount = amount; }
                public String toString() { return "m" + amount; }
            }
            static value class Nothing { public String toString() { return "nothing"; } }
            static abstract value class Base { final Integer id; Base(int id) { this.id = id; } }
            static class Derived extends Base { Short own = 7; Derived() { super(3); } }
            static abstract value class Many {
                final int i; final long l; final double d; final boolean z; final char c; final byte b; final short s;
                final float f; final Object self; final String none;
                Many(int n, Object self) {
                    i = n; l = n * 10_000_000_000L; d = n + 0.5; z = true; c = 'c'; b = (byte) n; s = (short) (n * 300);
                    f = n + 0.25f; this.self = self; none = null;
                }
                String text() { return i + " " + l + " " + d + " " + z + " " + c + " " + b + " " + s + " " + f + none; }
            }
            static class Filled extends Many {
                Integer own;
                Filled(Object[] cycle) { super(7, cycle); own = 8; cycle[0] = this; }
                public String toString() { return text() + " " + own + " " + (((Object[]) self)[0] == this); }
            }
            final Point point = new Point((short) 1, (short) 2);
            Point none;
            final Money money = new Money(5);
            final Derived derived = new Derived();
            final Object nothing = new Nothing();
            final Filled filled = new Filled(new Object[1]);
            final Object[] cycle = {null};
            final Filled filledLater = new Filled(cycle);
            public String toString() {
                return point + " " + none + " " + money + " " + derived.id + " " + derived.own + " " + nothing
                    + " " + filled + " " + filledLater + " " + (cycle == filledLater.self);
            }
            public static Object money() { return new Money(6); }
            public static Object derived() { return new Derived(); }
        }
        """;

    private static Class<?> compile(Path directory) throws IOException, ClassNotFoundException {
        Path source = Files.writeString(directory.resolve("Own.java"), SOURCE);
        String version = String.valueOf(Runtime.version().feature());
        Assertions.assertEquals(0, ToolProvider.getSystemJavaCompiler().run(null, null, null, "--enable-preview",
            "--release", version, "-proc:none", "-d", directory.toString(), source.toString()));
        return new URLClassLoader(new URL[] {directory.toUri().toURL()}, ValueClassesTest.class.getClassLoader())
            .loadClass("Own");
    }

    /**
     * Clones the object with its value object shared.
     */
    private static void checkUser(Object[] arguments, Object original, Object money) {
        Cloner cloner = Cloners.builder().mode((CloningMode) arguments[0]).generatedCopiers((boolean) arguments[1])
            .toolset((Toolset) arguments[2]).typeAction(money.getClass(), CopyAction.ORIGINAL).build();

        Object clone = cloner.clone(original);

        Assertions.assertNotSame(original, clone);
        Assertions.assertEquals(original.toString(), clone.toString());
    }

    @Test
    void valueClassesOfTheUser(@TempDir Path directory) throws Exception {
        Class<?> type = compile(directory);
        Object original = type.getConstructor().newInstance();
        Object money = type.getMethod("money").invoke(null);

        cloners().map(Arguments::get).forEach(arguments -> {
            Cloner refuses = cloner((CloningMode) arguments[0], (boolean) arguments[1], (Toolset) arguments[2]);
            Assertions.assertThrows(UncopyableObjectException.class, () -> refuses.clone(money));
            Assertions.assertThrows(UncopyableObjectException.class, () -> refuses.clone(original));
            checkUser(arguments, original, money);
        });
    }

}
