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

import java.util.*;
import java.util.function.*;
import java.util.stream.*;
import io.github.sugarcubes.cloner.*;

/** Records and other Java 17 types: clone, use the clone and the original alike, compare the reports. */
public final class RecordsSweep {

    /**
     * Where the report is printed: the test reads it here, the standard output stays what it is.
     */
    public static java.io.PrintStream report = System.out;

    private RecordsSweep() {
    }
    static Cloner cloner;
    static int ok, bad, failed;

    interface Make<T> { T make() throws Throwable; }
    interface Use<T> { Object use(T object) throws Throwable; }

    static <T> String run(Use<T> use, T object) {
        try {
            Object r = use.use(object);
            return r instanceof Object[] ? Arrays.deepToString((Object[]) r) : String.valueOf(r);
        }
        catch (Throwable e) {
            return "!" + e;
        }
    }

    static <T> void c(String name, Make<T> make, Use<T> use) {
        T original;
        try {
            original = make.make();
        }
        catch (Throwable e) {
            report.println("SKIP " + name + " | " + e);
            return;
        }
        T clone;
        try {
            clone = cloner.clone(original);
        }
        catch (Throwable e) {
            failed++;
            report.println("CLONEFAIL " + name + " | " + String.valueOf(e).replaceAll("\\s+", " ").substring(0, Math.min(260, String.valueOf(e).length())));
            return;
        }
        String a = run(use, clone);
        String b = run(use, original);
        if (a.equals(b)) {
            ok++;
        }
        else {
            bad++;
            report.println("DIFF " + name + " | original: " + b + " | clone: " + a);
        }
    }

    record Point(int x, int y) { }
    record Line(Point from, Point to, List<String> tags) { }
    record Empty() { }
    record Prims(boolean a, byte b, short c, char d, int e, long f, float g, double h, String s) { }
    record Generic<T>(T value, Optional<T> maybe) { }
    record Arr(int[] data, String... names) { }
    record Validated(String name, int age) {
        Validated {
            Objects.requireNonNull(name);
            if (age < 0) { throw new IllegalArgumentException("age"); }
        }
    }
    record Normalized(String name) {
        Normalized { name = name.trim().toLowerCase(); }
    }
    record Masked(String secret) {
        @Override public String secret() { return "***"; }
        boolean check(String s) { return secret.equals(s); }
    }
    record WithStatic(int v) {
        static final List<String> LOG = new ArrayList<>();
        static int created;
        WithStatic { created++; }
    }
    record Node(String name, List<Node> children) { }
    record Holder(StringBuilder text, Map<String, List<Integer>> index) { }
    record Key(String a, int b) { }
    record IdKey(Object ref) { }
    interface Shape { double area(); }
    record Circle(double r) implements Shape { public double area() { return Math.PI * r * r; } }
    record Wrapper(Shape shape, Supplier<String> label, Runnable action) { }
    enum Big { A0, A1, A2, A3, A4, A5, A6, A7, A8, A9, B0, B1, B2, B3, B4, B5, B6, B7, B8, B9, C0, C1, C2, C3, C4, C5, C6, C7, C8, C9,
        D0, D1, D2, D3, D4, D5, D6, D7, D8, D9, E0, E1, E2, E3, E4, E5, E6, E7, E8, E9, F0, F1, F2, F3, F4, F5, F6, F7, F8, F9,
        G0, G1, G2, G3, G4, G5, G6, G7, G8, G9 }
    sealed interface Expr permits Num, Add { }
    record Num(int v) implements Expr { }
    record Add(Expr l, Expr r) implements Expr { }

