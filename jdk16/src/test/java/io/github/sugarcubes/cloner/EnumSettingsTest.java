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
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.UnaryOperator;
import java.util.stream.Stream;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;

import io.github.sugarcubes.cloner.generation.CopyConstructors;

/**
 * The constants of enums are values, as primitive values are: always shared. A setting of an enum which says something
 * else fails in the builder, policies and predicates have no effect on enums, the settings of fields apply.
 *
 * @author Maxim Butov
 */
class EnumSettingsTest {

    interface Named {
    }

    /**
     * The first constant is of a class of its own.
     */
    enum Color implements Named {

        RED {
            @Override
            int code() {
                return 1;
            }
        },
        BLUE;

        int code() {
            return 0;
        }

    }

    /**
     * A final class.
     */
    enum Size implements Named {
        SMALL, LARGE
    }

    @TypePolicy(value = CopyAction.CLEAR, applyToSubtypes = true)
    interface Cleared {
    }

    @TypePolicy(CopyAction.CLEAR)
    enum AnnotatedEnum {
        ONE
    }

    enum OfClearedInterface implements Cleared {
        ONE
    }

    static class NullingCopier implements ObjectCopier<Object> {

        @Override
        public Object copy(Object original, CopyContext context) {
            return null;
        }

    }

    @TypeCopier(NullingCopier.class)
    enum WithCopier {
        ONE
    }

    record Pair(Color color, Size size, Object any) {
    }

    static class Holder {

        Color color = Color.RED;

        Size size = Size.SMALL;

        final Size finalSize = Size.SMALL;

        Enum<?> anyEnum = Size.LARGE;

        Object object = Color.RED;

        Named named = Size.SMALL;

        Color[] colors = {Color.RED, Color.BLUE, null};

        Size[] sizes = {Size.SMALL, Size.LARGE};

        Size[][] table = {{Size.SMALL}, null};

        Enum<?>[] enums = {Color.RED, Size.SMALL};

        Object[] objects = {Color.RED, Size.SMALL};

        List<Object> list = new ArrayList<>(List.of(Color.RED, Color.BLUE, Size.SMALL));

        Set<Color> enumSet = EnumSet.allOf(Color.class);

        Set<Object> hashSet = new HashSet<>(List.of(Color.RED, Color.BLUE));

        Map<Color, Object> enumMap = new EnumMap<>(Map.of(Color.RED, Size.SMALL, Color.BLUE, Size.LARGE));

        Map<Object, Object> hashMap = new HashMap<>(Map.of(Color.RED, Size.SMALL, Color.BLUE, Size.LARGE));

        Pair pair = new Pair(Color.RED, Size.SMALL, Color.BLUE);

    }

    /**
     * With a copy constructor as the build tools write it.
     */
    static final class Constructed {

        Color color = Color.RED;

        Size[] sizes = {Size.SMALL};

        Constructed() {
        }

        private Constructed(CopyConstructors marker, Constructed original, CopyContext context) throws Exception {
            super();
            CopyConstructors.register(context, this);
            this.color = (Color) CopyConstructors.copy(context, original.color, this, Constructed.class, "color");
            this.sizes = (Size[]) CopyConstructors.copy(context, original.sizes, this, Constructed.class, "sizes");
        }

    }

