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
package io.github.sugarcubes.cloner.migration;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.Supplier;
import java.util.logging.Logger;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIf;

import com.rits.cloning.Cloner;
import com.rits.cloning.Immutable;

import io.github.sugarcubes.cloner.Cloners;
import io.github.sugarcubes.cloner.CopyAction;
import io.github.sugarcubes.cloner.Predicates;
import io.github.sugarcubes.cloner.TypePolicy;
import io.github.sugarcubes.cloner.UncopyableObjectException;

/**
 * The migration from the library cloning ({@code io.github.kostaskougios:cloning}, formerly
 * {@code uk.com.robust-it:cloning}, the package {@code com.rits.cloning}): each method of its {@code Cloner} and its
 * equivalent configuration of this cloner give the same clone, and the differences of the behaviour which
 * docs/src/markdown/migration.md describes. The library cannot create objects on JDK 28+, the tests which use it run
 * on older JDKs.
 *
 * @author Maxim Butov
 */
class CloningMigrationTest {

    static class Node {

        final String name;

        Node next;

        List<Node> children = new ArrayList<>();

        Node(String name) {
            this.name = name;
        }

    }

    static class Service {
    }

    static class SpecialService extends Service {
    }

    static class Options {

        List<String> values = new ArrayList<>(Arrays.asList("a", "b"));

    }

    @Retention(RetentionPolicy.RUNTIME)
    @Target(ElementType.FIELD)
    @interface Marker {
    }

    static class Holder {

        Object value;

        Object other;

        transient Object cached = new Options();

        @Marker
        Object marked = new Options();

        Holder(Object value) {
            this.value = value;
        }

        Holder(Object value, Object other) {
            this.value = value;
            this.other = other;
        }

    }

    static final class Defaults {

        private static final Options DEFAULT = new Options();

        static Options mutable = new Options();

        static Options defaultOptions() {
            return DEFAULT;
        }

    }

    @Immutable
    static class ImmutableValue {
    }

    @TypePolicy(CopyAction.ORIGINAL)
    static class OriginalValue {
    }

    @Immutable(subClass = true)
    static class ImmutableBase {
    }

    static class ImmutableSub extends ImmutableBase {
    }

    @TypePolicy(value = CopyAction.ORIGINAL, applyToSubtypes = true)
    static class OriginalBase {
    }

    static class OriginalSub extends OriginalBase {
    }

    record Point(int x, List<String> tags) {
    }

    static boolean libraryWorks() {
        return Runtime.version().feature() < 28;
    }

    static boolean libraryFails() {
        return !libraryWorks();
    }

    @Test
    @EnabledIf("libraryWorks")
    void deepClone() {
        Node a = new Node("a");
        Node b = new Node("b");
        a.next = b;
        b.next = a;
        a.children.add(b);

        Node library = new Cloner().deepClone(a);
        Node cloner = Cloners.clone(a);

        for (Node clone : Arrays.asList(library, cloner)) {
            Assertions.assertNotSame(a, clone);
            Assertions.assertSame(clone, clone.next.next);
            Assertions.assertSame(clone.next, clone.children.get(0));
        }
    }

    @Test
    @EnabledIf("libraryWorks")
    void shallowClone() {
        Node a = new Node("a");
        a.next = new Node("b");

        Node library = new Cloner().shallowClone(a);
        Node cloner = Cloners.builder().shallow(Node.class).build().clone(a);

        for (Node clone : Arrays.asList(library, cloner)) {
            Assertions.assertNotSame(a, clone);
            Assertions.assertSame(a.next, clone.next);
            Assertions.assertSame(a.children, clone.children);
        }
    }

    @Test
    @EnabledIf("libraryWorks")
    void dontCloneAndRegisterImmutable() {
        Holder holder = new Holder(new Service(), new SpecialService());
        Cloner dontClone = new Cloner();
        dontClone.dontClone(Service.class);
        Cloner registerImmutable = new Cloner();
        registerImmutable.registerImmutable(Service.class);

        List<Holder> clones = Arrays.asList(dontClone.deepClone(holder), registerImmutable.deepClone(holder),
            Cloners.builder().typeAction(Service.class, CopyAction.ORIGINAL).build().clone(holder));

        // exactly the class: a subclass is copied
        for (Holder clone : clones) {
            Assertions.assertSame(holder.value, clone.value);
            Assertions.assertNotSame(holder.other, clone.other);
        }
    }

