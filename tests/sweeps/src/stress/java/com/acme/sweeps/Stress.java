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

import com.acme.sweeps.graph.*;
import io.github.sugarcubes.cloner.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.Supplier;

/**
 * Random graphs cloned in every mode, the clone compared with the original object by object.
 * Family 2: any cycles, single-phase objects (records, Copyable, custom copier, lambdas, List.of) reference two-phase
 * objects only. Family 1: single-phase objects reference any earlier object (a cycle with a direct edge between two
 * single-phase objects may be reported by ClonerException). Family 3: records whose constructors read everything
 * reachable from their components; the components are closed subgraphs, not shared with the rest.
 * args: family seeds size [modes]
 */
public final class Stress {

    /**
     * Where the report is printed: the test reads it here, the standard output stays what it is.
     */
    public static java.io.PrintStream report = System.out;

    private Stress() {
    }

    static int nextId;

    static final ObjectCopier<Cs> CS_COPIER = (original, context) -> context.register(new Cs(original.id, context.copy(original.a)));

    static boolean singlePhase(Object o) {
        return o instanceof Record || o instanceof Copyable || o instanceof Cs || o instanceof Supplier
            || (o != null && o.getClass().getName().startsWith("java.util.ImmutableCollections"));
    }

    static Object pick(Random r, List<Object> from) {
        return from.isEmpty() ? null : from.get(r.nextInt(from.size()));
    }

    static Object key(Random r, List<Object> keys) {
        return r.nextInt(3) == 0 || keys.isEmpty() ? (Object) Integer.valueOf(1_000_000 + nextId++) : pick(r, keys);
    }

    /** Creates a subgraph and returns its objects, the first one is the root. */
    static List<Object> build(Random r, int family, int size, int depth) {
        List<Object> mutable = new ArrayList<>();
        List<Object> all = new ArrayList<>();
        List<Object> keys = new ArrayList<>();
        // keys of Set.of() and Map.of(): two-phase objects only, unless family 1
        List<Object> nodeKeys = family == 1 ? keys : new ArrayList<>();
        int mutables = Math.max(2, size / 2);
        for (int k = 0; k < mutables; k++) {
            Object o;
            switch (r.nextInt(8)) {
                case 0: o = new Object[r.nextInt(4)]; break;
                case 1: o = new ArrayList<>(); break;
                case 2: o = new HashMap<>(); break;
                case 3: o = new HashSet<>(); break;
                case 4: o = new Sub(nextId++, pick(r, all)); break;
                default: o = new Node(nextId++); break;
            }
            if (k == 0) {
                o = new Node(nextId++);
            }
            mutable.add(o);
            all.add(o);
            if (o instanceof Node) { keys.add(o); if (nodeKeys != keys) nodeKeys.add(o); }
        }
        for (int k = mutables; k < size; k++) {
            List<Object> targets = family == 1 ? all : mutable;
            Object o;
            switch (r.nextInt(family == 3 && depth < 3 ? 12 : 9)) {
                case 0: o = new Rec(nextId++, pick(r, targets), pick(r, targets), (List<Object>) pickList(r, mutable)); break;
                case 1: o = new Cp(nextId++); break;
                case 2: o = new Val(nextId++, pick(r, targets)); break;
                case 3: o = new Cs(nextId++, pick(r, targets)); break;
                case 4: { Object captured = pick(r, targets); Supplier<Object> s = () -> captured; o = s; break; }
                case 5: o = List.of(pick(r, targets), pick(r, targets)); break;
                case 6: o = Set.of(pick(r, nodeKeys)); break;
                case 7: o = Map.of(pick(r, nodeKeys), pick(r, targets)); break;
                case 8: o = new Rec(nextId++, pick(r, targets), null, null); break;
                default: {
                    // closed subgraphs, referenced by this record only
                    Object a = build(r, family, 2 + r.nextInt(size), depth + 1).get(0);
                    List<Object> list = new ArrayList<>();
                    for (int i = r.nextInt(3); i > 0; i--) list.add(build(r, family, 2 + r.nextInt(size), depth + 1).get(0));
                    o = new Deep(nextId++, a, list);
                    break;
                }
            }
            all.add(o);
            if (o instanceof Val || o instanceof Cp) keys.add(o);
        }
        // wires
        for (Object o : all) {
            if (o instanceof Node) {
                Node n = (Node) o;
                n.a = pick(r, all); n.b = r.nextBoolean() ? pick(r, all) : null;
                if (r.nextBoolean()) { n.arr = new Object[r.nextInt(4)]; for (int i = 0; i < n.arr.length; i++) n.arr[i] = pick(r, all); }
                for (int i = r.nextInt(4); i > 0; i--) n.list.add(pick(r, all));
                n.listSize = n.list.size();
                if (r.nextInt(3) == 0) { n.map = new HashMap<>(); for (int i = r.nextInt(4); i > 0; i--) n.map.put(key(r, keys), pick(r, all)); }
                if (r.nextInt(3) == 0) { n.set = new HashSet<>(); for (int i = r.nextInt(4); i > 0; i--) n.set.add(key(r, keys)); }
                if (r.nextInt(3) == 0) { Object next = pick(r, mutable); n.next = next instanceof Node ? (Node) next : null; }
                if (o instanceof Sub) ((Sub) o).c = pick(r, all);
            }
            else if (o instanceof Object[]) {
                Object[] arr = (Object[]) o; for (int i = 0; i < arr.length; i++) arr[i] = pick(r, all);
            }
            else if (o instanceof ArrayList) {
                for (int i = r.nextInt(5); i > 0; i--) ((List<Object>) o).add(pick(r, all));
            }
            else if (o instanceof HashMap) {
                for (int i = r.nextInt(5); i > 0; i--) ((Map<Object, Object>) o).put(key(r, keys), pick(r, all));
            }
            else if (o instanceof HashSet) {
                for (int i = r.nextInt(5); i > 0; i--) ((Set<Object>) o).add(key(r, keys));
            }
            else if (o instanceof Cp) {
                ((Cp) o).a = pick(r, mutable); ((Cp) o).b = pick(r, mutable);
            }
        }
        // everything is reachable from the root
        Node root = (Node) all.get(0);
        root.list.addAll(all.subList(1, all.size()));
        root.listSize = root.list.size();
        // a chain longer than the limit of nested copy constructors
        if (r.nextInt(4) == 0) {
            Node tail = null;
            for (int i = 0; i < 150; i++) { Node n = new Node(nextId++); n.next = tail; n.a = r.nextInt(10) == 0 ? root : null; tail = n; }
            root.b = tail;
        }
        return all;
    }