    private static void assertKeepsConstants(Cloner cloner, String message) {
        Holder original = new Holder();
        Holder clone = cloner.clone(original);
        Assertions.assertNotSame(original, clone);
        Assertions.assertSame(Color.RED, clone.color, message);
        Assertions.assertSame(Size.SMALL, clone.size, message);
        Assertions.assertSame(Size.SMALL, clone.finalSize, message);
        Assertions.assertSame(Size.LARGE, clone.anyEnum, message);
        Assertions.assertSame(Color.RED, clone.object, message);
        Assertions.assertSame(Size.SMALL, clone.named, message);
        Assertions.assertNotSame(original.colors, clone.colors, message);
        Assertions.assertArrayEquals(original.colors, clone.colors, message);
        Assertions.assertArrayEquals(original.sizes, clone.sizes, message);
        Assertions.assertNotSame(original.table[0], clone.table[0], message);
        Assertions.assertArrayEquals(original.table, clone.table, message);
        Assertions.assertNotSame(original.enums, clone.enums, message);
        Assertions.assertArrayEquals(original.enums, clone.enums, message);
        Assertions.assertArrayEquals(original.objects, clone.objects, message);
        Assertions.assertEquals(original.list, clone.list, message);
        Assertions.assertNotSame(original.enumSet, clone.enumSet, message);
        Assertions.assertEquals(original.enumSet, clone.enumSet, message);
        Assertions.assertEquals(original.hashSet, clone.hashSet, message);
        Assertions.assertEquals(original.enumMap, clone.enumMap, message);
        Assertions.assertEquals(original.hashMap, clone.hashMap, message);
        Assertions.assertEquals(original.pair, clone.pair, message);

        Constructed constructed = cloner.clone(new Constructed());
        Assertions.assertSame(Color.RED, constructed.color, message);
        Assertions.assertArrayEquals(new Size[] {Size.SMALL}, constructed.sizes, message);

        Assertions.assertSame(Color.RED, cloner.clone(Color.RED), message);
        Assertions.assertArrayEquals(new Color[] {Color.RED}, cloner.clone(new Color[] {Color.RED}), message);
    }

    private static boolean isEnum(Object object) {
        return object instanceof Enum;
    }

    static Stream<Arguments> settingsWithoutEffect() {
        List<Arguments> result = new ArrayList<>();
        Map<String, UnaryOperator<ReflectionClonerBuilder>> settings = new HashMap<>();
        settings.put("none", builder -> builder);
        settings.put("predicate", builder -> builder.typeAction(Enum.class::isAssignableFrom, CopyAction.CLEAR));
        settings.put("predicate of the interface",
            builder -> builder.typeAction(Predicates.subclass(Named.class), CopyAction.CLEAR));
        settings.put("type policy",
            builder -> builder.typePolicy(type -> Enum.class.isAssignableFrom(type) ? CopyAction.CLEAR : CopyAction.DEFAULT));
        settings.put("object policy",
            builder -> builder.objectPolicy(object -> isEnum(object) ? CopyAction.CLEAR : CopyAction.DEFAULT));
        settings.put("shares", builder -> builder.typeAction(Color.class, CopyAction.ORIGINAL)
            .typeAction(Size.class, CopyAction.DEFAULT).typeAction(Color.class.getName() + "$1", CopyAction.ORIGINAL)
            .objectAction(Color.RED, CopyAction.ORIGINAL).objectAction(Size.LARGE, CopyAction.DEFAULT)
            .singleton(Color.BLUE).clone(Size.SMALL, Size.SMALL));
        settings.forEach((name, setting) -> {
            for (CloningMode mode : CloningMode.values()) {
                for (boolean generated : new boolean[] {true, false}) {
                    result.add(Arguments.of(name, mode, generated, setting));
                }
            }
        });
        return result.stream();
    }

    @ParameterizedTest(name = "{0} {1} generated={2}")
    @MethodSource("settingsWithoutEffect")
    void constantsAreShared(String name, CloningMode mode, boolean generated,
        UnaryOperator<ReflectionClonerBuilder> setting) {
        ReflectionClonerBuilder builder = Cloners.builder().mode(mode).generatedCopiers(generated);
        assertKeepsConstants(setting.apply(builder).build(), name);
    }

    static Stream<UnaryOperator<ReflectionClonerBuilder>> refusedSettings() {
        ObjectCopier<Color> copier = (original, context) -> context.register(Color.BLUE);
        return Stream.of(
            builder -> builder.clone(Color.RED, Color.BLUE),
            builder -> builder.clone(Color.BLUE, "blue"),
            builder -> builder.objectAction(Color.RED, CopyAction.CLEAR),
            builder -> builder.objectAction(Color.BLUE, CopyAction.CLEAR),
            builder -> builder.typeAction(Color.class, CopyAction.CLEAR),
            builder -> builder.typeAction(Color.RED.getClass(), CopyAction.CLEAR),
            builder -> builder.copier(Color.class, copier),
            builder -> builder.copiers(Map.of(Color.class, copier)),
            builder -> builder.shallow(Color.class));
    }

