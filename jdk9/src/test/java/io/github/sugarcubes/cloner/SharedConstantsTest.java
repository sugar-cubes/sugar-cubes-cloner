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

import java.lang.reflect.Field;
import java.net.Proxy;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/**
 * Tests of the constants of classes, which clones share.
 *
 * @author Maxim Butov
 */
public class SharedConstantsTest {

    static class Options {

        int retries;

    }

    /**
     * Many constants: their registration takes long enough for other threads to meet the default one.
     */
    static class Preset {

        static final Options[] PRESETS = new Options[5000];

        static {
            for (int k = 0; k < PRESETS.length; k++) {
                PRESETS[k] = new Options();
            }
        }

        static final Options DEFAULT = PRESETS[PRESETS.length - 1];

        Options options = DEFAULT;

    }

    /**
     * Copied by the copier of its annotation.
     */
    @TypeCopier(MoneyCopier.class)
    static final class Money {

        int cents;

    }

    public static final class MoneyCopier implements ObjectCopier<Money> {

        @Override
        public Money copy(Money original, CopyContext context) {
            Money clone = context.register(new Money());
            clone.cents = original.cents;
            return clone;
        }

    }

    static final class Price {

        static final Money ZERO = new Money();

        static final Options DEFAULTS = new Options();

        Money money = ZERO;

        Options options = DEFAULTS;

    }

    static class Base {

        static final Options BASE_DEFAULTS = new Options();

        Options base = BASE_DEFAULTS;

    }

    static class Settings extends Base {

        static final Options DEFAULTS = new Options();

        static final Settings EMPTY = new Settings();

        static final Object[] TABLE = {new Options(), List.of(new Options())};

        static final List<Options> PRESETS = List.of(new Options(), new Options());

        static final Map<String, Options> CACHE = new HashMap<>(Collections.singletonMap("a", new Options()));

        static final List<Options> VIEW = Collections.unmodifiableList(new ArrayList<>(List.of(new Options())));

        Options options = DEFAULTS;

        Object any;

        Settings() {
        }

        Settings(Object any) {
            this.any = any;
        }

    }

    static final class Holder {

        static final Options SHARED = new Options();

        private static final Options HIDDEN = new Options();

        static Options mutable = new Options();

        Options field;

        static Options hidden() {
            return HIDDEN;
        }

    }

    static final class Uninitialized {

        static final Options CONSTANT = new Options();

    }

    static final class UninitializedSingleton {

        private static final Options VALUE = new Options();

        static Options value() {
            return VALUE;
        }

    }

    /**
     * Set by the static initializer of {@link Lazy}: a field of the class itself would initialize it when read.
     */
    private static volatile boolean lazyInitialized;

    /**
     * An outer class which the copying of an object of its nested class must not initialize.
     */
    static final class Lazy {

        static final Item SAMPLE = new Item();

        static {
            lazyInitialized = true;
        }

        static final class Item {

            int value = 1;

        }

    }

    /**
     * An outer class with objects of its nested class in constants, as a class of tests with its fixtures.
     */
    static final class Fixtures {

        static final Order ORDER = new Order();

        static final class Order {

            List<String> lines = new ArrayList<>(List.of("a"));

        }

    }

    /**
     * A subclass of a class of the JDK which compares a sentinel by identity.
     */
    static final class Names extends TreeSet<String> {

        private static final long serialVersionUID = 1L;

    }

    private static Cloner cloner(CloningMode mode) {
        return Cloners.builder().mode(mode).build();
    }

    private static Object cloneAny(Cloner cloner, Object any) {
        return cloner.clone(new Settings(any)).any;
    }

    @ParameterizedTest
    @EnumSource(CloningMode.class)
    void constantsOfTheClassAndSuperclassesAreShared(CloningMode mode) {
        Settings clone = cloner(mode).clone(new Settings());

        Assertions.assertSame(Settings.DEFAULTS, clone.options);
        Assertions.assertSame(Base.BASE_DEFAULTS, clone.base);
    }