    static Object pickList(Random r, List<Object> mutable) {
        for (int i = 0; i < 5; i++) { Object o = pick(r, mutable); if (o instanceof ArrayList) return o; }
        return null;
    }

    static List<Object> children(Object o) {
        List<Object> c = new ArrayList<>();
        if (o instanceof Node) {
            Node n = (Node) o;
            Collections.addAll(c, n.a, n.b, n.arr, n.list, n.map, n.set, n.next, n.tag);
            if (o instanceof Sub) Collections.addAll(c, ((Sub) o).c, ((Sub) o).d, ((Sub) o).subTag);
        }
        else if (o instanceof Object[]) Collections.addAll(c, (Object[]) o);
        else if (o instanceof Collection) c.addAll((Collection<?>) o);
        else if (o instanceof Map) ((Map<?, ?>) o).forEach((k, v) -> { c.add(k); c.add(v); });
        else if (o instanceof Rec) Collections.addAll(c, ((Rec) o).a(), ((Rec) o).b(), ((Rec) o).list());
        else if (o instanceof Deep) Collections.addAll(c, ((Deep) o).a(), ((Deep) o).list());
        else if (o instanceof Cp) Collections.addAll(c, ((Cp) o).a, ((Cp) o).b);
        else if (o instanceof Val) c.add(((Val) o).a);
        else if (o instanceof Cs) c.add(((Cs) o).a);
        else if (o instanceof Supplier) c.add(((Supplier<?>) o).get());
        c.removeIf(Objects::isNull);
        return c;
    }

    /** Tells whether a cycle has an edge between two single-phase objects: such a graph may be refused. */
    static boolean mayBeRefused(Object root) {
        Set<Object> seen = Collections.newSetFromMap(new IdentityHashMap<>());
        ArrayDeque<Object> todo = new ArrayDeque<>();
        todo.add(root);
        while (!todo.isEmpty()) {
            Object o = todo.poll();
            if (!seen.add(o)) continue;
            for (Object child : children(o)) {
                if (singlePhase(o) && singlePhase(child) && reaches(child, o)) return true;
                todo.add(child);
            }
        }
        return false;
    }