    @Test
    @EnabledIf("libraryWorks")
    void dontCloneInstanceOf() {
        Holder holder = new Holder(new Service(), new SpecialService());
        Cloner library = new Cloner();
        library.dontCloneInstanceOf(Service.class);

        List<Holder> clones = Arrays.asList(library.deepClone(holder),
            Cloners.builder().typeAction(Predicates.subclass(Service.class), CopyAction.ORIGINAL).build().clone(holder));

        for (Holder clone : clones) {
            Assertions.assertSame(holder.value, clone.value);
            Assertions.assertSame(holder.other, clone.other);
        }
    }

    @Test
    @EnabledIf("libraryWorks")
    void nullInsteadOfClone() {
        Holder holder = new Holder(new Options());
        Cloner library = new Cloner();
        library.nullInsteadOfClone(Options.class);

        List<Holder> clones = Arrays.asList(library.deepClone(holder),
            Cloners.builder().typeAction(Options.class, CopyAction.CLEAR).build().clone(holder));

        for (Holder clone : clones) {
            Assertions.assertNull(clone.value);
        }
    }

    @Test
    @EnabledIf("libraryWorks")
    void registerConstantOfObject() {
        Options shared = new Options();
        Holder holder = new Holder(shared, new Options());
        Cloner library = new Cloner();
        library.registerConstant(shared);

        List<Holder> clones = Arrays.asList(library.deepClone(holder),
            Cloners.builder().singleton(shared).build().clone(holder));

        for (Holder clone : clones) {
            Assertions.assertSame(shared, clone.value);
            Assertions.assertNotSame(holder.other, clone.other);
        }
    }

    @Test
    @EnabledIf("libraryWorks")
    void registerConstantOfStaticField() {
        Holder holder = new Holder(Defaults.defaultOptions());
        Cloner library = new Cloner();
        library.registerConstant(Defaults.class, "DEFAULT");

        List<Holder> clones = Arrays.asList(library.deepClone(holder),
            Cloners.builder().singleton(Defaults.class, "DEFAULT").build().clone(holder));

        for (Holder clone : clones) {
            Assertions.assertSame(Defaults.defaultOptions(), clone.value);
        }
    }

    @Test
    @EnabledIf("libraryWorks")
    void registerStaticFields() {
        Holder holder = new Holder(Defaults.defaultOptions(), Defaults.mutable);
        Cloner library = new Cloner();
        library.registerStaticFields(Defaults.class);

        Holder libraryClone = library.deepClone(holder);
        Holder clonerClone = Cloners.builder().constants(Defaults.class).build().clone(holder);
        Holder withMutable = Cloners.builder().constants(Defaults.class).singleton(Defaults.class, "mutable").build()
            .clone(holder);

        // both share the values of static final fields
        Assertions.assertSame(Defaults.defaultOptions(), libraryClone.value);
        Assertions.assertSame(Defaults.defaultOptions(), clonerClone.value);
        // the library shares the values of all static fields, constants() only of final ones
        Assertions.assertSame(Defaults.mutable, libraryClone.other);
        Assertions.assertNotSame(Defaults.mutable, clonerClone.other);
        Assertions.assertSame(Defaults.mutable, withMutable.other);
    }

    @Test
    @EnabledIf("libraryWorks")
    void deepCloneDontCloneInstances() {
        Options shared = new Options();
        Holder holder = new Holder(shared, new Options());

        List<Holder> clones = Arrays.asList(new Cloner().deepCloneDontCloneInstances(holder, shared),
            Cloners.builder().singleton(shared).build().clone(holder));

        for (Holder clone : clones) {
            Assertions.assertSame(shared, clone.value);
            Assertions.assertNotSame(holder.other, clone.other);
        }
    }

    @Test
    @EnabledIf("libraryWorks")
    void nullTransient() {
        Holder holder = new Holder(new Options());
        Cloner library = new Cloner();
        library.setNullTransient(true);

        List<Holder> clones = Arrays.asList(library.deepClone(holder), Cloners.builder()
            .fieldAction(field -> Modifier.isTransient(field.getModifiers()), CopyAction.CLEAR)
            .build().clone(holder));

        for (Holder clone : clones) {
            Assertions.assertNull(clone.cached);
            Assertions.assertNotNull(clone.value);
        }
    }

