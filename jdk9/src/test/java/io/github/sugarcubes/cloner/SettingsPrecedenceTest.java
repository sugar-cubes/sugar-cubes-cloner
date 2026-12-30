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

import java.net.URL;
import java.net.URLClassLoader;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import java.util.function.UnaryOperator;
import java.util.stream.Stream;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * Settings of the builder for one type and for one object: a type gets one of an action, a copier and the shallow
 * mode, whatever the order of the calls; a setting of an object has priority over the setting of its type.
 *
 * @author Maxim Butov
 */
class SettingsPrecedenceTest {

    /**
     * A final class, so an array of it has no elements of other classes.
     */
    static final class Tag {

        final String name;

        Tag(String name) {
            this.name = name;
        }

    }

    static class Holder {

        Object value;

        Tag tag;

        Tag[] tags;

        String text;

        String[] texts;

        List<Object> list = new ArrayList<>();

    }

    static Stream<UnaryOperator<ReflectionClonerBuilder>> typeSettings() {
        return Stream.of(
            builder -> builder.typeAction(Tag.class, CopyAction.ORIGINAL),
            builder -> builder.typeAction(Tag.class, CopyAction.DEFAULT),
            builder -> builder.copier(Tag.class, ObjectCopier.NOOP),
            builder -> builder.shallow(Tag.class),
            builder -> builder.typeAction(Tag.class.getName(), CopyAction.CLEAR));
    }

    @ParameterizedTest
    @MethodSource("typeSettings")
    void typeGetsOneSettingWhateverTheOrder(UnaryOperator<ReflectionClonerBuilder> first) {
        typeSettings().forEach(second -> {
            ReflectionClonerBuilder builder = first.apply(Cloners.builder());
            IllegalArgumentException e = Assertions.assertThrows(IllegalArgumentException.class,
                () -> second.apply(builder));
            Assertions.assertTrue(e.getMessage().contains(Tag.class.getName()), e.getMessage());
        });
    }

    @Test
    void objectGetsOneSettingWhateverTheOrder() {
        Tag tag = new Tag("a");
        List<Consumer<ReflectionClonerBuilder>> settings = List.of(
            builder -> builder.objectAction(tag, CopyAction.CLEAR),
            builder -> builder.clone(tag, new Tag("b")),
            builder -> builder.singleton(tag));
        for (Consumer<ReflectionClonerBuilder> first : settings) {
            for (Consumer<ReflectionClonerBuilder> second : settings) {
                ReflectionClonerBuilder builder = Cloners.builder();
                first.accept(builder);
                Assertions.assertThrows(IllegalArgumentException.class, () -> second.accept(builder));
            }
        }
    }

    private static Holder holder(Tag tag, String text) {
        Holder holder = new Holder();
        holder.value = tag;
        holder.tag = tag;
        holder.tags = new Tag[] {tag, new Tag("other")};
        holder.text = text;
        holder.texts = new String[] {text, "other"};
        holder.list.add(tag);
        holder.list.add(text);
        return holder;
    }

    @ParameterizedTest
    @EnumSource(CloningMode.class)
    void predefinedCloneWinsOverSharedType(CloningMode mode) {
        // not the literal: only this instance has the clone
        String text = new String("text");
        Locale locale = new Locale("xx");
        Holder original = holder(null, text);
        original.value = locale;
        Cloner cloner = Cloners.builder().mode(mode).clone(text, "replaced").clone(locale, Locale.ROOT).build();

        Holder clone = cloner.clone(original);

        Assertions.assertEquals("replaced", clone.text);
        Assertions.assertArrayEquals(new String[] {"replaced", "other"}, clone.texts);
        Assertions.assertEquals("replaced", clone.list.get(1));
        Assertions.assertSame(Locale.ROOT, clone.value);
        Assertions.assertEquals("replaced", cloner.clone(text));
        Assertions.assertEquals("text", cloner.clone("text"));
    }