    static boolean reaches(Object from, Object to) {
        Set<Object> seen = Collections.newSetFromMap(new IdentityHashMap<>());
        ArrayDeque<Object> todo = new ArrayDeque<>();
        todo.add(from);
        while (!todo.isEmpty()) {
            Object o = todo.poll();
            if (o == to) return true;
            if (seen.add(o)) todo.addAll(children(o));
        }
        return false;
    }

    static Object idOf(Object key) {
        if (key instanceof Node) return ((Node) key).id;
        if (key instanceof Val) return ((Val) key).id;
        if (key instanceof Cp) return ((Cp) key).id;
        return key;
    }

    /** Compares the clone with the original, returns the first difference or null. */
    static String compare(Object original, Object clone) {
        IdentityHashMap<Object, Object> o2c = new IdentityHashMap<>();
        IdentityHashMap<Object, Object> c2o = new IdentityHashMap<>();
        ArrayDeque<Object[]> todo = new ArrayDeque<>();
        todo.add(new Object[] {original, clone, "root"});
        while (!todo.isEmpty()) {
            Object[] pair = todo.poll();
            Object o = pair[0];
            Object c = pair[1];
            String path = (String) pair[2];
            if (o == null || c == null) {
                if (o != c) return path + ": " + o + " -> " + c;
                continue;
            }
            if (o.getClass() != c.getClass()) return path + ": class " + o.getClass().getName() + " -> " + c.getClass().getName();
            if (o instanceof Integer || o instanceof String) {
                if (!o.equals(c)) return path + ": value " + o + " -> " + c;
                continue;
            }
            Object known = o2c.get(o);
            if (known != null) {
                if (known != c) return path + ": two clones of one " + o.getClass().getName();
                continue;
            }
            if (c2o.containsKey(c)) return path + ": one clone of two originals, " + o.getClass().getName();
            boolean shared = (o instanceof Object[] && ((Object[]) o).length == 0)
                || (o.getClass().getName().startsWith("java.util.ImmutableCollections") && ((o instanceof Collection && ((Collection<?>) o).isEmpty())));
            if (o == c && !shared) return path + ": not copied, " + o.getClass().getName();
            o2c.put(o, c);
            c2o.put(c, o);
            if (o instanceof Tag) {
                if (((Tag) o).value != ((Tag) c).value) return path + ": tag value";
            }
            else if (o instanceof Node) {
                Node on = (Node) o;
                Node cn = (Node) c;
                if (on.id != cn.id || on.listSize != cn.listSize) return path + ": id " + on.id + " -> " + cn.id;
                String p = path + "/" + on.id;
                todo.add(new Object[] {on.a, cn.a, p + ".a"});
                todo.add(new Object[] {on.b, cn.b, p + ".b"});
                todo.add(new Object[] {on.arr, cn.arr, p + ".arr"});
                todo.add(new Object[] {on.list, cn.list, p + ".list"});
                todo.add(new Object[] {on.map, cn.map, p + ".map"});
                todo.add(new Object[] {on.set, cn.set, p + ".set"});
                todo.add(new Object[] {on.next, cn.next, p + ".next"});
                todo.add(new Object[] {on.tag, cn.tag, p + ".tag"});
                if (o instanceof Sub) {
                    todo.add(new Object[] {((Sub) o).c, ((Sub) c).c, p + ".c"});
                    todo.add(new Object[] {((Sub) o).d, ((Sub) c).d, p + ".d"});
                    todo.add(new Object[] {((Sub) o).subTag, ((Sub) c).subTag, p + ".subTag"});
                }
            }
            else if (o instanceof Object[]) {
                Object[] oa = (Object[]) o;
                Object[] ca = (Object[]) c;
                if (oa.length != ca.length) return path + ": length " + oa.length + " -> " + ca.length;
                for (int i = 0; i < oa.length; i++) todo.add(new Object[] {oa[i], ca[i], path + "[" + i + "]"});
            }
            else if (o instanceof List) {
                List<?> ol = (List<?>) o;
                List<?> cl = (List<?>) c;
                if (ol.size() != cl.size()) return path + ": size " + ol.size() + " -> " + cl.size();
                for (int i = 0; i < ol.size(); i++) todo.add(new Object[] {ol.get(i), cl.get(i), path + "[" + i + "]"});
            }
            else if (o instanceof Set) {
                Set<?> os = (Set<?>) o;
                Set<?> cs = (Set<?>) c;
                if (os.size() != cs.size()) return path + ": set size " + os.size() + " -> " + cs.size();
                Map<Object, Object> byId = new HashMap<>();
                for (Object e : cs) byId.put(idOf(e), e);
                for (Object e : os) {
                    Object ce = byId.get(idOf(e));
                    if (ce == null) return path + ": no element " + idOf(e);
                    if (!cs.contains(ce)) return path + ": element " + idOf(e) + " is not found by contains()";
                    todo.add(new Object[] {e, ce, path + "{" + idOf(e) + "}"});
                }
            }
            else if (o instanceof Map) {
                Map<?, ?> om = (Map<?, ?>) o;
                Map<?, ?> cm = (Map<?, ?>) c;
                if (om.size() != cm.size()) return path + ": map size " + om.size() + " -> " + cm.size();
                Map<Object, Object> byId = new HashMap<>();
                for (Object e : cm.keySet()) byId.put(idOf(e), e);
                for (Map.Entry<?, ?> e : om.entrySet()) {
                    Object ck = byId.get(idOf(e.getKey()));
                    if (ck == null) return path + ": no key " + idOf(e.getKey());
                    if (!cm.containsKey(ck)) return path + ": key " + idOf(e.getKey()) + " is not found by containsKey()";
                    todo.add(new Object[] {e.getKey(), ck, path + "{key " + idOf(e.getKey()) + "}"});
                    todo.add(new Object[] {e.getValue(), cm.get(ck), path + "{" + idOf(e.getKey()) + "}"});
                }
            }
            else if (o instanceof Rec) {
                Rec or = (Rec) o;
                Rec cr = (Rec) c;
                if (or.id() != cr.id()) return path + ": rec id";
                todo.add(new Object[] {or.a(), cr.a(), path + "/r" + or.id() + ".a"});
                todo.add(new Object[] {or.b(), cr.b(), path + "/r" + or.id() + ".b"});
                todo.add(new Object[] {or.list(), cr.list(), path + "/r" + or.id() + ".list"});
            }
            else if (o instanceof Deep) {
                Deep or = (Deep) o;
                Deep cr = (Deep) c;
                if (or.id() != cr.id()) return path + ": deep id";
                todo.add(new Object[] {or.a(), cr.a(), path + "/d" + or.id() + ".a"});
                if (or.list().size() != cr.list().size()) return path + ": deep list size";
                for (int i = 0; i < or.list().size(); i++) todo.add(new Object[] {or.list().get(i), cr.list().get(i), path + "/d" + or.id() + "[" + i + "]"});
                // the wrappers made by the constructor are not compared
                o2c.put(or.list(), cr.list());
            }
            else if (o instanceof Cp) {
                if (((Cp) o).id != ((Cp) c).id) return path + ": cp id";
                todo.add(new Object[] {((Cp) o).a, ((Cp) c).a, path + "/cp.a"});
                todo.add(new Object[] {((Cp) o).b, ((Cp) c).b, path + "/cp.b"});
            }
            else if (o instanceof Val) {
                if (((Val) o).id != ((Val) c).id) return path + ": val id";
                todo.add(new Object[] {((Val) o).a, ((Val) c).a, path + "/val.a"});
            }
            else if (o instanceof Cs) {
                if (((Cs) o).id != ((Cs) c).id) return path + ": cs id";
                todo.add(new Object[] {((Cs) o).a, ((Cs) c).a, path + "/cs.a"});
            }
            else if (o instanceof Supplier) {
                todo.add(new Object[] {((Supplier<?>) o).get(), ((Supplier<?>) c).get(), path + "/lambda"});
            }
            else {
                return path + ": unknown " + o.getClass();
            }
        }
        return null;
    }