    @Test
    @EnabledIf("libraryWorks")
    @SuppressWarnings("unchecked")
    void nullInsteadOfCloneFieldAnnotation() {
        Holder holder = new Holder(new Options());
        Cloner library = new Cloner();
        library.nullInsteadOfCloneFieldAnnotation(Marker.class);

        List<Holder> clones = Arrays.asList(library.deepClone(holder),
            Cloners.builder().fieldAction(Predicates.annotatedWith(Marker.class), CopyAction.CLEAR).build().clone(holder));

        for (Holder clone : clones) {
            Assertions.assertNull(clone.marked);
            Assertions.assertNotNull(clone.value);
        }
    }

    @Test
    @EnabledIf("libraryWorks")
    void registerFastCloner() {
        Holder holder = new Holder(new Options());
        Cloner library = new Cloner();
        library.registerFastCloner(Options.class, (original, cloner, clones) -> {
            Options copy = new Options();
            copy.values = new ArrayList<>(((Options) original).values);
            copy.values.add("copied");
            return copy;
        });

        List<Holder> clones = Arrays.asList(library.deepClone(holder), Cloners.builder()
            .copier(Options.class, (Options original, io.github.sugarcubes.cloner.CopyContext context) -> {
                Options copy = context.register(new Options());
                copy.values = new ArrayList<>(original.values);
                copy.values.add("copied");
                return copy;
            })
            .build().clone(holder));

        for (Holder clone : clones) {
            Assertions.assertEquals(Arrays.asList("a", "b", "copied"), ((Options) clone.value).values);
        }
    }

    @Test
    @EnabledIf("libraryWorks")
    void immutableAnnotation() {
        Holder exact = new Holder(new ImmutableValue(), new OriginalValue());
        Holder sub = new Holder(new ImmutableSub(), new OriginalSub());

        Holder libraryExact = new Cloner().deepClone(exact);
        Holder clonerExact = Cloners.clone(exact);
        Holder librarySub = new Cloner().deepClone(sub);
        Holder clonerSub = Cloners.clone(sub);

        // @Immutable as @TypePolicy(CopyAction.ORIGINAL)
        Assertions.assertSame(exact.value, libraryExact.value);
        Assertions.assertSame(exact.other, clonerExact.other);
        // @Immutable(subClass = true) as @TypePolicy(value = CopyAction.ORIGINAL, applyToSubtypes = true)
        Assertions.assertSame(sub.value, librarySub.value);
        Assertions.assertSame(sub.other, clonerSub.other);
    }

    @Test
    @EnabledIf("libraryWorks")
    void recordsAreCopiedByTheConstructor() {
        Point point = new Point(1, new ArrayList<>(Arrays.asList("a")));

        Assertions.assertThrows(Throwable.class, () -> new Cloner().deepClone(point));
        Point clone = Cloners.clone(point);

        Assertions.assertEquals(point, clone);
        Assertions.assertNotSame(point.tags(), clone.tags());
    }

    @Test
    @EnabledIf("libraryWorks")
    void capturingLambdasAreRecreated() {
        List<String> list = new ArrayList<>(Arrays.asList("a"));
        Supplier<Integer> size = list::size;

        Assertions.assertThrows(Throwable.class, () -> new Cloner().deepClone(size));
        Supplier<Integer> clone = Cloners.clone(size);

        Assertions.assertEquals(1, clone.get());
    }

    @Test
    @EnabledIf("libraryWorks")
    void liveObjectsAreNotCopiedSilently() {
        Holder holder = new Holder(new Thread(() -> { }));

        Assertions.assertThrows(Throwable.class, () -> new Cloner().deepClone(holder));
        UncopyableObjectException e = Assertions.assertThrows(UncopyableObjectException.class,
            () -> Cloners.clone(holder));

        Assertions.assertTrue(e.getMessage().contains("java.lang.Thread"), e.getMessage());
    }

    @Test
    @EnabledIf("libraryWorks")
    void loggersAreShared() {
        Holder holder = new Holder(Logger.getLogger("migration"));

        Assertions.assertNotSame(holder.value, new Cloner().deepClone(holder).value);
        Assertions.assertSame(holder.value, Cloners.clone(holder).value);
    }

    @Test
    @EnabledIf("libraryFails")
    void libraryCannotCreateObjectsOnJdk28() {
        Holder holder = new Holder(new Options());

        Assertions.assertThrows(Throwable.class, () -> new Cloner().deepClone(holder));
        Holder clone = Cloners.clone(holder);

        Assertions.assertEquals(Arrays.asList("a", "b"), ((Options) clone.value).values);
    }

}