    @ParameterizedTest
    @EnumSource(CloningMode.class)
    void predefinedCloneWinsOverActionOfType(CloningMode mode) {
        for (CopyAction action : new CopyAction[] {CopyAction.ORIGINAL, CopyAction.CLEAR}) {
            Tag tag = new Tag("a");
            Tag replacement = new Tag("b");
            Holder original = holder(tag, "text");
            Cloner cloner = Cloners.builder().mode(mode).typeAction(Tag.class, action).clone(tag, replacement).build();

            Holder clone = cloner.clone(original);

            Tag other = action == CopyAction.ORIGINAL ? original.tags[1] : null;
            Assertions.assertSame(replacement, clone.value);
            Assertions.assertSame(replacement, clone.tag);
            Assertions.assertArrayEquals(new Tag[] {replacement, other}, clone.tags);
            Assertions.assertSame(replacement, clone.list.get(0));
            Assertions.assertSame(replacement, cloner.clone(tag));
        }
    }

    @ParameterizedTest
    @EnumSource(CloningMode.class)
    void actionOfObjectWinsOverActionOfTypeInArraysToo(CloningMode mode) {
        Tag tag = new Tag("a");
        Holder original = holder(tag, "text");
        Cloner cloner = Cloners.builder().mode(mode)
            .typeAction(Tag.class, CopyAction.ORIGINAL)
            .objectAction(tag, CopyAction.CLEAR)
            .build();

        Holder clone = cloner.clone(original);

        Assertions.assertNull(clone.value);
        Assertions.assertNull(clone.tag);
        Assertions.assertArrayEquals(new Tag[] {null, original.tags[1]}, clone.tags);
        Assertions.assertNull(clone.list.get(0));
    }

    @TypePolicy(CopyAction.ORIGINAL)
    static class SharedByAnnotation {

    }

    static class Base {

        Object value = new Object[] {"a"};

    }

    static class Sub extends Base {

    }

    static class Cached {

        @FieldPolicy(CopyAction.CLEAR)
        Object cached = new Sub();

        Object other = new Sub();

    }

    @ParameterizedTest
    @EnumSource(CloningMode.class)
    void defaultActionOfTypeWinsOverAnnotationAndPredicate(CloningMode mode) {
        Object[] original = {new SharedByAnnotation(), new Sub(), new Base()};
        List<UnaryOperator<ReflectionClonerBuilder>> settings = List.of(
            builder -> builder.typeAction(SharedByAnnotation.class, CopyAction.DEFAULT)
                .typeAction(Sub.class, CopyAction.DEFAULT),
            builder -> builder.typeAction(SharedByAnnotation.class.getName(), CopyAction.DEFAULT)
                .typeAction(Sub.class.getName(), CopyAction.DEFAULT));
        for (UnaryOperator<ReflectionClonerBuilder> setting : settings) {
            Cloner cloner = setting.apply(Cloners.builder().mode(mode))
                .typeAction(Predicates.subclass(Base.class), CopyAction.ORIGINAL)
                .build();

            Object[] clone = cloner.clone(original);

            Assertions.assertNotSame(original[0], clone[0]);
            Assertions.assertSame(SharedByAnnotation.class, clone[0].getClass());
            Assertions.assertNotSame(original[1], clone[1]);
            Assertions.assertNotSame(((Sub) original[1]).value, ((Sub) clone[1]).value);
            Assertions.assertSame(original[2], clone[2]);
        }
    }

    @ParameterizedTest
    @EnumSource(CloningMode.class)
    void defaultActionOfFieldWinsOverAnnotationPredicateAndShallowMode(CloningMode mode) {
        Cached original = new Cached();

        Cached clone = Cloners.builder().mode(mode)
            .fieldAction(Cached.class, "cached", CopyAction.DEFAULT)
            .fieldAction(Cached.class, "other", CopyAction.DEFAULT)
            .fieldAction(field -> field.getDeclaringClass() == Cached.class, CopyAction.CLEAR)
            .build().clone(original);
        Assertions.assertNotNull(clone.cached);
        Assertions.assertNotSame(original.cached, clone.cached);
        Assertions.assertNotNull(clone.other);

        Cached shallow = Cloners.builder().mode(mode)
            .fieldAction(Cached.class, "cached", CopyAction.DEFAULT)
            .shallow(Cached.class)
            .build().clone(original);
        Assertions.assertNotNull(shallow.cached);
        Assertions.assertNotSame(original.cached, shallow.cached);
        Assertions.assertSame(original.other, shallow.other);
    }