    static Throwable root(Throwable e) {
        while (e.getCause() != null) e = e.getCause();
        return e;
    }

    public static void main(String[] args) throws Exception {
        run(args);
    }

    /**
     * Runs the test.
     *
     * @param args family, seeds, size, modes
     * @return number of the problems
     * @throws Exception if the test itself fails
     */
    public static int run(String... args) throws Exception {
        int family = Integer.parseInt(args[0]);
        int seeds = Integer.parseInt(args[1]);
        int size = Integer.parseInt(args[2]);
        String only = args.length > 3 ? args[3] : "";
        long firstSeed = args.length > 4 ? Long.parseLong(args[4]) : 0;
        ExecutorService one = Executors.newSingleThreadExecutor();
        ExecutorService two = Executors.newFixedThreadPool(2);
        ExecutorService eight = Executors.newFixedThreadPool(8);
        Map<String, Cloner> cloners = new LinkedHashMap<>();
        cloners.put("RECURSIVE", Cloners.builder().mode(CloningMode.RECURSIVE).copier(Cs.class, CS_COPIER).build());
        cloners.put("SEQ-DFS", Cloners.builder().mode(CloningMode.SEQUENTIAL).copier(Cs.class, CS_COPIER).build());
        cloners.put("SEQ-BFS", Cloners.builder().mode(CloningMode.SEQUENTIAL).traversalAlgorithm(TraversalAlgorithm.BREADTH_FIRST).copier(Cs.class, CS_COPIER).build());
        cloners.put("PAR-1", Cloners.builder().executor(one).copier(Cs.class, CS_COPIER).build());
        cloners.put("PAR-2", Cloners.builder().executor(two).copier(Cs.class, CS_COPIER).build());
        cloners.put("PAR-8", Cloners.builder().executor(eight).copier(Cs.class, CS_COPIER).build());
        cloners.put("PAR-FJ", Cloners.builder().mode(CloningMode.PARALLEL).copier(Cs.class, CS_COPIER).build());
        cloners.put("SEQ-NOGEN", Cloners.builder().generatedCopiers(false).copyConstructors(false).copier(Cs.class, CS_COPIER).build());
        Map<String, int[]> stats = new LinkedHashMap<>();
        int shown = 0;
        for (long seed = firstSeed; seed < firstSeed + seeds; seed++) {
            Random r = new Random(seed);
            Check.enabled = false;
            Object original = build(r, family, 2 + r.nextInt(size), 0).get(0);
            Check.enabled = true;
            boolean mayBeRefused = family == 1 && mayBeRefused(original);
            for (int repeat = Integer.getInteger("repeat", 1); repeat > 0; repeat--)
            for (Map.Entry<String, Cloner> entry : cloners.entrySet()) {
                if (!only.isEmpty() && !entry.getKey().matches(only)) continue;
                int[] stat = stats.computeIfAbsent(entry.getKey(), k -> new int[4]);
                String problem;
                ExecutorService watchdog = Executors.newSingleThreadExecutor(runnable -> { Thread t = new Thread(runnable); t.setDaemon(true); return t; });
                Future<Object> future = watchdog.submit(() -> entry.getValue().clone(original));
                watchdog.shutdown();
                try {
                    Object clone = future.get(20, TimeUnit.SECONDS);
                    problem = compare(original, clone);
                    stat[0]++;
                }
                catch (TimeoutException e) {
                    problem = "HANG";
                    future.cancel(true);
                }
                catch (ExecutionException ee) {
                    Throwable e = ee.getCause();
                    String message = String.valueOf(e.getMessage());
                    if (e instanceof StackOverflowError) { stat[2]++; continue; }
                    if (mayBeRefused && e instanceof ClonerException && message.contains("reference cycle")) { stat[1]++; continue; }
                    problem = e + (e.getCause() != null ? " / " + root(e) : "");
                    if (System.getenv("TRACE") != null) e.printStackTrace(System.out);
                }
                if (problem != null) {
                    stat[3]++;
                    if (shown++ < 40) report.println("seed " + seed + " " + entry.getKey() + (mayBeRefused ? " (may be refused)" : "") + ": " + problem);
                }
            }
        }
        stats.forEach((mode, s) -> report.println(mode + ": cloned " + s[0] + ", refused cycles " + s[1] + ", stack overflow " + s[2] + ", PROBLEMS " + s[3]));
        one.shutdownNow();
        two.shutdownNow();
        eight.shutdownNow();
        return stats.values().stream().mapToInt(s -> s[3]).sum();
    }
}
