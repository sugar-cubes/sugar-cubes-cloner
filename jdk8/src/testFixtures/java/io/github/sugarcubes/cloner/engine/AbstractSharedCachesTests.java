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
package io.github.sugarcubes.cloner.engine;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.ForkJoinPool;
import java.util.function.Supplier;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import io.github.sugarcubes.cloner.Cloner;
import io.github.sugarcubes.cloner.Cloners;
import io.github.sugarcubes.cloner.CloningMode;
import io.github.sugarcubes.cloner.CopyAction;
import io.github.sugarcubes.cloner.ObjectCopier;
import io.github.sugarcubes.cloner.Toolsets;
import io.github.sugarcubes.cloner.engine.model.Unloadable;
import io.github.sugarcubes.cloner.generation.CopierGenerator;
import io.github.sugarcubes.cloner.generation.GeneratedFieldsCopier;
import io.github.sugarcubes.cloner.spi.InstanceAllocatorFactory;

/**
 * Tests of the caches shared by cloners: the cloners which copy by default share their copiers, kept in the classes,
 * the default toolset is one per JVM with its allocators, and the shared caches keep no class loader. Run by the
 * modules of the JDK versions which define the generated copiers differently: anonymous classes of {@code Unsafe}
 * before JDK 15, hidden classes since.
 *
 * @author Maxim Butov
 */
public abstract class AbstractSharedCachesTests {

    /**
     * Cloners reused for many copies and kept while the class loader of the copied class must be unloaded: between the
     * copies their tables of types keep no class.
     */
    private static final List<Cloner> REUSED = reusedCloners();

    static class Bean {

        private String name = "bean";

        private List<Integer> values = new ArrayList<>(Arrays.asList(1, 2));

    }

    static class Holder {

        private static final StringBuilder CONSTANT = new StringBuilder("constant");

        private StringBuilder constant = CONSTANT;

    }

    private static CopierProvider provider(Cloner cloner) {
        return ((ClonerImpl) cloner).copierProvider();
    }

    @Test
    void defaultClonersShareCopiers() {
        Bean bean = new Bean();
        List<Supplier<Cloner>> cloners = Arrays.asList(
            Cloners::defaults,
            () -> Cloners.builder().build(),
            () -> Cloners.builder().mode(CloningMode.RECURSIVE).build(),
            () -> Cloners.builder().mode(CloningMode.PARALLEL).build(),
            () -> Cloners.builder().executor(ForkJoinPool.commonPool()).build(),
            () -> Cloners.builder().toolset(Toolsets.defaults()).build(),
            () -> Cloners.builder().clone(bean, bean).constants(Holder.class).build());
        CopierProvider shared = provider(Cloners.defaults());
        ObjectCopier<Bean> copier = shared.getCopier(bean);
        for (Supplier<Cloner> cloner : cloners) {
            CopierProvider provider = provider(cloner.get());
            Assertions.assertSame(shared, provider);
            Assertions.assertSame(copier, provider.getCopier(new Bean()));
        }
    }

    @Test
    void defaultClonersShareConstants() {
        Object[] constants = provider(Cloners.defaults()).constantsOf(Holder.class);
        Assertions.assertEquals(1, constants.length);
        Assertions.assertSame(constants, provider(Cloners.builder().build()).constantsOf(Holder.class));
    }

    @Test
    void configuredClonersHaveTheirOwnCopiers() {
        Bean bean = new Bean();
        List<Supplier<Cloner>> cloners = Arrays.asList(
            () -> Cloners.builder().typeAction(Holder.class, CopyAction.ORIGINAL).build(),
            () -> Cloners.builder().fieldAction(Bean.class, "values", CopyAction.CLEAR).build(),
            () -> Cloners.builder().fieldValue(Bean.class, "values", ArrayList::new).build(),
            () -> Cloners.builder().objectAction(bean, CopyAction.ORIGINAL).build(),
            () -> Cloners.builder().copier(Holder.class, ObjectCopier.NOOP).build(),
            () -> Cloners.builder().shallow(Bean.class).build(),
            () -> Cloners.builder().generatedCopiers(false).build(),
            () -> Cloners.builder().copyConstructors(false).build(),
            () -> Cloners.builder().sharedConstants(false).build(),
            () -> Cloners.builder().toolset(Toolsets.conservative()).build());
        CopierProvider shared = provider(Cloners.defaults());
        ObjectCopier<Bean> copier = shared.getCopier(bean);
        for (Supplier<Cloner> supplier : cloners) {
            Cloner cloner = supplier.get();
            CopierProvider provider = provider(cloner);
            Assertions.assertNotSame(shared, provider);
            Assertions.assertNotSame(provider, provider(supplier.get()));
            Assertions.assertNotSame(copier, provider.getCopier(new Bean()));
            Assertions.assertNotNull(cloner.clone(bean));
        }
    }

