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
public class Node {
    public int id;
    public int listSize;
    public Object a;
    public Object b;
    public Object[] arr;
    public final List<Object> list = new ArrayList<>();
    public Map<Object, Object> map;
    public Set<Object> set;
    public Node next;
    // the last field: copied last by a copier by fields
    public Tag tag;
    public Node(int id) { this.id = id; this.tag = new Tag(id); }
}