    @ParameterizedTest
    @MethodSource("refusedSettings")
    void settingWhichDoesNotShareIsRefused(UnaryOperator<ReflectionClonerBuilder> setting) {
        ReflectionClonerBuilder builder = Cloners.builder();
        IllegalArgumentException e =
            Assertions.assertThrows(IllegalArgumentException.class, () -> setting.apply(builder));
        Assertions.assertTrue(e.getMessage().contains(Color.class.getName()), e.getMessage());
        Assertions.assertTrue(e.getMessage().contains("fieldValue()"), e.getMessage());
        // the refused setting leaves no trace
        assertKeepsConstants(builder.build(), "refused");
    }

    @Test
    void enumItselfIsRefusedToo() {
        ReflectionClonerBuilder builder = Cloners.builder();
        Assertions.assertThrows(IllegalArgumentException.class, () -> builder.typeAction(Enum.class, CopyAction.CLEAR));
    }

    @ParameterizedTest
    @EnumSource(CloningMode.class)
    void clearingByNameIsRefusedWhenTheEnumIsMet(CloningMode mode) {
        Cloner cloner = Cloners.builder().mode(mode).typeAction(Size.class.getName(), CopyAction.CLEAR).build();
        for (Object original : new Object[] {new Holder(), new Constructed(), new Object[] {Size.SMALL},
            new Size[] {Size.SMALL}, Size.SMALL, new Pair(null, Size.SMALL, null)}) {
            ClonerException e = Assertions.assertThrows(ClonerException.class, () -> cloner.clone(original));
            Throwable cause = e;
            while (cause.getCause() != null) {
                cause = cause.getCause();
            }
            Assertions.assertInstanceOf(IllegalArgumentException.class, cause);
            Assertions.assertTrue(cause.getMessage().contains(Size.class.getName()), cause.getMessage());
        }
        // a graph without the enum
        Assertions.assertArrayEquals(new Color[] {Color.RED}, cloner.clone(new Color[] {Color.RED}));
    }

    @ParameterizedTest
    @EnumSource(CloningMode.class)
    void annotationsOfEnumsHaveNoEffect(CloningMode mode) {
        Object[] original = {AnnotatedEnum.ONE, OfClearedInterface.ONE, WithCopier.ONE};
        Assertions.assertArrayEquals(original, Cloners.builder().mode(mode).build().clone(original));
    }

    @ParameterizedTest
    @EnumSource(CloningMode.class)
    void settingsOfFieldsApply(CloningMode mode) {
        for (boolean generated : new boolean[] {true, false}) {
            Holder clone = Cloners.builder().mode(mode).generatedCopiers(generated)
                .fieldAction(Holder.class, "color", CopyAction.CLEAR)
                .fieldAction(field -> field.getType() == Size.class, CopyAction.CLEAR)
                .fieldValue(Holder.class, "object", () -> Color.BLUE)
                .fieldAction(Pair.class, "color", CopyAction.CLEAR)
                .fieldValue(Pair.class, "any", () -> Size.LARGE)
                .build().clone(new Holder());
            Assertions.assertNull(clone.color);
            Assertions.assertNull(clone.size);
            Assertions.assertSame(Color.BLUE, clone.object);
            Assertions.assertArrayEquals(new Color[] {Color.RED, Color.BLUE, null}, clone.colors);
            Assertions.assertEquals(new Pair(null, null, Size.LARGE), clone.pair);
        }
    }

    @ParameterizedTest
    @EnumSource(CloningMode.class)
    void constantMayBeTheCloneOfAnotherObject(CloningMode mode) {
        Object marker = new Object();
        Object[] clone = Cloners.builder().mode(mode).clone(marker, Color.RED).build().clone(new Object[] {marker});
        Assertions.assertSame(Color.RED, clone[0]);
    }

}
