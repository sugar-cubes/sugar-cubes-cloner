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

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import io.github.sugarcubes.cloner.generation.CopyConstructors;

/**
 * Copy constructors written by hand in the form the build tools generate.
 */
class CopyConstructorTest {

    static final AtomicInteger CONSTRUCTED = new AtomicInteger();

    static class Base {

        final String name;

        Base(String name) {
            this.name = name;
        }

        protected Base(CopyConstructors marker, Base original, CopyContext context) throws Exception {
            super();
            CopyConstructors.register(context, this);
            CONSTRUCTED.incrementAndGet();
            this.name = (String) CopyConstructors.copy(context, original.name, this, Base.class, "name");
        }

    }

    static final class Node extends Base {

        final int value;

        final Node next;

        final List<Node> children;

        Node(String name, int value, Node next) {
            super(name);
            this.value = value;
            this.next = next;
            this.children = new ArrayList<>();
        }

        @SuppressWarnings("unchecked")
        private Node(CopyConstructors marker, Node original, CopyContext context) throws Exception {
            super(marker, original, context);
            this.value = original.value;
            this.next = (Node) CopyConstructors.copy(context, original.next, this, Node.class, "next");
            this.children = (List<Node>) CopyConstructors.copy(context, original.children, this, Node.class,
                "children");
        }

    }

    /**
     * A field added after the copy constructor, e.g. by another agent.
     */
    static final class Woven {

        int own;

        Object added;

        Woven() {
        }

        @$CopyConstructor(contract = CopyConstructors.CONTRACT, cloner = CopyConstructors.class,
            superMarker = void.class, fields = "own")
        private Woven($CopyConstructor marker, Woven original, Object context) {
            super();
            CopyConstructors.register((CopyContext) context, this);
            CONSTRUCTED.incrementAndGet();
            this.own = original.own;
        }

    }

    /**
     * The copy constructor of the build tools of this version, whose fields are named in another order.
     */
    static class Annotated {

        @SuppressWarnings("unused")
        static int common;

        int first;

        int second;

        Annotated() {
        }

        @$CopyConstructor(contract = CopyConstructors.CONTRACT, cloner = CopyConstructors.class,
            superMarker = void.class, fields = {"second", "first"})
        protected Annotated($CopyConstructor marker, Annotated original, Object context) {
            super();
            CopyConstructors.register((CopyContext) context, this);
            CONSTRUCTED.incrementAndGet();
            this.first = original.first;
            this.second = original.second;
        }

    }

    /**
     * The field was renamed after the copy constructor was added.
     */
    static final class Renamed {

        int a;

        Renamed() {
        }

        @$CopyConstructor(contract = CopyConstructors.CONTRACT, cloner = CopyConstructors.class,
            superMarker = void.class, fields = "own")
        private Renamed($CopyConstructor marker, Renamed original, Object context) {
            throw new IllegalStateException("not called");
        }

    }

    /**
     * Enhanced by build tools newer than the cloner: the constructor would call methods which the cloner lacks.
     */
    static class Newer {

        int inherited;

        Newer() {
        }

        @$CopyConstructor(contract = CopyConstructors.CONTRACT + 1, cloner = CopyConstructors.class,
            superMarker = void.class, fields = "inherited")
        protected Newer($CopyConstructor marker, Newer original, Object context) {
            throw new NoSuchMethodError("a method of a newer cloner");
        }

    }

    static final class ExtendsNewer extends Newer {

        int own;

        ExtendsNewer() {
        }

        @$CopyConstructor(contract = CopyConstructors.CONTRACT, cloner = CopyConstructors.class,
            superMarker = $CopyConstructor.class, fields = "own")
        private ExtendsNewer($CopyConstructor marker, ExtendsNewer original, Object context) {
            super(marker, original, context);
            this.own = original.own;
        }

    }

    /**
     * The annotation was removed after the copy constructor was added, e.g. by an obfuscator.
     */
    static final class Stripped {

        int own;

        Stripped() {
        }

        private Stripped($CopyConstructor marker, Stripped original, Object context) {
            throw new IllegalStateException("not called");
        }

    }

    /**
     * Enhanced by the build tools before 2.4.0, its superclass was built again by newer ones: the constructor which it
     * calls is absent. Written by hand it calls another one.
     */
    static final class OldExtendsNew extends Annotated {

