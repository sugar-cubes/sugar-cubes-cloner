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

import java.io.Serializable;
import java.lang.reflect.Method;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.*;
import java.util.stream.*;

import io.github.sugarcubes.cloner.*;

/**
 * Differential sweep over collections and maps: the same script of operations runs on the clone and on the original,
 * the logs must be equal. Args: toolset (defaults|conservative|reflection|unsafe), mode (SEQUENTIAL|RECURSIVE|PARALLEL),
 * holder order (cfirst|clast).
 */
public final class CollectionsSweep {

    /**
     * Where the report is printed: the test reads it here, the standard output stays what it is.
     */
    public static java.io.PrintStream report = System.out;

    private CollectionsSweep() {
    }

    static Cloner cloner;
    static boolean collectionFirst = true;
    static int ok, diff, fail;

    // ---------- element kinds
    static final class P implements Comparable<P>, Serializable {
        int id;
        P(int id) { this.id = id; }
        @Override public boolean equals(Object o) { return o instanceof P && ((P) o).id == id; }
        @Override public int hashCode() { return id * 31 + 7; }
        @Override public int compareTo(P o) { return Integer.compare(id, o.id); }
        @Override public String toString() { return "P" + id; }
    }

    static final class N implements Serializable {
        final int id;
        N(int id) { this.id = id; }
        @Override public String toString() { return "N" + id; }
    }

    /** Hashed by state, holds an object hashed by identity. */
    static final class K implements Serializable {
        final N ref;
        K(N ref) { this.ref = ref; }
        @Override public boolean equals(Object o) { return o instanceof K && ((K) o).ref == ref; }
        @Override public int hashCode() { return System.identityHashCode(ref); }
        @Override public String toString() { return "K" + ref; }
    }

    enum E { E0, E1, E2, E3, E4, E5, E6 }

    static final class RenderCmp implements Comparator<Object>, Serializable {
        @Override public int compare(Object a, Object b) { return render(a).compareTo(render(b)); }
    }

    static final Map<String, IntFunction<Object>> KINDS = new LinkedHashMap<>();
    static {
        KINDS.put("S", i -> "s" + i);
        KINDS.put("I", i -> 1000 + i);
        KINDS.put("P", P::new);
        KINDS.put("N", N::new);
        KINDS.put("LN", i -> new ArrayList<>(Arrays.asList(new N(i))));
        KINDS.put("K", i -> new K(new N(i)));
        KINDS.put("E", i -> E.values()[i]);
    }

    static String render(Object o) {
        if (o instanceof Object[]) {
            return Arrays.deepToString((Object[]) o);
        }
        if (o instanceof Map.Entry) {
            Map.Entry<?, ?> e = (Map.Entry<?, ?>) o;
            return render(e.getKey()) + "=" + render(e.getValue());
        }
        return String.valueOf(o);
    }

    static String renderAll(Iterable<?> c, boolean ordered) {
        List<String> list = new ArrayList<>();
        for (Object o : c) {
            list.add(render(o));
        }
        if (!ordered) {
            Collections.sort(list);
        }
        return list.toString();
    }

    // ---------- log
    interface Op { Object run() throws Throwable; }

    static final class Log {
        final List<String> lines = new ArrayList<>();
        void op(String name, Op op) {
            String result;
            try {
                Object r = op.run();
                result = render(r);
            }
            catch (Throwable e) {
                result = "!" + e.getClass().getName();
            }
            lines.add(name + " -> " + result);
        }
    }