    @ParameterizedTest
    @EnumSource(CloningMode.class)
    void defaultActionOfObjectWinsOverSettingsOfItsType(CloningMode mode) {
        for (CopyAction action : new CopyAction[] {CopyAction.ORIGINAL, CopyAction.CLEAR}) {
            Tag tag = new Tag("a");
            SharedByAnnotation annotated = new SharedByAnnotation();
            Holder original = holder(tag, "text");
            original.list.add(annotated);
            Cloner cloner = Cloners.builder().mode(mode)
                .typeAction(Tag.class, action)
                .objectAction(tag, CopyAction.DEFAULT)
                .objectAction(annotated, CopyAction.DEFAULT)
                .build();

            Holder clone = cloner.clone(original);

            Assertions.assertNotNull(clone.tag);
            Assertions.assertNotSame(tag, clone.tag);
            Assertions.assertEquals("a", clone.tag.name);
            Assertions.assertSame(clone.tag, clone.value);
            Assertions.assertSame(clone.tag, clone.tags[0]);
            Assertions.assertSame(action == CopyAction.ORIGINAL ? original.tags[1] : null, clone.tags[1]);
            Assertions.assertNotNull(clone.list.get(2));
            Assertions.assertNotSame(annotated, clone.list.get(2));
        }
    }

    @Test
    void defaultActionOfObjectKeepsTheCopierOfItsType() {
        Tag tag = new Tag("a");
        ObjectCopier<Tag> copier = (original, context) -> context.register(new Tag(original.name + "!"));

        Cloner cloner = Cloners.builder().copier(Tag.class, copier).objectAction(tag, CopyAction.DEFAULT).build();

        Assertions.assertEquals("a!", cloner.clone(tag).name);
    }

    @Test
    void policyWhichReturnsDefaultDoesNotDecide() {
        Tag tag = new Tag("a");
        Holder original = holder(tag, "text");

        Holder clone = Cloners.builder()
            .typePolicy(type -> CopyAction.DEFAULT)
            .objectPolicy(object -> CopyAction.DEFAULT)
            .typeAction(Tag.class, CopyAction.ORIGINAL)
            .build().clone(original);

        Assertions.assertSame(tag, clone.tag);
    }

    @Test
    void predefinedCloneOfOrdinaryObjectSharesCopiersOfDefaults() {
        Tag tag = new Tag("a");
        Tag replacement = new Tag("b");

        Holder clone = Cloners.builder().clone(tag, replacement).build().clone(holder(tag, "text"));

        Assertions.assertSame(replacement, clone.tag);
        Assertions.assertSame(replacement, clone.tags[0]);
        Assertions.assertNotSame(replacement, clone.tags[1]);
    }

    /**
     * Loads the class again, as another plugin with a class of the same name would.
     */
    private static Class<?> loadedAgain(Class<?> type) throws ClassNotFoundException {
        URL[] urls = {type.getProtectionDomain().getCodeSource().getLocation()};
        return new URLClassLoader(urls, null).loadClass(type.getName());
    }

    @Test
    @SuppressWarnings({"unchecked", "rawtypes"})
    void classesOfOneNameFromTwoLoadersAreTwoTypes() throws Exception {
        Class<?> other = loadedAgain(Tag.class);
        Assertions.assertNotSame(Tag.class, other);
        Tag tag = new Tag("a");

        Cloner cloner = Cloners.builder()
            .typeAction(Tag.class, CopyAction.ORIGINAL)
            .typeAction(other, CopyAction.CLEAR)
            .build();

        Assertions.assertSame(tag, cloner.clone(tag));
        // the name is of both
        Assertions.assertThrows(IllegalArgumentException.class, () -> Cloners.builder()
            .typeAction(other, CopyAction.ORIGINAL)
            .typeAction(Tag.class.getName(), CopyAction.CLEAR));
        Assertions.assertThrows(IllegalArgumentException.class, () -> Cloners.builder()
            .typeAction(Tag.class.getName(), CopyAction.CLEAR)
            .copier((Class<Object>) (Class) other, ObjectCopier.NOOP));
    }

}