        int own;

        OldExtendsNew() {
        }

        private OldExtendsNew(CopyConstructors marker, OldExtendsNew original, CopyContext context) {
            throw new NoSuchMethodError("the old copy constructor of the superclass");
        }

    }

    /**
     * A class of the build tools before 2.4.0.
     */
    static class Old {

        int inherited;

        Old() {
        }

        protected Old(CopyConstructors marker, Old original, CopyContext context) {
            super();
            CopyConstructors.register(context, this);
            CONSTRUCTED.incrementAndGet();
            this.inherited = original.inherited;
        }

    }

    /**
     * The superclass was enhanced again by the build tools before 2.4.0.
     */
    static final class NewExtendsOld extends Old {

        int own;

        NewExtendsOld() {
        }

        @$CopyConstructor(contract = CopyConstructors.CONTRACT, cloner = CopyConstructors.class,
            superMarker = $CopyConstructor.class, fields = "own")
        private NewExtendsOld($CopyConstructor marker, NewExtendsOld original, Object context) {
            throw new NoSuchMethodError("the new copy constructor of the superclass");
        }

    }

    /**
     * Superclass without a copy constructor: compiled again without the build tools.
     */
    static class Plain {

        int inherited;

    }

    /**
     * Its copy constructor would call the missing copy constructor of {@link Plain}, written by hand it skips it.
     */
    static final class ExtendsPlain extends Plain {

        int own;

        ExtendsPlain() {
        }

        private ExtendsPlain(CopyConstructors marker, ExtendsPlain original, CopyContext context) {
            super();
            CopyConstructors.register(context, this);
            CONSTRUCTED.incrementAndGet();
            this.own = original.own;
        }

    }

    /**
     * Cycle through a final field: the clone of the head is being constructed when the tail refers to it.
     */
    static final class Ring {

        final int id;

        Ring next;

        final Ring first;

        Ring(int id, Ring first) {
            this.id = id;
            this.first = first != null ? first : this;
        }

        private Ring(CopyConstructors marker, Ring original, CopyContext context) throws Exception {
            super();
            CopyConstructors.register(context, this);
            this.id = original.id;
            this.next = (Ring) CopyConstructors.copy(context, original.next, this, Ring.class, "next");
            this.first = (Ring) CopyConstructors.copy(context, original.first, this, Ring.class, "first");
        }

    }

    @BeforeEach
    void reset() {
        CONSTRUCTED.set(0);
    }

    @ParameterizedTest
    @EnumSource(CloningMode.class)
    void clonesByCopyConstructor(CloningMode mode) {
        Node tail = new Node("tail", 2, null);
        Node head = new Node("head", 1, tail);
        head.children.add(tail);

        Node clone = Cloners.builder().mode(mode).build().clone(head);

        Assertions.assertEquals(2, CONSTRUCTED.get());
        Assertions.assertNotSame(head, clone);
        Assertions.assertEquals("head", clone.name);
        Assertions.assertEquals(1, clone.value);
        Assertions.assertEquals(2, clone.next.value);
        Assertions.assertSame(clone.next, clone.children.get(0));
    }

    @ParameterizedTest
    @EnumSource(CloningMode.class)
    void cycleThroughFinalFieldIsFilledLater(CloningMode mode) {
        Ring first = new Ring(1, null);
        Ring second = new Ring(2, first);
        first.next = second;
        second.next = first;

        Ring clone = Cloners.builder().mode(mode).build().clone(second);

        Assertions.assertNotSame(second, clone);
        Assertions.assertSame(clone, clone.next.next);
        Assertions.assertSame(clone.next, clone.first);
        Assertions.assertSame(clone.next, clone.next.first);
    }

    @ParameterizedTest
    @EnumSource(value = CloningMode.class, names = {"SEQUENTIAL", "PARALLEL"})
    void longChainDoesNotOverflowStack(CloningMode mode) {
        Node head = null;
        for (int k = 0; k < 100_000; k++) {
            head = new Node("n", k, head);
        }

        Node clone = Cloners.builder().mode(mode).build().clone(head);

        int count = 0;
        for (Node node = clone; node != null; node = node.next) {
            Assertions.assertEquals(99_999 - count, node.value);
            count++;
        }
        Assertions.assertEquals(100_000, count);
    }