    public static void main(String[] args) throws Throwable {
        Toolset toolset = switch (args.length > 0 ? args[0] : "defaults") {
            case "defaults" -> Toolsets.defaults();
            case "conservative" -> Toolsets.conservative();
            case "reflection" -> Toolsets.reflection();
            default -> Toolsets.unsafe();
        };
        String mode = args.length > 1 ? args[1] : "SEQUENTIAL";
        report.println("# java " + System.getProperty("java.version") + " toolset " + toolset + " mode " + mode);
        cloner = Cloners.builder().toolset(toolset).mode(CloningMode.valueOf(mode)).build();

        c("record Point", () -> new Point(1, 2), p -> p + " " + p.hashCode() + p.equals(new Point(1, 2)));
        c("record Line", () -> new Line(new Point(1, 2), new Point(3, 4), new ArrayList<>(List.of("a"))), l -> { l.tags().add("b"); return l.toString(); });
        c("record shared component", () -> { Point p = new Point(1, 2); return new Line(p, p, new ArrayList<>()); }, l -> l.from() == l.to());
        c("record Empty", () -> new Empty(), e -> e + " " + e.equals(new Empty()));
        c("record Prims", () -> new Prims(true, (byte) 1, (short) 2, 'c', 4, 5L, 6.5f, 7.5, null), Object::toString);
        c("record Generic", () -> new Generic<>(new StringBuilder("g"), Optional.of(new StringBuilder("m"))), g -> g.value().append("!") + " " + g.maybe().get().append("?"));
        c("record Arr", () -> new Arr(new int[] {1, 2}, "a", "b"), a -> { a.data()[0] = 9; a.names()[0] = "z"; return Arrays.toString(a.data()) + Arrays.toString(a.names()); });
        c("record Validated", () -> new Validated("n", 3), Object::toString);
        c("record Normalized", () -> new Normalized("  MiXed "), n -> "[" + n.name() + "]");
        c("record Masked", () -> new Masked("pwd"), m -> m.secret() + m.check("pwd") + m.check("***"));
        c("record WithStatic", () -> new WithStatic(1), w -> w.v() + " " + (WithStatic.LOG == WithStatic.LOG));
        c("record tree", () -> new Node("root", new ArrayList<>(List.of(new Node("a", new ArrayList<>()), new Node("b", List.of())))), n -> { n.children().get(0).children().add(new Node("x", List.of())); return n.toString(); });
        c("record cycle through a list", () -> { List<Node> kids = new ArrayList<>(); Node n = new Node("self", kids); kids.add(n); return n; }, n -> n.children().get(0) == n);
        c("record Holder", () -> new Holder(new StringBuilder("t"), new HashMap<>(Map.of("k", new ArrayList<>(List.of(1))))), h -> { h.text().append("u"); h.index().get("k").add(2); return h.toString(); });
        c("records as hash keys", () -> { Map<Key, String> m = new HashMap<>(); m.put(new Key("a", 1), "v"); Set<Key> s = new HashSet<>(Set.of(new Key("b", 2))); return new Object[] {m, s, Set.of(new Key("c", 3)), Map.of(new Key("d", 4), "w")}; },
            a -> ((Map<?, ?>) a[0]).get(new Key("a", 1)) + " " + ((Set<?>) a[1]).contains(new Key("b", 2)) + ((Set<?>) a[2]).contains(new Key("c", 3)) + ((Map<?, ?>) a[3]).get(new Key("d", 4)) + ((Set<?>) a[2]).size());
        c("records with identity components as hash keys", () -> { Object ref = new Object(); IdKey k = new IdKey(ref); Map<IdKey, String> m = new HashMap<>(); m.put(k, "v"); return new Object[] {m, k, Set.of(k), Map.of(k, "w"), new LinkedHashSet<>(List.of(k)), new HashMap<IdKey, String>(m) { }}; },
            a -> ((Map<?, ?>) a[0]).get(a[1]) + " " + ((Set<?>) a[2]).contains(a[1]) + ((Map<?, ?>) a[3]).get(a[1]) + ((Set<?>) a[4]).contains(a[1]) + ((Map<?, ?>) a[5]).get(a[1]));
        c("record with lambda and interface", () -> { StringBuilder b = new StringBuilder("l"); return new Wrapper(new Circle(1), () -> b.append("!").toString(), () -> b.append("r")); }, w -> { w.action().run(); return w.label().get() + w.shape().area(); });
        c("sealed records", () -> new Add(new Num(1), new Add(new Num(2), new Num(3))), Object::toString);
        c("local record", () -> { record Local(List<String> l) { } return new Local(new ArrayList<>(List.of("x"))); }, Object::toString);
        c("record in TreeMap/PriorityQueue", () -> { TreeMap<String, Point> t = new TreeMap<>(Map.of("a", new Point(1, 1))); PriorityQueue<Point> q = new PriorityQueue<>(Comparator.comparingInt(Point::x)); q.add(new Point(2, 2)); q.add(new Point(1, 1)); return new Object[] {t, q}; }, a -> a[0] + " " + ((PriorityQueue<?>) a[1]).poll());
        c("Map.Entry of records", () -> Map.entry(new Key("a", 1), new Point(1, 2)), Object::toString);
        c("EnumSet jumbo", () -> { EnumSet<Big> s = EnumSet.of(Big.A0, Big.G9); return s; }, s -> { s.add(Big.D5); s.remove(Big.A0); return s + " " + s.size() + EnumSet.complementOf(s).size(); });
        c("EnumSet allOf jumbo", () -> EnumSet.allOf(Big.class), s -> { s.remove(Big.B5); return s.size() + " " + s.contains(Big.G9); });
        c("EnumMap of jumbo", () -> { EnumMap<Big, List<String>> m = new EnumMap<>(Big.class); m.put(Big.G9, new ArrayList<>(List.of("x"))); m.put(Big.A0, null); return m; }, m -> { m.get(Big.G9).add("y"); return m + " " + m.containsKey(Big.A0) + m.get(Big.A0) + m.containsValue(null) + m.size(); });
        c("unmodifiableSet(EnumSet)", () -> Collections.unmodifiableSet(EnumSet.of(Big.A1)), s -> s.contains(Big.A1) + " " + s);
        c("HexFormat", () -> HexFormat.ofDelimiter(":").withUpperCase(), h -> h.formatHex(new byte[] {1, (byte) 0xAB}) + h.equals(HexFormat.ofDelimiter(":").withUpperCase()) + Arrays.toString(h.parseHex("01:AB")));
        c("HexFormat.of identity", () -> new Object[] {HexFormat.of()}, a -> a[0] == HexFormat.of());
        c("RandomGenerator", () -> java.util.random.RandomGenerator.of("L64X128MixRandom"), r -> r.nextInt(1) + " ok");
        c("RandomGeneratorFactory seeded", () -> java.util.random.RandomGeneratorFactory.of("Xoshiro256PlusPlus").create(42), r -> r.nextLong() + " " + r.nextInt(100));
        c("Random seeded doubles", () -> new Random(1).doubles(3), s -> s.boxed().collect(Collectors.toList()));
        c("Stream.toList", () -> Stream.of("a", "b").map(StringBuilder::new).toList(), l -> { l.get(0).append("!"); return l.toString(); });
        c("Stream.toList nulls", () -> Stream.of("a", null).toList(), l -> l + " " + l.contains(null) + l.indexOf(null));
        c("Collectors.teeing result", () -> Stream.of(1, 2, 3).collect(Collectors.teeing(Collectors.counting(), Collectors.toList(), (n, l) -> new Object[] {n, l})), a -> a);
        c("text block/String methods", () -> new Object[] {"a".repeat(3), "x\ny".lines().toList()}, a -> a);
        c("InstantSource", () -> java.time.InstantSource.fixed(java.time.Instant.ofEpochSecond(5)), s -> s.instant() + " " + s.millis());
        c("java.lang.constant", () -> new Object[] {java.lang.constant.ClassDesc.of("java.lang.String"), java.lang.constant.MethodTypeDesc.ofDescriptor("(I)V"), String.class.describeConstable().get()}, a -> a[0] + " " + a[1] + a[0].equals(a[2]));
        c("ServiceLoader.Provider stream", () -> ServiceLoader.load(java.nio.charset.spi.CharsetProvider.class).stream().count(), n -> n >= 0);
        report.println("# ok " + ok + ", diff " + bad + ", clone failed " + failed);
    }
}