    // ---------- scripts
    @SuppressWarnings({"unchecked", "rawtypes"})
    static void collectionScript(Log log, Collection c, Object[] e, boolean ordered) {
        log.op("size", c::size);
        log.op("render", () -> renderAll(c, ordered));
        for (int i = 0; i < e.length; i++) {
            Object x = e[i];
            log.op("contains e" + i, () -> c.contains(x));
        }
        log.op("contains null", () -> c.contains(null));
        log.op("containsAll", () -> c.containsAll(Arrays.asList(e[1], e[2])));
        log.op("equals copy", () -> c.equals(c instanceof Set ? new HashSet<>(c) : new ArrayList<>(c)));
        log.op("toArray", () -> c.toArray().length);
        log.op("stream count", () -> c.stream().count());
        log.op("stream render", () -> renderAll((List) c.stream().collect(Collectors.toList()), ordered));
        log.op("remove e0", () -> c.remove(e[0]));
        log.op("remove e5", () -> c.remove(e[5]));
        log.op("add e4", () -> c.add(e[4]));
        log.op("add e1", () -> c.add(e[1]));
        log.op("render 2", () -> renderAll(c, ordered));
        log.op("iterator remove e2", () -> {
            for (Iterator it = c.iterator(); it.hasNext(); ) {
                if (it.next() == e[2]) {
                    it.remove();
                    return true;
                }
            }
            return false;
        });
        log.op("render 3", () -> renderAll(c, ordered));
        if (c instanceof List) {
            List l = (List) c;
            log.op("get 0", () -> l.get(0));
            log.op("indexOf e3", () -> l.indexOf(e[3]));
            log.op("indexOf null", () -> l.indexOf(null));
            log.op("lastIndexOf e1", () -> l.lastIndexOf(e[1]));
            log.op("set 0 e5", () -> l.set(0, e[5]));
            log.op("add 0 e0", () -> { l.add(0, e[0]); return null; });
            log.op("subList render", () -> renderAll(l.subList(1, l.size()), true));
            log.op("subList clear", () -> { l.subList(0, 1).clear(); return l.size(); });
            log.op("listIterator", () -> {
                ListIterator it = l.listIterator(l.size());
                Object p = it.previous();
                it.set(e[2]);
                it.add(e[0]);
                return p;
            });
            log.op("sort", () -> { l.sort(new RenderCmp()); return renderAll(l, true); });
            log.op("replaceAll", () -> { l.replaceAll(x -> x == e[0] ? e[3] : x); return renderAll(l, true); });
            log.op("hash-free equals", () -> l.equals(new ArrayList<>(l)));
        }
        if (c instanceof Deque) {
            Deque d = (Deque) c;
            log.op("addFirst e0", () -> { d.addFirst(e[0]); return null; });
            log.op("addLast e2", () -> { d.addLast(e[2]); return null; });
            log.op("peekFirst", d::peekFirst);
            log.op("peekLast", d::peekLast);
            log.op("descending", () -> { List r = new ArrayList(); d.descendingIterator().forEachRemaining(r::add); return renderAll(r, true); });
            log.op("removeLastOccurrence e2", () -> d.removeLastOccurrence(e[2]));
            log.op("pollLast", d::pollLast);
            log.op("pop", d::pop);
        }
        if (c instanceof Queue) {
            Queue q = (Queue) c;
            log.op("offer e5", () -> q.offer(e[5]));
            log.op("peek", () -> ordered ? q.peek() : (q.peek() != null));
            log.op("poll", () -> ordered ? q.poll() : (q.poll() != null));
            log.op("size q", q::size);
        }
        if (c instanceof BlockingQueue) {
            BlockingQueue q = (BlockingQueue) c;
            log.op("remainingCapacity", q::remainingCapacity);
            log.op("offer timed", () -> q.offer(e[0], 1, TimeUnit.MILLISECONDS));
            log.op("poll timed", () -> q.poll(1, TimeUnit.MILLISECONDS) != null);
            log.op("drainTo", () -> { List r = new ArrayList(); q.drainTo(r); return r.size(); });
            log.op("put", () -> { q.offer(e[1]); q.offer(e[3]); return renderAll(q, ordered); });
        }
        if (c instanceof SortedSet) {
            SortedSet s = (SortedSet) c;
            log.op("first", s::first);
            log.op("last", s::last);
            log.op("headSet e3", () -> renderAll(s.headSet(e[3]), true));
            log.op("tailSet e3", () -> renderAll(s.tailSet(e[3]), true));
            log.op("comparator null", () -> s.comparator() == null);
        }
        if (c instanceof NavigableSet) {
            NavigableSet s = (NavigableSet) c;
            log.op("floor e2", () -> s.floor(e[2]));
            log.op("higher e2", () -> s.higher(e[2]));
            log.op("descendingSet", () -> renderAll(s.descendingSet(), true));
            log.op("subSet add", () -> s.headSet(e[5], true).add(e[2]));
            log.op("pollFirst", s::pollFirst);
            log.op("pollLast", s::pollLast);
            log.op("render nav", () -> renderAll(s, true));
        }
        log.op("removeIf", () -> c.removeIf(x -> x == e[1]));
        log.op("retainAll", () -> c.retainAll(Arrays.asList(e[3], e[4], e[5])));
        log.op("removeAll", () -> c.removeAll(Arrays.asList(e[4])));
        log.op("render 4", () -> renderAll(c, ordered));
        log.op("addAll", () -> c.addAll(Arrays.asList(e[0], e[1], e[2], e[3], e[4], e[5])));
        log.op("render 5", () -> renderAll(c, ordered));
        log.op("size 5", c::size);
        for (int i = 0; i < e.length; i++) {
            Object x = e[i];
            log.op("contains2 e" + i, () -> c.contains(x));
            log.op("remove2 e" + i, () -> c.remove(x));
        }
        log.op("clear", () -> { c.clear(); return c.isEmpty(); });
        log.op("add after clear", () -> c.add(e[0]));
        log.op("render 6", () -> renderAll(c, ordered));
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    static void mapScript(Log log, Map m, Object[] k, Object[] v, boolean ordered) {
        log.op("size", m::size);
        log.op("render", () -> renderAll(m.entrySet(), ordered));
        for (int i = 0; i < k.length; i++) {
            Object x = k[i];
            log.op("get k" + i, () -> m.get(x));
            log.op("containsKey k" + i, () -> m.containsKey(x));
            log.op("keySet contains k" + i, () -> m.keySet().contains(x));
        }
        log.op("get null", () -> m.get(null));
        log.op("containsKey null", () -> m.containsKey(null));
        log.op("containsValue v1", () -> m.containsValue(v[1]));
        log.op("containsValue v5", () -> m.containsValue(v[5]));
        log.op("values contains v2", () -> m.values().contains(v[2]));
        log.op("entrySet contains", () -> m.entrySet().contains(new AbstractMap.SimpleEntry(k[1], v[1])));
        log.op("equals copy", () -> m.equals(new HashMap(m)));
        log.op("keys render", () -> renderAll(m.keySet(), ordered));
        log.op("values render", () -> renderAll(m.values(), ordered));
        log.op("put k4", () -> m.put(k[4], v[4]));
        log.op("put k1", () -> m.put(k[1], v[5]));
        log.op("remove k0", () -> m.remove(k[0]));
        log.op("remove k5", () -> m.remove(k[5]));
        log.op("getOrDefault k0", () -> m.getOrDefault(k[0], "dflt"));
        log.op("putIfAbsent k2", () -> m.putIfAbsent(k[2], v[0]));
        log.op("putIfAbsent k0", () -> m.putIfAbsent(k[0], v[0]));
        log.op("computeIfAbsent k5", () -> m.computeIfAbsent(k[5], x -> v[5]));
        log.op("computeIfPresent k5", () -> m.computeIfPresent(k[5], (x, y) -> null));
        log.op("merge k1", () -> m.merge(k[1], v[1], (a, b) -> v[2]));
        log.op("replace k3", () -> m.replace(k[3], v[0]));
        log.op("remove k,v", () -> m.remove(k[3], v[0]));
        log.op("render 2", () -> renderAll(m.entrySet(), ordered));
        log.op("keySet remove k2", () -> m.keySet().remove(k[2]));
        log.op("values remove", () -> m.values().remove(v[4]));
        log.op("entry setValue", () -> {
            for (Object o : m.entrySet()) {
                Map.Entry en = (Map.Entry) o;
                if (en.getKey() == k[1]) {
                    return en.setValue(v[3]);
                }
            }
            return "none";
        });
        log.op("render 3", () -> renderAll(m.entrySet(), ordered));
        log.op("putAll", () -> { Map x = new LinkedHashMap(); for (int i = 0; i < k.length; i++) { x.put(k[i], v[i]); } m.putAll(x); return m.size(); });
        if (m instanceof SortedMap) {
            SortedMap s = (SortedMap) m;
            log.op("firstKey", s::firstKey);
            log.op("lastKey", s::lastKey);
            log.op("headMap k3", () -> renderAll(s.headMap(k[3]).entrySet(), true));
            log.op("tailMap k3", () -> renderAll(s.tailMap(k[3]).entrySet(), true));
            log.op("comparator null", () -> s.comparator() == null);
        }
        if (m instanceof NavigableMap) {
            NavigableMap s = (NavigableMap) m;
            log.op("floorKey k2", () -> s.floorKey(k[2]));
            log.op("higherEntry k2", () -> s.higherEntry(k[2]));
            log.op("descendingMap", () -> renderAll(s.descendingMap().entrySet(), true));
            log.op("headMap put", () -> s.headMap(k[5], true).put(k[2], v[2]));
            log.op("pollFirstEntry", s::pollFirstEntry);
            log.op("pollLastEntry", s::pollLastEntry);
            log.op("navigableKeySet", () -> renderAll(s.navigableKeySet(), true));
        }
        log.op("iterator remove k3", () -> {
            for (Iterator it = m.entrySet().iterator(); it.hasNext(); ) {
                if (((Map.Entry) it.next()).getKey() == k[3]) {
                    it.remove();
                    return true;
                }
            }
            return false;
        });
        log.op("render 4", () -> renderAll(m.entrySet(), ordered));
        for (int i = 0; i < k.length; i++) {
            Object x = k[i];
            log.op("get2 k" + i, () -> m.get(x));
            log.op("remove2 k" + i, () -> m.remove(x));
        }
        log.op("size 4", m::size);
        log.op("clear", () -> { m.clear(); return m.isEmpty(); });
        log.op("put after clear", () -> m.put(k[0], v[0]));
        log.op("get after clear", () -> m.get(k[0]));
        log.op("render 5", () -> renderAll(m.entrySet(), ordered));
    }

    // ---------- cases
    static void compare(String name, List<String> original, List<String> clone) {
        if (original.equals(clone)) {
            ok++;
            return;
        }
        diff++;
        for (int i = 0; i < Math.max(original.size(), clone.size()); i++) {
            String a = i < original.size() ? original.get(i) : "<none>";
            String b = i < clone.size() ? clone.get(i) : "<none>";
            if (!a.equals(b)) {
                report.println("DIFF " + name + " | original: " + a + " | clone: " + b);
                return;
            }
        }
    }

    static String shortMessage(Throwable e) {
        String m = String.valueOf(e.getMessage());
        m = m.replaceAll("\\s+", " ");
        Throwable c = e.getCause();
        return e.getClass().getSimpleName() + ": " + (m.length() > 150 ? m.substring(0, 150) + "..." : m)
            + (c != null ? " <- " + c.getClass().getSimpleName() : "");
    }

    static Object[] holder(Object c, Object[] e, Object[] v) {
        return collectionFirst ? new Object[] {c, e, v} : new Object[] {e, v, c};
    }

    static Object[] cloneHolder(String name, Object[] holder) {
        try {
            return cloner.clone(holder);
        }
        catch (Throwable t) {
            fail++;
            report.println("CLONEFAIL " + name + " | " + shortMessage(t));
            return null;
        }
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    static void coll(String name, String kinds, boolean ordered, Function<List<Object>, Collection<?>> factory) {
        for (String kind : kinds.split(",")) {
            String full = name + "<" + kind + ">";
            Object[] e = new Object[6];
            for (int i = 0; i < 6; i++) {
                e[i] = KINDS.get(kind).apply(i);
            }
            Collection c;
            try {
                c = factory.apply(new ArrayList<>(Arrays.asList(e[0], e[1], e[2], e[3])));
            }
            catch (Throwable t) {
                report.println("SKIP " + full + " | " + shortMessage(t));
                continue;
            }
            String before = renderAll(c, ordered);
            Object[] h = holder(c, e, null);
            Object[] hc = cloneHolder(full, h);
            if (hc == null) {
                continue;
            }
            int ci = collectionFirst ? 0 : 2;
            int ei = collectionFirst ? 1 : 0;
            try {
                Log cloneLog = new Log();
                collectionScript(cloneLog, (Collection) hc[ci], (Object[]) hc[ei], ordered);
                String after = renderAll(c, ordered);
                if (!before.equals(after)) {
                    diff++;
                    report.println("DIFF " + full + " | the original changed with the clone: " + before + " -> " + after);
                    continue;
                }
                Log originalLog = new Log();
                collectionScript(originalLog, c, e, ordered);
                compare(full, originalLog.lines, cloneLog.lines);
            }
            catch (Throwable t) {
                diff++;
                report.println("DIFF " + full + " | script failed: " + shortMessage(t));
            }
        }
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    static void map(String name, String kinds, boolean ordered, Function<Map<Object, Object>, Map<?, ?>> factory) {
        for (String kind : kinds.split(",")) {
            String full = name + "<" + kind + ">";
            Object[] k = new Object[6];
            Object[] v = new Object[6];
            for (int i = 0; i < 6; i++) {
                k[i] = KINDS.get(kind).apply(i);
                v[i] = new P(100 + i);
            }
            Map source = new LinkedHashMap();
            for (int i = 0; i < 4; i++) {
                source.put(k[i], v[i]);
            }
            Map m;
            try {
                m = factory.apply(source);
            }
            catch (Throwable t) {
                report.println("SKIP " + full + " | " + shortMessage(t));
                continue;
            }
            String before = renderAll(m.entrySet(), ordered);
            Object[] h = holder(m, k, v);
            Object[] hc = cloneHolder(full, h);
            if (hc == null) {
                continue;
            }
            int ci = collectionFirst ? 0 : 2;
            int ei = collectionFirst ? 1 : 0;
            try {
                Log cloneLog = new Log();
                mapScript(cloneLog, (Map) hc[ci], (Object[]) hc[ei], (Object[]) hc[ei + 1], ordered);
                String after = renderAll(m.entrySet(), ordered);
                if (!before.equals(after)) {
                    diff++;
                    report.println("DIFF " + full + " | the original changed with the clone: " + before + " -> " + after);
                    continue;
                }
                Log originalLog = new Log();
                mapScript(originalLog, m, k, v, ordered);
                compare(full, originalLog.lines, cloneLog.lines);
            }
            catch (Throwable t) {
                diff++;
                report.println("DIFF " + full + " | script failed: " + shortMessage(t));
            }
        }
    }

    // ---------- user subclasses
    static class MyArrayList<T> extends ArrayList<T> { String tag = "t"; }
    static class MyLinkedList<T> extends LinkedList<T> { String tag = "t"; }
    static class MyHashSet<T> extends HashSet<T> { String tag = "t"; }
    static class MyLinkedHashSet<T> extends LinkedHashSet<T> { String tag = "t"; }
    static class MyTreeSet<T> extends TreeSet<T> { MyTreeSet(Comparator<? super T> c) { super(c); } }
    static class MyArrayDeque<T> extends ArrayDeque<T> { String tag = "t"; }
    static class MyVector<T> extends Vector<T> { String tag = "t"; }
    static class MyPriorityQueue<T> extends PriorityQueue<T> { MyPriorityQueue(Comparator<? super T> c) { super(c); } }
    static class MyCowList<T> extends CopyOnWriteArrayList<T> { String tag = "t"; }
    static class MyHashMap<A, B> extends HashMap<A, B> { String tag = "t"; }
    static class MyLinkedHashMap<A, B> extends LinkedHashMap<A, B> { String tag = "t"; }
    static class Lru<A, B> extends LinkedHashMap<A, B> {
        Lru() { super(16, 0.75f, true); }
        @Override protected boolean removeEldestEntry(Map.Entry<A, B> eldest) { return size() > 5; }
    }
    static class MyTreeMap<A, B> extends TreeMap<A, B> { MyTreeMap(Comparator<? super A> c) { super(c); } }
    static class MyHashtable<A, B> extends Hashtable<A, B> { String tag = "t"; }
    static class MyChm<A, B> extends ConcurrentHashMap<A, B> { String tag = "t"; }
    static class MyIdentityHashMap<A, B> extends IdentityHashMap<A, B> { String tag = "t"; }
    static class MyWeakHashMap<A, B> extends WeakHashMap<A, B> { String tag = "t"; }
    static class MySkipListMap<A, B> extends ConcurrentSkipListMap<A, B> { MySkipListMap(Comparator<? super A> c) { super(c); } }
    static class MyAbstractList<T> extends AbstractList<T> {
        final ArrayList<T> data = new ArrayList<>();
        @Override public T get(int index) { return data.get(index); }
        @Override public int size() { return data.size(); }
        @Override public T set(int index, T element) { return data.set(index, element); }
        @Override public void add(int index, T element) { data.add(index, element); modCount++; }
        @Override public T remove(int index) { modCount++; return data.remove(index); }
    }
    static class MyAbstractMap<A, B> extends AbstractMap<A, B> {
        final HashMap<A, B> data = new HashMap<>();
        @Override public Set<Entry<A, B>> entrySet() { return data.entrySet(); }
        @Override public B put(A key, B value) { return data.put(key, value); }
    }

    static <T> T fill(T c, Collection<?> source) {
        @SuppressWarnings("unchecked")
        Collection<Object> target = (Collection<Object>) c;
        target.addAll(source);
        return c;
    }

    static <T> T fillMap(T m, Map<?, ?> source) {
        @SuppressWarnings("unchecked")
        Map<Object, Object> target = (Map<Object, Object>) m;
        target.putAll(source);
        return m;
    }

    static Object call(Object target, Class<?> owner, String method) {
        try {
            Method m = owner.getMethod(method);
            return m.invoke(target);
        }
        catch (ReflectiveOperationException e) {
            throw new UnsupportedOperationException(method + " is absent");
        }
    }

    static Object callStatic(Class<?> owner, String method, Class<?> type, Object arg) {
        try {
            return owner.getMethod(method, type).invoke(null, arg);
        }
        catch (ReflectiveOperationException e) {
            throw new UnsupportedOperationException(method + " is absent");
        }
    }

    static final String ALL = "S,I,P,N,LN,K,E";
    static final String CMP = "S,I,P,E";

    @SuppressWarnings({"unchecked", "rawtypes"})
    public static void main(String[] args) throws Exception {
        String toolsetName = args.length > 0 ? args[0] : "defaults";
        String mode = args.length > 1 ? args[1] : "SEQUENTIAL";
        collectionFirst = args.length <= 2 || args[2].equals("cfirst");
        ok = 0;
        diff = 0;
        fail = 0;
        Toolset toolset;
        switch (toolsetName) {
            case "defaults": toolset = Toolsets.defaults(); break;
            case "conservative": toolset = Toolsets.conservative(); break;
            case "reflection": toolset = Toolsets.reflection(); break;
            case "unsafe": toolset = Toolsets.unsafe(); break;
            default: throw new IllegalArgumentException(toolsetName);
        }
        report.println("# java " + System.getProperty("java.version") + " toolset " + toolset + " mode " + mode
            + " " + (collectionFirst ? "cfirst" : "clast"));
        ReflectionClonerBuilder builder = Cloners.builder().toolset(toolset).mode(CloningMode.valueOf(mode));
        cloner = builder.build();
        Comparator cmp = new RenderCmp();

        // ---- lists, queues
        coll("ArrayList", ALL, true, ArrayList::new);
        coll("LinkedList", ALL, true, LinkedList::new);
        coll("ArrayDeque", ALL, true, ArrayDeque::new);
        coll("Vector", ALL, true, Vector::new);
        coll("Stack", ALL, true, s -> fill(new Stack<>(), s));
        coll("CopyOnWriteArrayList", ALL, true, CopyOnWriteArrayList::new);
        coll("CopyOnWriteArraySet", ALL, true, CopyOnWriteArraySet::new);
        coll("ConcurrentLinkedQueue", ALL, true, ConcurrentLinkedQueue::new);
        coll("ConcurrentLinkedDeque", ALL, true, ConcurrentLinkedDeque::new);
        coll("LinkedBlockingQueue", ALL, true, LinkedBlockingQueue::new);
        coll("LinkedBlockingQueue(10)", ALL, true, s -> fill(new LinkedBlockingQueue<>(10), s));
        coll("LinkedBlockingDeque", ALL, true, LinkedBlockingDeque::new);
        coll("ArrayBlockingQueue", ALL, true, s -> fill(new ArrayBlockingQueue<>(10), s));
        coll("ArrayBlockingQueue wrapped", ALL, true, s -> {
            ArrayBlockingQueue q = new ArrayBlockingQueue<>(5);
            q.add("x"); q.add("y"); q.add("z"); q.poll(); q.poll(); q.poll();
            return fill(q, s);
        });
        coll("ArrayBlockingQueue iterated", ALL, true, s -> {
            ArrayBlockingQueue q = fill(new ArrayBlockingQueue<>(10), s);
            Iterator it = q.iterator();
            it.next();
            return q;
        });
        coll("LinkedTransferQueue", ALL, true, LinkedTransferQueue::new);
        coll("PriorityQueue", CMP, false, PriorityQueue::new);
        coll("PriorityQueue cmp", ALL, false, s -> fill(new PriorityQueue<>(cmp), s));
        coll("PriorityBlockingQueue", CMP, false, PriorityBlockingQueue::new);
        coll("PriorityBlockingQueue cmp", ALL, false, s -> fill(new PriorityBlockingQueue<>(11, cmp), s));
        coll("ArrayDeque wrapped", ALL, true, s -> {
            ArrayDeque d = new ArrayDeque<>(4);
            for (int i = 0; i < 3; i++) { d.addLast("x"); }
            for (int i = 0; i < 3; i++) { d.pollFirst(); }
            List<Object> l = new ArrayList<>(s);
            d.addFirst(l.get(0));
            d.addAll(l.subList(1, l.size()));
            return d;
        });

        // ---- sets
        coll("HashSet", ALL, false, HashSet::new);
        coll("LinkedHashSet", ALL, true, LinkedHashSet::new);
        coll("TreeSet", CMP, true, TreeSet::new);
        coll("TreeSet cmp", ALL, true, s -> fill(new TreeSet<>(cmp), s));
        coll("TreeSet reverseOrder", CMP, true, s -> fill(new TreeSet<>(Collections.reverseOrder()), s));
        coll("TreeSet reverseOrder(cmp)", ALL, true, s -> fill(new TreeSet<>(Collections.reverseOrder(cmp)), s));
        coll("TreeSet cmp.reversed", ALL, true, s -> fill(new TreeSet<>(cmp.reversed()), s));
        coll("TreeSet naturalOrder", CMP, true, s -> fill(new TreeSet<>((Comparator) Comparator.naturalOrder()), s));
        coll("TreeSet comparing", ALL, true, s -> fill(new TreeSet<>(Comparator.comparing(CollectionsSweep::render)), s));
        coll("TreeSet nullsFirst", ALL, true, s -> fill(new TreeSet<>(Comparator.nullsFirst(cmp)), s));
        coll("TreeSet.descendingSet", ALL, true, s -> fill(new TreeSet<>(cmp), s).descendingSet());
        coll("TreeSet.headSet", ALL, true, s -> fill(new TreeSet<>(cmp), s).headSet(new ArrayList<>(s).get(3), true));
        coll("TreeSet.subSet", ALL, true, s -> fill(new TreeSet<>(cmp), s).subSet(new ArrayList<>(s).get(0), true, new ArrayList<>(s).get(3), true));
        coll("ConcurrentSkipListSet", CMP, true, ConcurrentSkipListSet::new);
        coll("ConcurrentSkipListSet cmp", ALL, true, s -> fill(new ConcurrentSkipListSet<>(cmp), s));
        coll("ConcurrentSkipListSet.descendingSet", ALL, true, s -> fill(new ConcurrentSkipListSet<>(cmp), s).descendingSet());
        coll("ConcurrentHashMap.newKeySet", ALL, false, s -> fill(ConcurrentHashMap.newKeySet(), s));
        coll("newSetFromMap(HashMap)", ALL, false, s -> fill(Collections.newSetFromMap(new HashMap<>()), s));
        coll("newSetFromMap(IdentityHashMap)", ALL, false, s -> fill(Collections.newSetFromMap(new IdentityHashMap<>()), s));
        coll("newSetFromMap(ConcurrentHashMap)", ALL, false, s -> fill(Collections.newSetFromMap(new ConcurrentHashMap<>()), s));
        coll("newSetFromMap(WeakHashMap)", ALL, false, s -> fill(Collections.newSetFromMap(new WeakHashMap<>()), s));
        coll("newSetFromMap(TreeMap)", ALL, true, s -> fill(Collections.newSetFromMap(new TreeMap<>(cmp)), s));
        coll("EnumSet", "E", true, s -> EnumSet.copyOf((Collection) s));
        coll("EnumSet.complementOf", "E", true, s -> EnumSet.complementOf(EnumSet.of(E.E4, E.E5, E.E6)));

        // ---- wrappers
        coll("synchronizedList(ArrayList)", ALL, true, s -> Collections.synchronizedList(new ArrayList<>(s)));
        coll("synchronizedList(LinkedList)", ALL, true, s -> Collections.synchronizedList(new LinkedList<>(s)));
        coll("synchronizedCollection", ALL, true, s -> Collections.synchronizedCollection(new ArrayList<>(s)));
        coll("synchronizedSet(HashSet)", ALL, false, s -> Collections.synchronizedSet(new HashSet<>(s)));
        coll("synchronizedSortedSet", ALL, true, s -> Collections.synchronizedSortedSet(fill(new TreeSet<>(cmp), s)));
        coll("synchronizedNavigableSet", ALL, true, s -> Collections.synchronizedNavigableSet(fill(new TreeSet<>(cmp), s)));
        coll("unmodifiableList", ALL, true, s -> Collections.unmodifiableList(new ArrayList<>(s)));
        coll("unmodifiableList(LinkedList)", ALL, true, s -> Collections.unmodifiableList(new LinkedList<>(s)));
        coll("unmodifiableCollection", ALL, true, s -> Collections.unmodifiableCollection(new ArrayList<>(s)));
        coll("unmodifiableSet", ALL, false, s -> Collections.unmodifiableSet(new HashSet<>(s)));
        coll("unmodifiableSortedSet", ALL, true, s -> Collections.unmodifiableSortedSet(fill(new TreeSet<>(cmp), s)));
        coll("unmodifiableNavigableSet", ALL, true, s -> Collections.unmodifiableNavigableSet(fill(new TreeSet<>(cmp), s)));
        coll("checkedList", ALL, true, s -> Collections.checkedList(new ArrayList<>(s), Object.class));
        coll("checkedSet", ALL, false, s -> Collections.checkedSet(new HashSet<>(s), Object.class));
        coll("checkedQueue", ALL, true, s -> Collections.checkedQueue(new ArrayDeque<>(s), Object.class));
        coll("checkedNavigableSet", ALL, true, s -> Collections.checkedNavigableSet(fill(new TreeSet<>(cmp), s), Object.class));
        coll("asLifoQueue", ALL, true, s -> Collections.asLifoQueue(new ArrayDeque<>(s)));
        coll("Arrays.asList", ALL, true, s -> Arrays.asList(s.toArray()));
        coll("singletonList", ALL, true, s -> Collections.singletonList(s.get(1)));
        coll("singleton", ALL, true, s -> Collections.singleton(s.get(1)));
        coll("nCopies", ALL, true, s -> Collections.nCopies(3, s.get(1)));
        coll("emptyList", "S", true, s -> Collections.emptyList());
        coll("emptySet", "S", true, s -> Collections.emptySet());
        coll("emptySortedSet", "S", true, s -> Collections.emptySortedSet());

        // ---- views
        coll("ArrayList.subList", ALL, true, s -> new ArrayList<>(s).subList(1, 4));
        coll("ArrayList.subList.subList", ALL, true, s -> new ArrayList<>(s).subList(0, 4).subList(1, 4));
        coll("LinkedList.subList", ALL, true, s -> new LinkedList<>(s).subList(1, 4));
        coll("Vector.subList", ALL, true, s -> new Vector<>(s).subList(1, 4));
        coll("Arrays.asList.subList", ALL, true, s -> Arrays.asList(s.toArray()).subList(1, 4));
        coll("CopyOnWriteArrayList.subList", ALL, true, s -> new CopyOnWriteArrayList<>(s).subList(1, 4));
        coll("HashMap.keySet", ALL, false, s -> { Map m = new HashMap(); s.forEach(x -> m.put(x, "v")); return m.keySet(); });
        coll("HashMap.values", ALL, false, s -> { Map m = new HashMap(); s.forEach(x -> m.put(render(x), x)); return m.values(); });
        coll("LinkedHashMap.keySet", ALL, true, s -> { Map m = new LinkedHashMap(); s.forEach(x -> m.put(x, "v")); return m.keySet(); });
        coll("LinkedHashMap.values", ALL, true, s -> { Map m = new LinkedHashMap(); s.forEach(x -> m.put(render(x), x)); return m.values(); });
        coll("TreeMap.keySet", ALL, true, s -> { Map m = new TreeMap(cmp); s.forEach(x -> m.put(x, "v")); return m.keySet(); });
        coll("TreeMap.navigableKeySet", ALL, true, s -> { TreeMap m = new TreeMap(cmp); s.forEach(x -> m.put(x, "v")); return m.navigableKeySet(); });
        coll("TreeMap.descendingKeySet", ALL, true, s -> { TreeMap m = new TreeMap(cmp); s.forEach(x -> m.put(x, "v")); return m.descendingKeySet(); });
        coll("TreeMap.values", ALL, true, s -> { Map m = new TreeMap(); s.forEach(x -> m.put(render(x), x)); return m.values(); });
        coll("ConcurrentHashMap.keySet", ALL, false, s -> { Map m = new ConcurrentHashMap(); s.forEach(x -> m.put(x, "v")); return m.keySet(); });
        coll("ConcurrentHashMap.keySet(v)", ALL, false, s -> { ConcurrentHashMap m = new ConcurrentHashMap(); s.forEach(x -> m.put(x, "v")); return m.keySet("v"); });
        coll("ConcurrentHashMap.values", ALL, false, s -> { Map m = new ConcurrentHashMap(); s.forEach(x -> m.put(render(x), x)); return m.values(); });
        coll("IdentityHashMap.keySet", ALL, false, s -> { Map m = new IdentityHashMap(); s.forEach(x -> m.put(x, "v")); return m.keySet(); });
        coll("IdentityHashMap.values", ALL, false, s -> { Map m = new IdentityHashMap(); s.forEach(x -> m.put(render(x), x)); return m.values(); });
        coll("Hashtable.keySet", ALL, false, s -> { Map m = new Hashtable(); s.forEach(x -> m.put(x, "v")); return m.keySet(); });
        coll("ConcurrentSkipListMap.keySet", ALL, true, s -> { Map m = new ConcurrentSkipListMap(cmp); s.forEach(x -> m.put(x, "v")); return m.keySet(); });
        coll("EnumMap.keySet", "E", true, s -> { Map m = new EnumMap(E.class); s.forEach(x -> m.put(x, "v")); return m.keySet(); });
        coll("EnumMap.values", ALL, true, s -> { Map m = new EnumMap(E.class); int[] i = {0}; s.forEach(x -> m.put(E.values()[i[0]++], x)); return m.values(); });
        coll("ArrayList.reversed", ALL, true, s -> (Collection) call(new ArrayList<>(s), List.class, "reversed"));
        coll("LinkedList.reversed", ALL, true, s -> (Collection) call(new LinkedList<>(s), LinkedList.class, "reversed"));
        coll("ArrayDeque.reversed", ALL, true, s -> (Collection) call(new ArrayDeque<>(s), Deque.class, "reversed"));
        coll("LinkedHashSet.reversed", ALL, true, s -> (Collection) call(new LinkedHashSet<>(s), LinkedHashSet.class, "reversed"));
        coll("TreeSet.reversed", ALL, true, s -> (Collection) call(fill(new TreeSet<>(cmp), s), NavigableSet.class, "reversed"));
        coll("LinkedHashMap.sequencedKeySet", ALL, true, s -> { Map m = new LinkedHashMap(); s.forEach(x -> m.put(x, "v")); return (Collection) call(m, LinkedHashMap.class, "sequencedKeySet"); });
        coll("LinkedHashMap.sequencedValues", ALL, true, s -> { Map m = new LinkedHashMap(); s.forEach(x -> m.put(render(x), x)); return (Collection) call(m, LinkedHashMap.class, "sequencedValues"); });
        coll("unmodifiableSequencedCollection", ALL, true, s -> (Collection) callStatic(Collections.class, "unmodifiableSequencedCollection", Cls.forNameOrNull("java.util.SequencedCollection"), new ArrayList<>(s)));

        // ---- immutable collections
        coll("List.of()", "S", true, s -> List.of());
        coll("List.of(1)", ALL, true, s -> List.of(s.get(1)));
        coll("List.of(2)", ALL, true, s -> List.of(s.get(1), s.get(2)));
        coll("List.of(4)", ALL, true, s -> List.of(s.toArray()));
        coll("List.copyOf", ALL, true, List::copyOf);
        coll("List.of(4).subList", ALL, true, s -> List.of(s.toArray()).subList(1, 4));
        coll("List.of(2).subList", ALL, true, s -> List.of(s.get(1), s.get(2)).subList(0, 1));
        coll("List.of(4).reversed", ALL, true, s -> (Collection) call(List.of(s.toArray()), List.class, "reversed"));
        coll("Set.of()", "S", false, s -> Set.of());
        coll("Set.of(1)", ALL, false, s -> Set.of(s.get(1)));
        coll("Set.of(2)", ALL, false, s -> Set.of(s.get(1), s.get(2)));
        coll("Set.of(4)", ALL, false, s -> Set.of(s.toArray()));
        coll("Set.copyOf", ALL, false, Set::copyOf);
        coll("Stream.toList(4)", ALL, true, s -> (Collection) call(s.stream(), Stream.class, "toList"));
        coll("Stream.toList(1)", ALL, true, s -> (Collection) call(s.stream().limit(1), Stream.class, "toList"));
        coll("Stream.toList(0)", ALL, true, s -> (Collection) call(s.stream().limit(0), Stream.class, "toList"));
        coll("Stream.toList nulls", ALL, true, s -> (Collection) call(Stream.of(s.get(0), null, s.get(1), s.get(2), s.get(3)), Stream.class, "toList"));
        coll("toUnmodifiableList", ALL, true, s -> s.stream().collect(Collectors.toUnmodifiableList()));
        coll("toUnmodifiableSet", ALL, false, s -> s.stream().collect(Collectors.toUnmodifiableSet()));
        coll("Collectors.toList", ALL, true, s -> s.stream().collect(Collectors.toList()));
        coll("Collectors.toSet", ALL, false, s -> s.stream().collect(Collectors.toSet()));
        coll("Map.of.keySet", ALL, false, s -> Map.of(s.get(0), "a", s.get(1), "b", s.get(2), "c", s.get(3), "d").keySet());
        coll("Map.of.values", ALL, false, s -> Map.of("a", s.get(0), "b", s.get(1), "c", s.get(2), "d", s.get(3)).values());
        coll("Map.of(1).keySet", ALL, false, s -> Map.of(s.get(1), "a").keySet());

        // ---- user subclasses
        coll("MyArrayList", ALL, true, s -> fill(new MyArrayList<>(), s));
        coll("anonymous ArrayList", ALL, true, s -> new ArrayList<Object>(s) { });
        coll("MyLinkedList", ALL, true, s -> fill(new MyLinkedList<>(), s));
        coll("MyHashSet", ALL, false, s -> fill(new MyHashSet<>(), s));
        coll("anonymous HashSet", ALL, false, s -> new HashSet<Object>(s) { });
        coll("MyLinkedHashSet", ALL, true, s -> fill(new MyLinkedHashSet<>(), s));
        coll("MyTreeSet", ALL, true, s -> fill(new MyTreeSet<>(cmp), s));
        coll("MyArrayDeque", ALL, true, s -> fill(new MyArrayDeque<>(), s));
        coll("MyVector", ALL, true, s -> fill(new MyVector<>(), s));
        coll("MyPriorityQueue", ALL, false, s -> fill(new MyPriorityQueue<>(cmp), s));
        coll("MyCowList", ALL, true, s -> fill(new MyCowList<>(), s));
        coll("MyAbstractList", ALL, true, s -> fill(new MyAbstractList<>(), s));
        coll("MyHashMap.keySet", ALL, false, s -> { Map m = new MyHashMap(); s.forEach(x -> m.put(x, "v")); return m.keySet(); });

        // ---- maps
        map("HashMap", ALL, false, HashMap::new);
        map("HashMap(64)", ALL, false, s -> fillMap(new HashMap<>(64), s));
        map("LinkedHashMap", ALL, true, LinkedHashMap::new);
        map("LinkedHashMap access", ALL, true, s -> { Map m = fillMap(new LinkedHashMap<>(16, 0.75f, true), s); m.get(s.keySet().iterator().next()); return m; });
        map("TreeMap", CMP, true, TreeMap::new);
        map("TreeMap cmp", ALL, true, s -> fillMap(new TreeMap<>(cmp), s));
        map("TreeMap reverseOrder", CMP, true, s -> fillMap(new TreeMap<>(Collections.reverseOrder()), s));
        map("TreeMap comparing", ALL, true, s -> fillMap(new TreeMap<>(Comparator.comparing(CollectionsSweep::render)), s));
        map("TreeMap comparing.thenComparing", ALL, true, s -> fillMap(new TreeMap<>(Comparator.comparing(CollectionsSweep::render).thenComparing(cmp)), s));
        map("TreeMap.descendingMap", ALL, true, s -> fillMap(new TreeMap<>(cmp), s).descendingMap());
        map("TreeMap.headMap", ALL, true, s -> { List ks = new ArrayList<>(s.keySet()); return fillMap(new TreeMap<>(cmp), s).headMap(ks.get(3), true); });
        map("TreeMap.subMap", ALL, true, s -> { List ks = new ArrayList<>(s.keySet()); return fillMap(new TreeMap<>(cmp), s).subMap(ks.get(0), true, ks.get(3), true); });
        map("Hashtable", ALL, false, Hashtable::new);
        map("ConcurrentHashMap", ALL, false, ConcurrentHashMap::new);
        map("ConcurrentSkipListMap", CMP, true, ConcurrentSkipListMap::new);
        map("ConcurrentSkipListMap cmp", ALL, true, s -> fillMap(new ConcurrentSkipListMap<>(cmp), s));
        map("ConcurrentSkipListMap.descendingMap", ALL, true, s -> fillMap(new ConcurrentSkipListMap<>(cmp), s).descendingMap());
        map("ConcurrentSkipListMap.headMap", ALL, true, s -> { List ks = new ArrayList<>(s.keySet()); return fillMap(new ConcurrentSkipListMap<>(cmp), s).headMap(ks.get(3), true); });
        map("IdentityHashMap", ALL, false, IdentityHashMap::new);
        map("WeakHashMap", ALL, false, WeakHashMap::new);
        map("EnumMap", "E", true, s -> new EnumMap(s));
        map("Properties", "S", false, s -> fillMap(new Properties(), s));
        map("Map.of()", "S", false, s -> Map.of());
        map("Map.of(1)", ALL, false, s -> { Map.Entry en = s.entrySet().iterator().next(); return Map.of(en.getKey(), en.getValue()); });
        map("Map.copyOf", ALL, false, Map::copyOf);
        map("Map.ofEntries", ALL, false, s -> Map.ofEntries(s.entrySet().toArray(new Map.Entry[0])));
        map("toUnmodifiableMap", ALL, false, s -> s.entrySet().stream().collect(Collectors.toUnmodifiableMap(Map.Entry::getKey, Map.Entry::getValue)));
        map("Collectors.toMap", ALL, false, s -> s.entrySet().stream().collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue)));
        map("Collectors.groupingBy", ALL, false, s -> (Map) s.keySet().stream().collect(Collectors.groupingBy(x -> x, Collectors.counting())));
        map("unmodifiableMap", ALL, false, s -> Collections.unmodifiableMap(new HashMap<>(s)));
        map("unmodifiableSortedMap", ALL, true, s -> Collections.unmodifiableSortedMap(fillMap(new TreeMap<>(cmp), s)));
        map("unmodifiableNavigableMap", ALL, true, s -> Collections.unmodifiableNavigableMap(fillMap(new TreeMap<>(cmp), s)));
        map("synchronizedMap", ALL, false, s -> Collections.synchronizedMap(new HashMap<>(s)));
        map("synchronizedMap(LinkedHashMap)", ALL, true, s -> Collections.synchronizedMap(new LinkedHashMap<>(s)));
        map("synchronizedSortedMap", ALL, true, s -> Collections.synchronizedSortedMap(fillMap(new TreeMap<>(cmp), s)));
        map("synchronizedNavigableMap", ALL, true, s -> Collections.synchronizedNavigableMap(fillMap(new TreeMap<>(cmp), s)));
        map("checkedMap", ALL, false, s -> Collections.checkedMap(new HashMap<>(s), Object.class, Object.class));
        map("checkedSortedMap", ALL, true, s -> Collections.checkedSortedMap(fillMap(new TreeMap<>(cmp), s), Object.class, Object.class));
        map("singletonMap", ALL, true, s -> { Map.Entry en = s.entrySet().iterator().next(); return Collections.singletonMap(en.getKey(), en.getValue()); });
        map("emptyMap", "S", true, s -> Collections.emptyMap());
        map("LinkedHashMap.reversed", ALL, true, s -> (Map) call(new LinkedHashMap<>(s), LinkedHashMap.class, "reversed"));
        map("TreeMap.reversed", ALL, true, s -> (Map) call(fillMap(new TreeMap<>(cmp), s), NavigableMap.class, "reversed"));
        map("unmodifiableSequencedMap", ALL, true, s -> (Map) callStatic(Collections.class, "unmodifiableSequencedMap", Cls.forNameOrNull("java.util.SequencedMap"), new LinkedHashMap<>(s)));

        // ---- map subclasses
        map("MyHashMap", ALL, false, s -> fillMap(new MyHashMap<>(), s));
        map("anonymous HashMap", ALL, false, s -> new HashMap<Object, Object>(s) { });
        map("MyLinkedHashMap", ALL, true, s -> fillMap(new MyLinkedHashMap<>(), s));
        map("Lru", ALL, true, s -> fillMap(new Lru<>(), s));
        map("MyTreeMap", ALL, true, s -> fillMap(new MyTreeMap<>(cmp), s));
        map("MyHashtable", ALL, false, s -> fillMap(new MyHashtable<>(), s));
        map("MyChm", ALL, false, s -> fillMap(new MyChm<>(), s));
        map("MyIdentityHashMap", ALL, false, s -> fillMap(new MyIdentityHashMap<>(), s));
        map("MyWeakHashMap", ALL, false, s -> fillMap(new MyWeakHashMap<>(), s));
        map("MySkipListMap", ALL, true, s -> fillMap(new MySkipListMap<>(cmp), s));
        map("MyAbstractMap", ALL, false, s -> fillMap(new MyAbstractMap<>(), s));
        map("anonymous EnumMap", "E", true, s -> new EnumMap(s) { });

        report.println("# ok " + ok + ", diff " + diff + ", clone failed " + fail);
    }

    /** Class.forName which returns null. */
    static final class Cls {
        static java.lang.Class<?> forNameOrNull(String name) {
            try {
                return java.lang.Class.forName(name);
            }
            catch (ClassNotFoundException e) {
                return null;
            }
        }
    }

}