    @ParameterizedTest
    @EnumSource(CloningMode.class)
    void otherValuesAreCopied(CloningMode mode) {
        Settings original = new Settings(new Options());
        original.options = new Options();

        Settings clone = cloner(mode).clone(original);

        Assertions.assertNotSame(original.options, clone.options);
        Assertions.assertNotSame(original.any, clone.any);
    }

    @ParameterizedTest
    @EnumSource(CloningMode.class)
    void constantOfTheClassItselfIsShared(CloningMode mode) {
        Assertions.assertSame(Settings.EMPTY, cloneAny(cloner(mode), Settings.EMPTY));
    }

    /**
     * A constant which is a template of new objects.
     */
    static class Template {

        static final Template DEFAULTS = new Template();

        static final Options OPTIONS = new Options();

        final Map<String, Object> values = new HashMap<>();

        Options options = OPTIONS;

        static {
            DEFAULTS.values.put("self", DEFAULTS);
            DEFAULTS.options = OPTIONS;
        }

    }

    @ParameterizedTest
    @EnumSource(CloningMode.class)
    void constantGivenToCloneIsCopied(CloningMode mode) {
        Cloner cloner = cloner(mode);
        // the copiers of the types are chosen by the first copy
        for (int k = 0; k < 2; k++) {
            Template clone = cloner.clone(Template.DEFAULTS);

            Assertions.assertNotSame(Template.DEFAULTS, clone);
            Assertions.assertNotSame(Template.DEFAULTS.values, clone.values);
            Assertions.assertSame(clone, clone.values.get("self"));
            // the other constants are shared
            Assertions.assertSame(Template.OPTIONS, clone.options);
        }
        // not the object given to clone()
        Assertions.assertSame(Template.DEFAULTS, ((Object[]) cloner.clone(new Object[] {new Template(), Template.DEFAULTS}))[1]);
    }

    @ParameterizedTest
    @EnumSource(CloningMode.class)
    void constantGivenToCloneIsSharedIfTheConfigurationNamesIt(CloningMode mode) {
        Assertions.assertSame(Template.DEFAULTS,
            Cloners.builder().mode(mode).constants(Template.class).build().clone(Template.DEFAULTS));
        Assertions.assertSame(Template.DEFAULTS,
            Cloners.builder().mode(mode).singleton(Template.class, "DEFAULTS").build().clone(Template.DEFAULTS));
        Assertions.assertSame(Template.DEFAULTS,
            Cloners.builder().mode(mode).objectAction(Template.DEFAULTS, CopyAction.ORIGINAL).build().clone(Template.DEFAULTS));
        Assertions.assertSame(Proxy.NO_PROXY, cloner(mode).clone(Proxy.NO_PROXY));
    }

    @ParameterizedTest
    @EnumSource(CloningMode.class)
    void tablesOfConstantsAreShared(CloningMode mode) {
        Cloner cloner = cloner(mode);

        Assertions.assertSame(Settings.TABLE, cloneAny(cloner, Settings.TABLE));
        Assertions.assertSame(Settings.TABLE[0], cloneAny(cloner, Settings.TABLE[0]));
        Assertions.assertSame(Settings.TABLE[1], cloneAny(cloner, Settings.TABLE[1]));
        Assertions.assertSame(((List<?>) Settings.TABLE[1]).get(0), cloneAny(cloner, ((List<?>) Settings.TABLE[1]).get(0)));
        Assertions.assertSame(Settings.PRESETS, cloneAny(cloner, Settings.PRESETS));
        Assertions.assertSame(Settings.PRESETS.get(1), cloneAny(cloner, Settings.PRESETS.get(1)));
    }

