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
package io.github.sugarcubes.cloner.generated;

import java.lang.ref.WeakReference;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import io.github.sugarcubes.cloner.Cloner;
import io.github.sugarcubes.cloner.Cloners;
import io.github.sugarcubes.cloner.CloningMode;
import io.github.sugarcubes.cloner.CopyAction;
import io.github.sugarcubes.cloner.CopyPolicy;
import io.github.sugarcubes.cloner.ObjectCopier;
import io.github.sugarcubes.cloner.ReflectionClonerBuilder;
import io.github.sugarcubes.cloner.Toolset;
import io.github.sugarcubes.cloner.Toolsets;
import io.github.sugarcubes.cloner.bytecode.AsmBytecodeBackend;
import io.github.sugarcubes.cloner.bytecode.FieldSpec;
import io.github.sugarcubes.cloner.bytecode.MethodSpec;
import io.github.sugarcubes.cloner.engine.FieldsCopier;
import io.github.sugarcubes.cloner.engine.ReflectionCopierProvider;
import io.github.sugarcubes.cloner.generated.model.Chain;
import io.github.sugarcubes.cloner.generated.model.Defaults;
import io.github.sugarcubes.cloner.generated.model.Node;
import io.github.sugarcubes.cloner.generated.model.Sample;
import io.github.sugarcubes.cloner.generation.CopierGenerator;
import io.github.sugarcubes.cloner.generation.GeneratedFieldsCopier;

/**
 * Generated copiers of the classes listed in META-INF/sugar-cubes-cloner/generated-copiers of the test resources.
 */
class GeneratedCopierTest {

    private static ObjectCopier<Object> copierOf(Object original, boolean generated) {
        ReflectionCopierProvider provider = ReflectionCopierProvider.builder(Toolsets.defaults())
            .generatedCopiers(generated)
            .build();
        return provider.getCopier(original);
    }

    private static ReflectionClonerBuilder generating() {
        return Cloners.builder().generatedCopiers(true);
    }

    @Test
    void copiersAreGeneratedIfEnabled() {
        Assertions.assertTrue(CopierGenerator.instance().isPresent(), "ASM is on the test classpath");

        ObjectCopier<Object> copier = copierOf(new Sample(1, null), true);

        Assertions.assertInstanceOf(GeneratedFieldsCopier.class, copier);
        Assertions.assertTrue(copier.getClass().isHidden());
        Assertions.assertSame(Sample.class, copier.getClass().getNestHost());
        // finalInt and finalLong are written by setters from the class data, finalList and finalPartner get clones;
        // on JDK 26+ the setters are those of the Unsafe field adapters, not a mutation by deep reflection (JEP 500)
        Assertions.assertEquals(2, Arrays.stream(copier.getClass().getDeclaredFields())
            .filter(field -> field.getName().startsWith("$setter"))
            .count());
        Assertions.assertInstanceOf(FieldsCopier.class, copierOf(new Sample(1, null), false));
    }

    @Test
    void generatedCopiersReadStaticValues() {
        GeneratedFieldsCopier<?> copier = (GeneratedFieldsCopier<?>) copierOf(new Defaults(), true);

        // static final reference fields, also private ones; the field which is not final is not read
        Assertions.assertArrayEquals(new Object[] {Defaults.NAME, Defaults.defaultText()}, copier.staticValues());
        Assertions.assertEquals(0, ((GeneratedFieldsCopier<?>) copierOf(new Sample(1, null), true)).staticValues().length);
    }

    @ParameterizedTest
    @EnumSource(CloningMode.class)
    void generatedCopiersShareConstants(CloningMode mode) {
        Defaults original = new Defaults();

        Defaults clone = generating().mode(mode).build().clone(original);

        Assertions.assertNotSame(original, clone);
        Assertions.assertSame(Defaults.defaultText(), clone.getText());
    }

    @Test
    void clonersShareGeneratedClasses() {
        Sample original = new Sample(1, null);
        // a living copier keeps its class in the shared cache
        ObjectCopier<Object> copier = copierOf(original, true);
        Class<?> generated = copier.getClass();
        ReflectionCopierProvider skippingText = ReflectionCopierProvider.builder(Toolsets.defaults())
            .policies(null, CopyPolicy.defaultPolicy(),
                field -> field.getName().equals("text") ? CopyAction.CLEAR : CopyAction.DEFAULT)
            .build();

        Class<?> another = skippingText.getCopier(original).getClass();

        // another cloner with the same policies gets the same class, another policy gets another one
        Assertions.assertSame(generated, copierOf(original, true).getClass());
        Assertions.assertNotSame(generated, another);
        Assertions.assertTrue(another.isHidden());
        Assertions.assertNotNull(copier);
    }

