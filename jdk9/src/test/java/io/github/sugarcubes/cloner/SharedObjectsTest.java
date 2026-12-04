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

import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.invoke.MutableCallSite;
import java.lang.invoke.VarHandle;
import java.lang.management.ManagementFactory;
import java.lang.reflect.Field;
import java.nio.file.FileSystems;
import java.security.SecureRandom;
import java.security.Security;
import java.util.ListResourceBundle;
import java.util.Random;
import java.util.ResourceBundle;
import java.util.concurrent.ThreadLocalRandom;
import java.util.logging.Logger;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.slf4j.LoggerFactory;

import io.github.sugarcubes.cloner.platform.JdkPlatform;

/**
 * Objects which are shared by default, though they are not immutable: the objects of the cloner, loggers, singletons
 * of the JVM, generators of secure random numbers.
 */
class SharedObjectsTest {

    /**
     * A service of an application which keeps a cloner, a logger and a generator.
     */
    static class Service {

        String name = "service";
        Cloner cloner;
        Toolset toolset = Toolsets.defaults();
        ObjectCopier<?> copier = ObjectCopier.NOOP;
        Logger julLogger = Logger.getLogger("service");
        System.Logger systemLogger = System.getLogger("service");
        org.slf4j.Logger slf4jLogger = LoggerFactory.getLogger("service");
        SecureRandom secureRandom = new SecureRandom();
        Random random = new Random(42);
        VarHandle varHandle = MethodHandles.arrayElementVarHandle(int[].class);
        Object unsafe;

        Service(Cloner cloner) throws ReflectiveOperationException {
            this.cloner = cloner;
            Field theUnsafe = Class.forName("sun.misc.Unsafe").getDeclaredField("theUnsafe");
            theUnsafe.setAccessible(true);
            unsafe = theUnsafe.get(null);
        }

    }

    @ParameterizedTest
    @EnumSource(CloningMode.class)
    void clonerSharesItself(CloningMode mode) {
        Cloner cloner = Cloners.builder().mode(mode).build();

        Assertions.assertSame(cloner, cloner.clone(cloner));
    }

    @ParameterizedTest
    @EnumSource(CloningMode.class)
    void sharedObjectsOfService(CloningMode mode) throws Exception {
        Cloner cloner = Cloners.builder().mode(mode).build();
        // the service keeps the cloner which clones it
        Service original = new Service(cloner);

        Service clone = cloner.clone(original);

        Assertions.assertNotSame(original, clone);
        Assertions.assertSame(original.cloner, clone.cloner);
        Assertions.assertSame(original.toolset, clone.toolset);
        Assertions.assertSame(original.copier, clone.copier);
        Assertions.assertSame(original.julLogger, clone.julLogger);
        Assertions.assertSame(original.systemLogger, clone.systemLogger);
        Assertions.assertSame(original.slf4jLogger, clone.slf4jLogger);
        Assertions.assertSame(original.secureRandom, clone.secureRandom);
        Assertions.assertSame(original.varHandle, clone.varHandle);
        Assertions.assertSame(original.unsafe, clone.unsafe);
        // a generator of ordinary random numbers is copied with its state
        Assertions.assertNotSame(original.random, clone.random);
        Assertions.assertEquals(original.random.nextLong(), clone.random.nextLong());
    }

    @Test
    void internalUnsafeIsObjectOfJvm() throws ClassNotFoundException {
        Assertions.assertTrue(JdkPlatform.current().typeKinds().isRuntime(Class.forName("jdk.internal.misc.Unsafe")));
    }

    @Test
    void typeActionCopiesSharedType() {
        Random original = new SecureRandom();
        Cloner cloner = Cloners.builder().typeAction(Predicates.subclass(SecureRandom.class), CopyAction.CLEAR).build();

        Object[] clone = cloner.clone(new Object[] {original});

        Assertions.assertNull(clone[0]);
    }

    /**
     * A bundle loaded by {@link ResourceBundle#getBundle(String)}.
     */
    public static class Messages extends ListResourceBundle {

        @Override
        protected Object[][] getContents() {
            return new Object[][] {{"greeting", "hello"}};
        }

    }

    @ParameterizedTest
    @EnumSource(CloningMode.class)
    void resourceBundlesAreShared(CloningMode mode) {
        ResourceBundle bundle = ResourceBundle.getBundle(Messages.class.getName());

        Object[] clone = Cloners.builder().mode(mode).build().clone(new Object[] {bundle});

        Assertions.assertSame(bundle, clone[0]);
    }

    @ParameterizedTest
    @EnumSource(CloningMode.class)
    void singletonsOfJvmAreShared(CloningMode mode) {
        Object[] originals = {FileSystems.getDefault(), FileSystems.getDefault().provider(), String.class.getPackage(),
            new MutableCallSite(MethodType.methodType(String.class)), ThreadLocalRandom.current(),
            Security.getProvider("SUN"), SharedObjectsTest.class.getProtectionDomain(),
            ManagementFactory.getMemoryMXBean()};

        Object[] clones = Cloners.builder().mode(mode).build().clone(originals);

        for (int k = 0; k < originals.length; k++) {
            Assertions.assertSame(originals[k], clones[k], originals[k].getClass().getName());
        }
    }

    @ParameterizedTest
    @EnumSource(CloningMode.class)
    void emptyArraysAreShared(CloningMode mode) {
        Object[] originals = {new int[0], new String[0], new Object[0][0], new int[] {1}, new String[] {"a"}};

        Object[] clones = Cloners.builder().mode(mode).build().clone(originals);

        for (int k = 0; k < 3; k++) {
            Assertions.assertSame(originals[k], clones[k]);
        }
        Assertions.assertNotSame(originals[3], clones[3]);
        Assertions.assertNotSame(originals[4], clones[4]);
    }

}