    @Test
    void defaultToolsetIsShared() {
        Assertions.assertSame(Toolsets.defaults(), Toolsets.defaults());
        InstanceAllocatorFactory allocators = Toolsets.defaults().getAllocatorFactory();
        Assertions.assertSame(allocators.newAllocator(Bean.class).get(), allocators.newAllocator(Bean.class).get());
    }

    @Test
    void sharedCachesKeepNoClassLoader() throws Exception {
        WeakReference<ClassLoader> loader = cloneInOwnLoader();
        for (int k = 0; k < 100 && loader.get() != null; k++) {
            System.gc();
            Thread.sleep(20);
        }
        Assertions.assertNull(loader.get(), "the class loader is kept");
    }

    /**
     * Clones an object of a class of its own class loader, in every mode by the default cloners, and returns the
     * loader.
     */
    private static WeakReference<ClassLoader> cloneInOwnLoader() throws Exception {
        ClassLoader loader = new OwnLoader(AbstractSharedCachesTests.class.getClassLoader(), Unloadable.class.getName());
        Class<?> type = loader.loadClass(Unloadable.class.getName());
        Assertions.assertNotSame(Unloadable.class, type);
        Object original = type.getDeclaredConstructor().newInstance();
        // the generated copier is a class of the loader as well
        Assertions.assertEquals(CopierGenerator.instance().isPresent(),
            provider(Cloners.defaults()).getCopier(original) instanceof GeneratedFieldsCopier);
        for (CloningMode mode : CloningMode.values()) {
            Object clone = Cloners.builder().mode(mode).build().clone(original);
            Assertions.assertNotSame(original, clone);
            Assertions.assertSame(type, clone.getClass());
        }
        for (Cloner cloner : REUSED) {
            for (int k = 0; k < 2; k++) {
                Assertions.assertSame(type, cloner.clone(original).getClass());
            }
        }
        Assertions.assertNotEquals(0, provider(Cloners.defaults()).constantsOf(type).length);
        return new WeakReference<>(loader);
    }

    private static List<Cloner> reusedCloners() {
        List<Cloner> cloners = new ArrayList<>();
        for (CloningMode mode : CloningMode.values()) {
            cloners.add(Cloners.builder().mode(mode).build());
        }
        return cloners;
    }

    /**
     * Defines the named class by itself from the class file of the parent, delegates the others.
     */
    private static final class OwnLoader extends ClassLoader {

        private final String name;

        OwnLoader(ClassLoader parent, String name) {
            super(parent);
            this.name = name;
        }

        @Override
        protected Class<?> loadClass(String className, boolean resolve) throws ClassNotFoundException {
            if (!className.equals(name)) {
                return super.loadClass(className, resolve);
            }
            synchronized (getClassLoadingLock(className)) {
                Class<?> loaded = findLoadedClass(className);
                if (loaded != null) {
                    return loaded;
                }
                try (InputStream in = getParent().getResourceAsStream(className.replace('.', '/') + ".class")) {
                    if (in == null) {
                        throw new ClassNotFoundException(className);
                    }
                    byte[] bytes = readAll(in);
                    return defineClass(className, bytes, 0, bytes.length);
                }
                catch (IOException e) {
                    throw new ClassNotFoundException(className, e);
                }
            }
        }

        private static byte[] readAll(InputStream in) throws IOException {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buffer = new byte[8192];
            for (int read = in.read(buffer); read > 0; read = in.read(buffer)) {
                out.write(buffer, 0, read);
            }
            return out.toByteArray();
        }

    }

}
