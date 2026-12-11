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
package com.acme.sweeps.graph;
import java.util.*;
import java.util.function.Supplier;
// walks everything reachable from a component and fails if a Node of it is not completely copied
public final class Check {
    public static volatile boolean enabled = true;
    public static int walked;
    public static void complete(Object root) {
        if (!enabled) return;
        Set<Object> seen = Collections.newSetFromMap(new IdentityHashMap<>());
        ArrayDeque<Object> todo = new ArrayDeque<Object>() { @Override public boolean add(Object e) { return e != null && super.add(e); } };
        todo.add(root);
        while (!todo.isEmpty()) {
            Object o = todo.poll();
            if (o == null || o instanceof String || o instanceof Integer || !seen.add(o)) continue;
            if (o instanceof Node) {
                Node n = (Node) o;
                if (n.tag == null || n.tag.value != n.id) throw new IllegalStateException("incomplete node " + n.id + ": tag");
                if (n.list == null || n.list.size() != n.listSize) throw new IllegalStateException("incomplete node " + n.id + ": list " + (n.list == null ? null : n.list.size()) + " of " + n.listSize);
                if (o instanceof Sub && (((Sub) o).subTag == null || ((Sub) o).subTag.value != -n.id)) throw new IllegalStateException("incomplete sub " + n.id);
                todo.add(n.a); todo.add(n.b); todo.add(n.arr); todo.add(n.list); todo.add(n.map); todo.add(n.set); todo.add(n.next);
                if (o instanceof Sub) { todo.add(((Sub) o).c); todo.add(((Sub) o).d); }
            } else if (o instanceof Object[]) {
                for (Object e : (Object[]) o) todo.add(e);
            } else if (o instanceof Collection) {
                for (Object e : (Collection<?>) o) if (e != null) todo.add(e);
            } else if (o instanceof Map) {
                for (Map.Entry<?, ?> e : ((Map<?, ?>) o).entrySet()) { todo.add(e.getKey()); if (e.getValue() != null) todo.add(e.getValue()); }
            } else if (o instanceof Rec) {
                Rec r = (Rec) o; todo.add(r.a()); todo.add(r.b()); todo.add(r.list());
            } else if (o instanceof Deep) {
                Deep r = (Deep) o; todo.add(r.a()); todo.add(r.list());
            } else if (o instanceof Cp) {
                Cp c = (Cp) o; todo.add(c.a); todo.add(c.b);
            } else if (o instanceof Val) {
                todo.add(((Val) o).a);
            } else if (o instanceof Cs) {
                todo.add(((Cs) o).a);
            } else if (o instanceof Supplier) {
                todo.add(((Supplier<?>) o).get());
            }
        }
    }
}
