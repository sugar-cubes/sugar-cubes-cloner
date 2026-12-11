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
package io.github.sugarcubes.cloner.platform;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.List;
import java.util.Optional;

import io.github.sugarcubes.cloner.ClonerException;
import io.github.sugarcubes.cloner.bytecode.BytecodeBackend;
import io.github.sugarcubes.cloner.util.Checks;
import io.github.sugarcubes.cloner.util.ClonerExceptionUtils;
import io.github.sugarcubes.cloner.util.Lazy;

/**
 * {@link ClassDefiner} of JDK 15+: hidden classes in the nest of the host.
 *
 * @author Maxim Butov
 */
class ClassDefiner15 implements ClassDefiner {

    private static final int JAVA_15_CLASS_VERSION = 59;

    @Override
    public boolean isAvailable() {
        return true;
    }

    @Override
    public int classVersion() {
        return JAVA_15_CLASS_VERSION;
    }

    @Override
    public boolean supportsClassData() {
        return false;
    }

    /**
     * Defines a hidden class in the nest of the host.
     */
    @Override
    public MethodHandle defineNestmate(Class<?> host, byte[] bytes, Class<?> support, MethodType constructor,
        List<?> classData, boolean unsafe) {
        JdkPlatform.current().lowLevelAccess().export(support, host);
        return ClonerExceptionUtils.replaceException(() -> {
            MethodHandles.Lookup access = fullAccess(host, unsafe);
            read(access, support.getModule());
            MethodHandles.Lookup lookup = defineHidden(access, bytes, classData);
            return lookup.findConstructor(lookup.lookupClass(), constructor);
        });
    }

    /**
     * Defines the hidden class in the nest of the lookup class.
     *
     * @param host lookup with full access to the host
     * @param bytes class file
     * @param classData class data or {@code null}
     * @return lookup of the hidden class
     * @throws IllegalAccessException if the class cannot be defined
     */
    MethodHandles.Lookup defineHidden(MethodHandles.Lookup host, byte[] bytes, List<?> classData)
        throws IllegalAccessException {
        Checks.illegalArg(classData != null, "Class data needs JDK 16+.");
        return host.defineHiddenClass(bytes, true, MethodHandles.Lookup.ClassOption.NESTMATE);
    }

    /**
     * The trusted lookup read by reflection, once: it needs {@code java.base/java.lang.invoke} opened to the cloner.
     */
    private final Lazy<Optional<MethodHandles.Lookup>> trustedByReflection =
        new Lazy<>(ClassDefiner15::trustedLookupByReflection);

    /**
     * The trusted lookup read by {@code Unsafe}, once: it needs no opened packages, the JVM warns about the access to
     * memory since JDK 24.
     */
    private final Lazy<Optional<MethodHandles.Lookup>> trustedByUnsafe =
        new Lazy<>(ClassDefiner15::trustedLookupByUnsafe);

    /**
     * Returns the trusted lookup: by reflection, else by {@code Unsafe} if the toolset uses it.
     */
    private Optional<MethodHandles.Lookup> trustedLookup(boolean unsafe) {
        Optional<MethodHandles.Lookup> byReflection = trustedByReflection.get();
        return byReflection.isPresent() || !unsafe ? byReflection : trustedByUnsafe.get();
    }

    private static Optional<MethodHandles.Lookup> trustedLookupByUnsafe() {
        try {
            return Optional.of(TrustedLookup.byUnsafe(JdkPlatform.current().lowLevelAccess().unsafeBridge()));
        }
        catch (ClonerException | LinkageError e) {
            // no Unsafe, or its memory access denied
            return Optional.empty();
        }
    }

    private static Optional<MethodHandles.Lookup> trustedLookupByReflection() {
        try {
            return Optional.of(TrustedLookup.byReflection());
        }
        catch (LinkageError e) {
            // java.lang.invoke is not opened to the cloner
            return Optional.empty();
        }
    }

    /**
     * Lookup with full access to the host: a private one if the host is in the module of the cloner (both on the
     * classpath), otherwise the trusted lookup if it is available. A class of another module needs the trusted
     * lookup: a private lookup in it has no access of its module, and the module of the cloner may not even read
     * that module. Such are the classes of named modules, of the classpath if the cloner is a named module, and of
     * another class loader, which has an unnamed module of its own.
     */
    private MethodHandles.Lookup fullAccess(Class<?> host, boolean unsafe) throws IllegalAccessException {
        if (host.getModule() == ClassDefiner15.class.getModule()) {
            return MethodHandles.privateLookupIn(host, MethodHandles.lookup());
        }
        Optional<MethodHandles.Lookup> trustedLookup = trustedLookup(unsafe);
        if (!trustedLookup.isPresent()) {
            throw new IllegalAccessException(String.format("No full access to %s: open java.base/java.lang.invoke "
                + "to the cloner or use a toolset with Unsafe.", host.getName()));
        }
        return trustedLookup.get().in(host);
    }

    /**
     * Makes the module of the lookup class read the module of the cloner, whose class the defined one extends: a
     * module of classes which are cloned need not require the cloner. A module updates itself only: the method is
     * called as the lookup class.
     *
     * @param access lookup with full access to a class
     * @param cloner module of the cloner
     * @throws Throwable if the module cannot be updated
     */
    private static void read(MethodHandles.Lookup access, Module cloner) throws Throwable {
        Module module = access.lookupClass().getModule();
        if (!module.canRead(cloner)) {
            access.findVirtual(Module.class, "addReads", MethodType.methodType(Module.class, Module.class))
                .invoke(module, cloner);
        }
    }

    @Override
    public Optional<BytecodeBackend> classFileBackend() {
        return Optional.empty();
    }

}
