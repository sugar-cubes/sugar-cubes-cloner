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
package io.github.sugarcubes.cloner.generation;

import java.lang.invoke.MethodHandle;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Optional;

import io.github.sugarcubes.cloner.ClonerException;
import io.github.sugarcubes.cloner.CopyPolicy;
import io.github.sugarcubes.cloner.TwoPhaseObjectCopier;
import io.github.sugarcubes.cloner.bytecode.AsmBytecodeBackend;
import io.github.sugarcubes.cloner.bytecode.BytecodeBackend;
import io.github.sugarcubes.cloner.platform.ClassDefiner;
import io.github.sugarcubes.cloner.platform.JdkPlatform;
import io.github.sugarcubes.cloner.spi.FieldAdapter;
import io.github.sugarcubes.cloner.spi.FieldsModel;
import io.github.sugarcubes.cloner.spi.InstanceAllocator;
import io.github.sugarcubes.cloner.spi.Reflection;
import io.github.sugarcubes.cloner.util.ClassUtils;
import io.github.sugarcubes.cloner.util.ClonerExceptionUtils;
import io.github.sugarcubes.cloner.util.Lazy;

/**
 * Generates copiers of classes copied by their fields: a class with the private access of the copied
 * class (an anonymous class of {@code sun.misc.Unsafe} on JDK 8-14, a hidden class in its nest on JDK 15+), written by
 * the ClassFile API on JDK 24+ or by ASM if it is on the classpath.
 *
 * @author Maxim Butov
 */
public final class CopierGenerator {

    private static final String ASM_CLASS = "org.objectweb.asm.ClassWriter";

    private static final Lazy<Optional<CopierGenerator>> INSTANCE = new Lazy<>(CopierGenerator::create);

    /**
     * Reflection which makes fields accessible for their setters.
     */
    private static final Lazy<Reflection> REFLECTION = new Lazy<>(
        () -> JdkPlatform.current().lowLevelAccess().reflection());

    private final ClassDefiner definer;

    private final BytecodeBackend backend;

    private CopierGenerator(ClassDefiner definer, BytecodeBackend backend) {
        this.definer = definer;
        this.backend = backend;
    }

    /**
     * Returns the generator if the JDK defines classes with the private access of a host and a backend is available.
     *
     * @return generator
     */
    public static Optional<CopierGenerator> instance() {
        return INSTANCE.get();
    }

    private static Optional<CopierGenerator> create() {
        ClassDefiner definer = JdkPlatform.current().classDefiner();
        if (!definer.isAvailable()) {
            return Optional.empty();
        }
        Optional<BytecodeBackend> backend = definer.classFileBackend();
        // ASM classes are checked by name: loading AsmBytecodeBackend without ASM fails
        if (!backend.isPresent() && ClassUtils.isClassAvailable(ASM_CLASS)) {
            // a named module of the cloner reads ASM on the class path only so
            JdkPlatform.current().lowLevelAccess().read(ClassUtils.classForName(ASM_CLASS));
            backend = Optional.of(new AsmBytecodeBackend());
        }
        return backend.map(writer -> new CopierGenerator(definer, writer));
    }

    /**
     * Returns the bytecode backend.
     *
     * @return backend
     */
    public BytecodeBackend getBackend() {
        return backend;
    }

    /**
     * Generates the copier of the fields declared by the type.
     *
     * @param <T> type
     * @param model fields model of the type
     * @param policy field policy
     * @param parent copier of the super type or {@code null}
     * @param unsafe tells whether the toolset accesses memory by {@code Unsafe}, so the class may be defined with it
     * @return copier, or empty if the type has nothing to copy or the copier cannot be defined, e.g. the class loader
     *     of the type does not see the cloner
     */
    @SuppressWarnings("unchecked")
    public <T> Optional<TwoPhaseObjectCopier<T>> generate(FieldsModel<T> model, CopyPolicy<Field> policy,
        TwoPhaseObjectCopier<? super T> parent, boolean unsafe) {
        CopierPlan plan = new CopierPlan(model, policy, finalSetters(model));
        if (plan.isEmpty()) {
            return Optional.empty();
        }
        Class<T> type = model.getType();
        Optional<MethodHandle> constructor =
            CopierConstructors.get(type, plan.signature(), unsafe, () -> define(type, plan, unsafe));
        if (!constructor.isPresent()) {
            return Optional.empty();
        }
        InstanceAllocator<T> allocator = model.getAllocator().orElseGet(() -> () -> {
            throw new ClonerException(String.format("No instance allocator supports %s.", type.getName()));
        });
        FieldAdapter[] adapters = plan.adapters();
        GeneratedFieldsCopier<T> copier = (GeneratedFieldsCopier<T>) ClonerExceptionUtils.replaceException(
            () -> constructor.get().invoke(allocator, parent, adapters));
        copier.keep(constructor.get(), plan.finalFields());
        return Optional.of(copier);
    }

    /**
     * Tells whether the class loader resolves the super class of the generated classes to the one of the cloner.
     */
    private static boolean seesCloner(ClassLoader loader) {
        try {
            return loader != null && Class.forName(GeneratedFieldsCopier.class.getName(), false, loader)
                == GeneratedFieldsCopier.class;
        }
        catch (ClassNotFoundException | LinkageError e) {
            return false;
        }
    }

    /**
     * Tells how the final fields of the type are written: by method handles from the class data, which compile to
     * plain writes, if the definer supports class data, otherwise by the field adapters. On JDK 26+ a setter of a
     * final field made accessible is a mutation by deep reflection (JEP 500), which the JVM warns about or denies:
     * the setters are those of the {@code Unsafe} field adapters, which the JVM does not check, the other adapters
     * write their fields themselves.
     */
    private CopierPlan.FinalSetters finalSetters(FieldsModel<?> model) {
        if (!definer.supportsClassData()) {
            return CopierPlan.FinalSetters.NONE;
        }
        if (JdkPlatform.current().lowLevelAccess().checksFinalFieldMutation()) {
            return CopierPlan.FinalSetters.UNSAFE;
        }
        return finalsAccessible(model) ? CopierPlan.FinalSetters.UNREFLECTED : CopierPlan.FinalSetters.NONE;
    }

    /**
     * Tells whether the final fields declared by the type can be made accessible, so their setters can be created.
     */
    private static boolean finalsAccessible(FieldsModel<?> model) {
        Reflection reflection = REFLECTION.get();
        return Arrays.stream(model.getFields())
            .filter(field -> Modifier.isFinal(field.getModifiers()))
            .allMatch(field -> reflection.tryMakeAccessible(field).isPresent());
    }

    /**
     * Writes and defines the class of the plan.
     *
     * @return constructor of the class, or empty if it cannot be defined
     */
    private Optional<MethodHandle> define(Class<?> type, CopierPlan plan, boolean unsafe) {
        if (!seesCloner(type.getClassLoader())) {
            // e.g. JDK classes: the generated class could not extend GeneratedFieldsCopier
            return Optional.empty();
        }
        try {
            Optional<byte[]> bytes = new CopierTemplate(plan).write(backend, definer.classVersion());
            if (!bytes.isPresent()) {
                // too many fields: copied by the fields copier
                return Optional.empty();
            }
            List<MethodHandle> setters = plan.setters();
            return Optional.of(definer.defineNestmate(type, bytes.get(), GeneratedFieldsCopier.class,
                CopierTemplate.CONSTRUCTOR_TYPE, setters.isEmpty() ? null : Collections.unmodifiableList(setters),
                unsafe));
        }
        catch (ClonerException | LinkageError | IllegalAccessException e) {
            return Optional.empty();
        }
    }

}