    @ParameterizedTest
    @EnumSource(CloningMode.class)
    void collectionsWhichMayChangeAreCopied(CloningMode mode) {
        Cloner cloner = cloner(mode);

        Assertions.assertNotSame(Settings.CACHE, cloneAny(cloner, Settings.CACHE));
        Assertions.assertNotSame(Settings.CACHE.get("a"), cloneAny(cloner, Settings.CACHE.get("a")));
        // a view is a constant, the elements of the list behind it are not
        Assertions.assertSame(Settings.VIEW, cloneAny(cloner, Settings.VIEW));
        Assertions.assertNotSame(Settings.VIEW.get(0), cloneAny(cloner, Settings.VIEW.get(0)));
    }

    @ParameterizedTest
    @EnumSource(CloningMode.class)
    void constantsAreSharedEverywhereAfterTheirClass(CloningMode mode) {
        Holder holder = new Holder();
        holder.field = Settings.DEFAULTS;

        Object[] clones = cloner(mode).clone(new Object[] {new Settings(), Settings.DEFAULTS, holder});

        Assertions.assertSame(Settings.DEFAULTS, clones[1]);
        Assertions.assertSame(Settings.DEFAULTS, ((Holder) clones[2]).field);
    }

    @ParameterizedTest
    @EnumSource(value = CloningMode.class, names = {"SEQUENTIAL", "RECURSIVE"})
    void constantMetBeforeItsClassIsCopied(CloningMode mode) {
        Object[] clones = cloner(mode).clone(new Object[] {Settings.DEFAULTS, new Settings()});

        Assertions.assertNotSame(Settings.DEFAULTS, clones[0]);
        // one original, one clone
        Assertions.assertSame(clones[0], ((Settings) clones[1]).options);
    }

    /**
     * A reused cloner chooses the copiers of the types once: the constants are registered in every copy, a constant
     * met before its class is copied in that copy only.
     */
    @ParameterizedTest
    @EnumSource(value = CloningMode.class, names = {"SEQUENTIAL", "RECURSIVE"})
    void reusedClonerRegistersConstantsInEveryCopy(CloningMode mode) {
        Cloner cloner = cloner(mode);
        for (int k = 0; k < 3; k++) {
            Object[] clones = cloner.clone(new Object[] {Settings.DEFAULTS, new Settings()});
            Settings clone = cloner.clone(new Settings());

            Assertions.assertNotSame(Settings.DEFAULTS, clones[0], "copy " + k);
            Assertions.assertSame(clones[0], ((Settings) clones[1]).options, "copy " + k);
            Assertions.assertSame(Settings.DEFAULTS, clone.options, "copy " + k);
            Assertions.assertSame(Base.BASE_DEFAULTS, clone.base, "copy " + k);
        }
    }

    @ParameterizedTest
    @EnumSource(CloningMode.class)
    void outerClassIsNotInitializedByAnObjectOfItsNestedClass(CloningMode mode) {
        Lazy.Item clone = cloner(mode).clone(new Lazy.Item());

        Assertions.assertEquals(1, clone.value);
        Assertions.assertFalse(lazyInitialized);
    }

    @ParameterizedTest
    @EnumSource(CloningMode.class)
    void constantOfTheOuterClassIsCopied(CloningMode mode) {
        Fixtures.Order clone = cloner(mode).clone(Fixtures.ORDER);

        Assertions.assertNotSame(Fixtures.ORDER, clone);
        Assertions.assertNotSame(Fixtures.ORDER.lines, clone.lines);
    }

    @ParameterizedTest
    @EnumSource(CloningMode.class)
    void constantsOfANamedOuterClassAreShared(CloningMode mode) {
        Cloner cloner = Cloners.builder().mode(mode).constants(Fixtures.class).build();

        Assertions.assertSame(Fixtures.ORDER, cloner.clone(Fixtures.ORDER));
    }