    @ParameterizedTest
    @EnumSource(CloningMode.class)
    void allKindsOfFields(CloningMode mode) {
        Sample partner = new Sample(2, null);
        Sample original = new Sample(1, partner);
        original.partner = partner;
        partner.partner = original;
        original.samples = new Sample[] {partner, original};

        Sample clone = generating().mode(mode).build().clone(original);

        Assertions.assertNotSame(original, clone);
        Assertions.assertTrue(clone.z);
        Assertions.assertEquals(1, clone.b);
        Assertions.assertEquals('c', clone.c);
        Assertions.assertEquals(2, clone.s);
        Assertions.assertEquals(3, clone.i);
        Assertions.assertEquals(4, clone.l);
        Assertions.assertEquals(5.5f, clone.f);
        Assertions.assertEquals(6.5, clone.d);
        Assertions.assertEquals(1, clone.getFinalInt());
        Assertions.assertEquals(100, clone.getFinalLong());
        Assertions.assertEquals(List.of("item1"), clone.getFinalList());
        Assertions.assertNotSame(original.getFinalList(), clone.getFinalList());
        Assertions.assertEquals(10, clone.getBaseValue());
        Assertions.assertEquals("base1", clone.getBaseName());
        Assertions.assertEquals("text", clone.text);
        Assertions.assertEquals(List.of("x"), clone.any);
        Assertions.assertNotSame(original.any, clone.any);
        Assertions.assertArrayEquals(new int[] {1, 2, 3}, clone.ints);
        Assertions.assertNull(clone.nothing);
        // references inside the graph point to the clones
        Assertions.assertSame(clone, clone.self);
        Sample partnerClone = clone.partner;
        Assertions.assertNotSame(partner, partnerClone);
        Assertions.assertSame(clone, partnerClone.partner);
        Assertions.assertSame(partnerClone, clone.getFinalPartner());
        Assertions.assertSame(partnerClone, clone.samples[0]);
        Assertions.assertSame(clone, clone.samples[1]);
    }

    @ParameterizedTest
    @EnumSource(CloningMode.class)
    void cycleThroughFinalField(CloningMode mode) {
        Node root = new Node(null, "root");
        new Node(root, "a");
        new Node(root, "b");

        Node clone = generating().mode(mode).build().clone(root);

        Assertions.assertEquals(2, clone.getChildren().size());
        for (Node child : clone.getChildren()) {
            Assertions.assertSame(clone, child.getParent());
        }
        Assertions.assertEquals("b", clone.getChildren().get(1).getName());
    }

    /**
     * A link copied by another thread may be set into the field of its clone before the copier of the clone gets
     * back from copying the field, the copier must not overwrite it.
     */
    @Test
    void cyclesThroughFieldsInParallel() {
        Cloner cloner = generating().mode(CloningMode.PARALLEL).build();
        for (int k = 0; k < 2000; k++) {
            Chain original = new Chain();
            original.add("x");
            original.add("y");

            Chain clone = cloner.clone(original);

            Chain.Link first = clone.getFirst();
            Chain.Link last = clone.getLast();
            Assertions.assertEquals("x", first.getKey());
            Assertions.assertEquals("y", last.getKey());
            Assertions.assertSame(last, first.getLater(), "attempt " + k);
            Assertions.assertSame(first, last.getEarlier(), "attempt " + k);
            Assertions.assertTrue(Arrays.asList(clone.getIndex()).contains(first), "attempt " + k);
            Assertions.assertTrue(Arrays.asList(clone.getIndex()).contains(last), "attempt " + k);
        }
    }

    @Test
    void fieldPolicies() {
        Sample original = new Sample(1, null);
        original.partner = new Sample(2, null);
        Cloner cloner = generating()
            .fieldAction(Sample.class, "text", CopyAction.CLEAR)
            .fieldAction(Sample.class, "any", CopyAction.CLEAR)
            .fieldAction(Sample.class, "partner", CopyAction.ORIGINAL)
            .fieldAction(Sample.class, "finalList", CopyAction.ORIGINAL)
            .build();

        Sample clone = cloner.clone(original);

        Assertions.assertNull(clone.text);
        Assertions.assertNull(clone.any);
        Assertions.assertSame(original.partner, clone.partner);
        Assertions.assertSame(original.getFinalList(), clone.getFinalList());
        Assertions.assertEquals(3, clone.i);
    }