    @ParameterizedTest
    @EnumSource(CloningMode.class)
    void superclassWithoutCopyConstructorFallsBackToFields(CloningMode mode) {
        ExtendsPlain original = new ExtendsPlain();
        original.inherited = 1;
        original.own = 2;

        ExtendsPlain clone = Cloners.builder().mode(mode).build().clone(original);

        Assertions.assertEquals(0, CONSTRUCTED.get());
        Assertions.assertEquals(1, clone.inherited);
        Assertions.assertEquals(2, clone.own);
    }

    @ParameterizedTest
    @EnumSource(CloningMode.class)
    void fieldAddedAfterTheCopyConstructorFallsBackToFields(CloningMode mode) {
        Woven original = new Woven();
        original.own = 1;
        original.added = new ArrayList<>(List.of("a"));

        Woven clone = Cloners.builder().mode(mode).build().clone(original);

        Assertions.assertEquals(0, CONSTRUCTED.get());
        Assertions.assertEquals(1, clone.own);
        Assertions.assertEquals(original.added, clone.added);
        Assertions.assertNotSame(original.added, clone.added);
    }

    @Test
    void annotatedCopyConstructorIsUsed() {
        Annotated original = new Annotated();
        original.first = 1;
        original.second = 2;

        Annotated clone = Cloners.clone(original);

        Assertions.assertEquals(1, CONSTRUCTED.get());
        Assertions.assertEquals(1, clone.first);
        Assertions.assertEquals(2, clone.second);
    }

    @Test
    void copyConstructorWithoutItsAnnotationFallsBackToFields() {
        Stripped original = new Stripped();
        original.own = 1;

        Assertions.assertEquals(1, Cloners.clone(original).own);
    }

    @ParameterizedTest
    @EnumSource(CloningMode.class)
    void copyConstructorsOfOldAndNewToolsInOneChainFallBackToFields(CloningMode mode) {
        Cloner cloner = Cloners.builder().mode(mode).build();
        OldExtendsNew old = new OldExtendsNew();
        old.first = 1;
        old.own = 2;
        NewExtendsOld fresh = new NewExtendsOld();
        fresh.inherited = 3;
        fresh.own = 4;

        OldExtendsNew oldClone = cloner.clone(old);
        NewExtendsOld freshClone = cloner.clone(fresh);

        Assertions.assertEquals(0, CONSTRUCTED.get());
        Assertions.assertEquals(1, oldClone.first);
        Assertions.assertEquals(2, oldClone.own);
        Assertions.assertEquals(3, freshClone.inherited);
        Assertions.assertEquals(4, freshClone.own);
    }

    @Test
    void renamedFieldFallsBackToFields() {
        Renamed original = new Renamed();
        original.a = 1;

        Assertions.assertEquals(1, Cloners.clone(original).a);
    }

    @ParameterizedTest
    @EnumSource(CloningMode.class)
    void copyConstructorOfNewerContractFallsBackToFields(CloningMode mode) {
        Cloner cloner = Cloners.builder().mode(mode).build();
        Newer newer = new Newer();
        newer.inherited = 1;
        ExtendsNewer original = new ExtendsNewer();
        original.inherited = 2;
        original.own = 3;

        Assertions.assertEquals(1, cloner.clone(newer).inherited);
        ExtendsNewer clone = cloner.clone(original);
        Assertions.assertEquals(2, clone.inherited);
        Assertions.assertEquals(3, clone.own);
    }

    @Test
    void fieldPolicyFallsBackToFields() {
        Node original = new Node("node", 1, null);

        Node clone = Cloners.builder().fieldAction(Base.class, "name", CopyAction.CLEAR).build().clone(original);

        Assertions.assertEquals(0, CONSTRUCTED.get());
        Assertions.assertNull(clone.name);
        Assertions.assertEquals(1, clone.value);
    }

    @Test
    void canBeDisabled() {
        Node clone = Cloners.builder().copyConstructors(false).build().clone(new Node("node", 1, null));

        Assertions.assertEquals(0, CONSTRUCTED.get());
        Assertions.assertEquals("node", clone.name);
    }

}