    @ParameterizedTest
    @EnumSource(CloningMode.class)
    void constantsOfTheJdkAreSharedWhenSharingIsDisabled(CloningMode mode) {
        Cloner cloner = Cloners.builder().mode(mode).sharedConstants(false).build();
        Names names = new Names();
        names.add("a");

        // the sentinel which a tree set keeps for its elements, the marker of the empty slot of Set.of(x)
        Assertions.assertTrue(cloner.clone(new TreeSet<>(List.of("a"))).remove("a"));
        Assertions.assertTrue(cloner.clone(names).remove("a"));
        Assertions.assertEquals(1, cloner.clone(Set.of(new Options())).size());
        Assertions.assertSame(Proxy.NO_PROXY, cloner.clone(new Object[] {Proxy.NO_PROXY})[0]);
    }

    @ParameterizedTest
    @EnumSource(CloningMode.class)
    void sharingIsDisabled(CloningMode mode) {
        Settings clone = Cloners.builder().mode(mode).sharedConstants(false).build().clone(new Settings());

        Assertions.assertNotSame(Settings.DEFAULTS, clone.options);
        Assertions.assertNotSame(Base.BASE_DEFAULTS, clone.base);
    }

    @ParameterizedTest
    @EnumSource(CloningMode.class)
    void configurationOfTheTypeWins(CloningMode mode) {
        Settings clone = Cloners.builder().mode(mode).typeAction(Options.class, CopyAction.CLEAR).build()
            .clone(new Settings());

        Assertions.assertNull(clone.options);
        Assertions.assertNull(clone.base);
    }

    @ParameterizedTest
    @EnumSource(CloningMode.class)
    void configurationOfTheObjectWins(CloningMode mode) {
        Settings clone = Cloners.builder().mode(mode).objectAction(Settings.DEFAULTS, CopyAction.CLEAR).build()
            .clone(new Settings());

        Assertions.assertNull(clone.options);
        Assertions.assertSame(Base.BASE_DEFAULTS, clone.base);
    }

    @ParameterizedTest
    @EnumSource(CloningMode.class)
    void predefinedCloneWins(CloningMode mode) {
        Options prepared = new Options();

        Settings clone = Cloners.builder().mode(mode).clone(Settings.DEFAULTS, prepared).build().clone(new Settings());

        Assertions.assertSame(prepared, clone.options);
    }

    @ParameterizedTest
    @EnumSource(CloningMode.class)
    void copierOfTheTypeWins(CloningMode mode) {
        Options replacement = new Options();
        Cloner cloner = Cloners.builder().mode(mode)
            .copier(Options.class, (original, context) -> context.register(replacement))
            .build();

        Assertions.assertSame(replacement, cloner.clone(new Settings()).options);
    }

    @ParameterizedTest
    @EnumSource(CloningMode.class)
    void annotatedCopierOfTheTypeWins(CloningMode mode) {
        Price clone = cloner(mode).clone(new Price());

        Assertions.assertNotSame(Price.ZERO, clone.money);
        Assertions.assertSame(Price.DEFAULTS, clone.options);
    }

    @ParameterizedTest
    @EnumSource(CloningMode.class)
    void shallowTypeIsNotShared(CloningMode mode) {
        Settings clone = Cloners.builder().mode(mode).shallow(Options.class).build().clone(new Settings());

        Assertions.assertNotSame(Settings.DEFAULTS, clone.options);
    }

    @ParameterizedTest
    @EnumSource(CloningMode.class)
    void constantsOfNamedClassesAreShared(CloningMode mode) {
        Holder holder = new Holder();
        holder.field = Holder.hidden();
        Cloner cloner = Cloners.builder().mode(mode).constants(Holder.class).build();

        Holder clone = cloner.clone(holder);

        Assertions.assertSame(Holder.hidden(), clone.field);
        Assertions.assertSame(Holder.SHARED, cloneAny(cloner, Holder.SHARED));
        // a static field which is not final is no constant
        Assertions.assertNotSame(Holder.mutable, cloneAny(cloner, Holder.mutable));
    }