    @Test
    void shallowCopy() {
        Sample original = new Sample(1, null);

        Sample clone = generating().shallow(Sample.class).build().clone(original);

        Assertions.assertNotSame(original, clone);
        Assertions.assertSame(original.any, clone.any);
        Assertions.assertSame(original.getFinalList(), clone.getFinalList());
        Assertions.assertSame(original, clone.self);
    }

    @Test
    void unusedClassesAreUnloaded() throws InterruptedException {
        WeakReference<Class<?>> generated = new WeakReference<>(copierOf(new Sample(1, null), true).getClass());

        // no cloner holds a copier: the shared cache does not keep the class
        for (int i = 0; i < 50 && generated.get() != null; i++) {
            System.gc();
            Thread.sleep(20);
        }

        Assertions.assertNull(generated.get());
        Assertions.assertInstanceOf(GeneratedFieldsCopier.class, copierOf(new Sample(1, null), true));
    }

    @Test
    void classOfThousandsOfFieldsIsCopiedByFields() throws Exception {
        Class<?> wide = wideClass(4000);
        // the class is not public, the test sees it in another runtime package
        Constructor<?> constructor = wide.getDeclaredConstructor();
        constructor.setAccessible(true);
        Object original = constructor.newInstance();
        Field last = wide.getField("f3999");
        last.setAccessible(true);
        last.set(original, new ArrayList<>(List.of("value")));

        Object clone = generating().build().clone(original);

        Assertions.assertInstanceOf(FieldsCopier.class, copierOf(original, true));
        Assertions.assertEquals(last.get(original), last.get(clone));
        Assertions.assertNotSame(last.get(original), last.get(clone));
    }

    /**
     * Defines a class with the public reference fields, as many as given: no single method can copy them.
     */
    private static Class<?> wideClass(int fieldCount) {
        String name = "io/github/sugarcubes/cloner/generated/Wide";
        List<FieldSpec> fields = new ArrayList<>();
        for (int k = 0; k < fieldCount; k++) {
            fields.add(new FieldSpec(Modifier.PUBLIC, "f" + k, "Ljava/lang/Object;"));
        }
        MethodSpec constructor = new MethodSpec(Modifier.PUBLIC, "<init>", "()V", code -> {
            code.loadReference(0);
            code.invokeSpecial("java/lang/Object", "<init>", "()V");
            code.returnVoid();
        });
        byte[] bytes = new AsmBytecodeBackend().write(52, name, "java/lang/Object", fields, List.of(constructor));
        return new ClassLoader(GeneratedCopierTest.class.getClassLoader()) {
            Class<?> define() {
                return defineClass(name.replace('/', '.'), bytes, 0, bytes.length);
            }
        }.define();
    }

    /**
     * The constructors set the fields.
     */
    static class ParentWithDefaults {

        List<String> items = new ArrayList<>(List.of("default"));

        Object other = "default";

    }

    static class WithDefaults extends ParentWithDefaults {

        StringBuilder text = new StringBuilder("default");

        WithDefaults self = this;

        final Object[] array = {"default"};

        int number = 5;

    }

    /**
     * A runtime image without the module jdk.unsupported has no other way to create instances.
     */
    @ParameterizedTest
    @EnumSource(CloningMode.class)
    void fieldsSetByTheConstructorOfTheCloneGetTheValuesOfTheOriginal(CloningMode mode) {
        Toolset constructors = Toolsets.builder().allocators().build();
        Assertions.assertInstanceOf(GeneratedFieldsCopier.class, ReflectionCopierProvider.builder(constructors)
            .generatedCopiers(true).build().getCopier(new WithDefaults()));
        for (boolean generated : new boolean[] {true, false}) {
            Cloner cloner = Cloners.builder().mode(mode).toolset(constructors).generatedCopiers(generated).build();
            WithDefaults original = new WithDefaults();
            original.items = null;
            original.other = null;
            original.text = null;
            original.self = null;
            original.array[0] = null;
            original.number = 0;

            WithDefaults clone = cloner.clone(original);

            Assertions.assertNotSame(original, clone);
            Assertions.assertNull(clone.items);
            Assertions.assertNull(clone.other);
            Assertions.assertNull(clone.text);
            Assertions.assertNull(clone.self);
            Assertions.assertNull(clone.array[0]);
            Assertions.assertEquals(0, clone.number);

            WithDefaults withValues = cloner.clone(new WithDefaults());

            Assertions.assertSame(withValues, withValues.self);
            Assertions.assertEquals(List.of("default"), withValues.items);
            Assertions.assertEquals("default", withValues.text.toString());
        }
    }

}