    @ParameterizedTest
    @EnumSource(CloningMode.class)
    void valuesOfNamedStaticFieldsAreShared(CloningMode mode) {
        Cloner cloner = Cloners.builder().mode(mode)
            .singleton(Holder.class, "HIDDEN")
            .singleton(Holder.class, "mutable")
            .build();

        Assertions.assertSame(Holder.hidden(), cloneAny(cloner, Holder.hidden()));
        Assertions.assertSame(Holder.mutable, cloneAny(cloner, Holder.mutable));
        Assertions.assertNotSame(Holder.SHARED, cloneAny(cloner, Holder.SHARED));
    }

    @Test
    void namedClassesAreInitialized() {
        // not initialized yet: field adapters read static fields without initializing the class
        Cloner cloner = Cloners.builder()
            .constants(Uninitialized.class)
            .singleton(UninitializedSingleton.class, "VALUE")
            .build();

        Assertions.assertSame(Uninitialized.CONSTANT, cloneAny(cloner, Uninitialized.CONSTANT));
        Assertions.assertSame(UninitializedSingleton.value(), cloneAny(cloner, UninitializedSingleton.value()));
    }

    @Test
    void namedStaticFieldMustExistAndBeStatic() {
        Assertions.assertThrows(ClonerException.class, () -> Cloners.builder().singleton(Holder.class, "missing"));
        Assertions.assertThrows(IllegalArgumentException.class, () -> Cloners.builder().singleton(Holder.class, "field"));
    }

    @Test
    void namedStaticFieldMustNotBeNull() {
        Options saved = Holder.mutable;
        Holder.mutable = null;
        try {
            ReflectionClonerBuilder builder = Cloners.builder().singleton(Holder.class, "mutable");
            Assertions.assertThrows(IllegalArgumentException.class, builder::build);
        }
        finally {
            Holder.mutable = saved;
        }
    }

    @ParameterizedTest
    @EnumSource(value = FieldAccess.class, names = {"UNSAFE", "REFLECTION", "VAR_HANDLE"})
    void toolsetsReadStaticFields(FieldAccess access) throws Exception {
        Field field = Holder.class.getDeclaredField("HIDDEN");
        Toolset toolset = Toolsets.builder().fieldAccess(access).build();

        Object value = toolset.getFieldAdapterFactory().newAdapter(field).orElseThrow(AssertionError::new).getObject(null);

        Assertions.assertSame(Holder.hidden(), value);
    }

    /**
     * A toolset which reads fields by var handles reads the static fields of the JDK too, so its sentinels are
     * shared: the default toolset is such when the JVM denies the memory access of Unsafe.
     */
    @Test
    void sentinelsOfTheJdkAreSharedWithVarHandleFieldAccess() {
        Toolset toolset = Toolsets.builder().fieldAccess(FieldAccess.REFLECTION, FieldAccess.VAR_HANDLE).build();
        Cloner cloner = Cloners.builder().toolset(toolset).build();

        Assertions.assertTrue(cloner.clone(new TreeSet<>(List.of("a"))).remove("a"));
        Assertions.assertEquals(1, cloner.clone(Set.of(new Options())).size());
    }

    @Test
    void parallelThreadsWaitForTheConstants() throws Exception {
        Object[] original = new Object[64];
        for (int k = 0; k < original.length; k++) {
            original[k] = Collections.singletonList(new Preset());
        }
        ExecutorService executor = Executors.newFixedThreadPool(8);
        try {
            Cloner cloner = Cloners.builder().executor(executor).build();
            for (int run = 0; run < 200; run++) {
                Object[] clone = cloner.clone(original);

                for (Object list : clone) {
                    Assertions.assertSame(Preset.DEFAULT, ((Preset) ((List<?>) list).get(0)).options);
                }
            }
        }
        finally {
            executor.shutdown();
        }
    }

}
