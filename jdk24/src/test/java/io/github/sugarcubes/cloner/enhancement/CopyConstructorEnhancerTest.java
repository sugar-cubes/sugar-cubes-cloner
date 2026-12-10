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
package io.github.sugarcubes.cloner.enhancement;

import java.io.IOException;
import java.io.InputStream;
import java.io.ObjectStreamClass;
import java.io.Serializable;
import java.lang.reflect.Constructor;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import io.github.sugarcubes.cloner.CopyContext;
import io.github.sugarcubes.cloner.Cloners;
import io.github.sugarcubes.cloner.bytecode.AsmBytecodeBackend;
import io.github.sugarcubes.cloner.bytecode.BytecodeBackend;
import io.github.sugarcubes.cloner.bytecode.ClassStructure;
import io.github.sugarcubes.cloner.bytecode.FieldSpec;
import io.github.sugarcubes.cloner.bytecode.MethodSpec;
import io.github.sugarcubes.cloner.enhancement.model.Account;
import io.github.sugarcubes.cloner.generation.CopyConstructors;
import io.github.sugarcubes.cloner.platform.JdkPlatform;

/**
 * Copy constructors added by both engines: the ClassFile API of the JVM and ASM read the same structure, compute the
 * same serial versions as {@link ObjectStreamClass}, and add constructors which the cloner uses.
 */
class CopyConstructorEnhancerTest {

    private static final String MODEL = "io/github/sugarcubes/cloner/enhancement/model/";

    private static final List<Class<?>> SAMPLES = Arrays.asList(Account.class, Account.Statement.class,
        sampleClass("Account$Abstract"), sampleClass("Account$Savings"), Comparable.class, Thread.State.class, String.class);

    static Stream<Arguments> engines() {
        return Stream.of(
            Arguments.of("ClassFile API", JdkPlatform.current().classDefiner().classFileBackend().orElseThrow()),
            Arguments.of("ASM", new AsmBytecodeBackend()));
    }

    private static Class<?> sampleClass(String name) {
        try {
            return Class.forName("io.github.sugarcubes.cloner.enhancement.model." + name);
        }
        catch (ClassNotFoundException e) {
            throw new IllegalStateException(e);
        }
    }

    private static byte[] classFile(String internalName) {
        try (InputStream in = ClassLoader.getSystemResourceAsStream(internalName + ".class")) {
            return in.readAllBytes();
        }
        catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    private static byte[] classFile(Class<?> type) {
        return classFile(type.getName().replace('.', '/'));
    }

    @Test
    void namesAreThoseOfTheCloner() {
        Assertions.assertEquals(CopyConstructors.INTERNAL_NAME, CopyConstructorNames.COPY_CONSTRUCTORS);
        Assertions.assertEquals(CopyContext.class.getName().replace('.', '/'), CopyConstructorNames.COPY_CONTEXT);
        Assertions.assertEquals(CopyConstructors.FIELD_COUNT, CopyConstructorNames.FIELD_COUNT);
        Assertions.assertEquals(CopyConstructors.descriptor("com/acme/Order"),
            CopyConstructorNames.descriptor("com/acme/Order"));
    }

    @Test
    void enginesReadTheSameStructure() {
        List<BytecodeBackend> backends = engines().map(arguments -> (BytecodeBackend) arguments.get()[1]).toList();
        for (Class<?> type : SAMPLES) {
            byte[] bytes = classFile(type);
            Assertions.assertEquals(describe(backends.get(0).read(bytes)), describe(backends.get(1).read(bytes)),
                type.getName());
        }
    }

    private static String describe(ClassStructure structure) {
        return String.join("\n", "version " + structure.getMajorVersion(), "access " + structure.getAccess(),
            structure.getName(), String.valueOf(structure.getSuperName()), structure.getInterfaces().toString(),
            members(structure.getFields()), members(structure.getMethods()),
            structure.getInnerClasses().stream()
                .map(inner -> inner.getName() + " " + inner.getOuterName() + " " + inner.getAccess())
                .collect(Collectors.joining(", ")),
            String.valueOf(structure.getAnnotation("Lkotlin/Metadata;")));
    }

    private static String members(List<ClassStructure.Member> members) {
        return members.stream()
            .map(member -> member.getAccess() + " " + member.getName() + " " + member.getDescriptor())
            .collect(Collectors.joining(", "));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("engines")
    void serialVersionsAreThoseOfObjectStreamClass(String name, BytecodeBackend backend) {
        for (Class<?> type : SAMPLES) {
            ClassStructure structure = backend.read(classFile(type));
            if (type.isInterface() || type.isEnum() || !Serializable.class.isAssignableFrom(type)
                || ClassInfo.of(structure).getSerialVersion() == ClassInfo.SerialVersion.DECLARED) {
                // ObjectStreamClass gives 0 or the declared value for them
                continue;
            }
            Assertions.assertEquals(ObjectStreamClass.lookup(type).getSerialVersionUID(),
                SerialVersionUid.compute(structure), type.getName());
        }
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("engines")
    void enhancedClassesAreClonedByCopyConstructors(String name, BytecodeBackend backend) throws Exception {
        EnhancingLoader loader = new EnhancingLoader(backend);
        Class<?> savings = loader.loadClass(sampleClass("Account$Savings").getName());
        Class<?> account = savings.getSuperclass();

        for (Class<?> type : Arrays.asList(account, savings)) {
            Assertions.assertTrue(Arrays.stream(type.getDeclaredConstructors()).anyMatch(
                constructor -> constructor.isSynthetic() && constructor.getParameterCount() == 3), type.getName());
            // the protected constructor keeps the serial version of the original class
            Assertions.assertEquals(ObjectStreamClass.lookup(sampleClass(type.getSimpleName().equals("Savings")
                ? "Account$Savings" : "Account")).getSerialVersionUID(),
                ObjectStreamClass.lookup(type).getSerialVersionUID(), type.getName());
        }
        Constructor<?> constructor = savings.getConstructor(String.class);
        Object original = constructor.newInstance("ann");
        account.getMethod("deposit", long.class).invoke(original, 5L);

        Object clone = Cloners.builder().copyConstructors(true).build().clone(original);

        Assertions.assertNotSame(original, clone);
        Assertions.assertSame(savings, clone.getClass());
        Assertions.assertEquals("ann", account.getMethod("getOwner").invoke(clone));
        Assertions.assertEquals(5L, account.getMethod("getBalance").invoke(clone));
        Assertions.assertTrue(Modifier.isProtected(CopyConstructors.find(account).orElseThrow().getModifiers()));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("engines")
    void classesOfThousandsOfFieldsAreSkipped(String name, BytecodeBackend backend) {
        // every class which the bound of the code length accepts is written by the engine, up to the first refused
        int fieldCount = 1000;
        CopyConstructorEnhancer.Result result = enhanceWide(backend, fieldCount);
        while (result.getStatus() == CopyConstructorEnhancer.Status.ENHANCED) {
            fieldCount += 100;
            result = enhanceWide(backend, fieldCount);
        }

        Assertions.assertEquals(CopyConstructorEnhancer.Status.SKIPPED, result.getStatus());
        Assertions.assertTrue(result.getProblem().startsWith("too many fields"), result.getProblem());
        // the bound is not far below the limit of the class file: about 2500 reference fields fit a method
        Assertions.assertTrue(fieldCount > 1500, String.valueOf(fieldCount));
    }

    /**
     * Enhances a class with the reference fields, as many as given.
     */
    private static CopyConstructorEnhancer.Result enhanceWide(BytecodeBackend backend, int fieldCount) {
        String wide = "p/Wide";
        List<FieldSpec> fields = new ArrayList<>();
        for (int k = 0; k < fieldCount; k++) {
            fields.add(new FieldSpec(Modifier.PUBLIC, "f" + k, "Ljava/lang/Object;"));
        }
        MethodSpec constructor = new MethodSpec(Modifier.PUBLIC, "<init>", "()V", code -> {
            code.loadReference(0);
            code.invokeSpecial(ClassHierarchy.OBJECT, "<init>", "()V");
            code.returnVoid();
        });
        byte[] bytes = backend.write(52, wide, ClassHierarchy.OBJECT, fields, List.of(constructor));
        ClassHierarchy hierarchy = new ClassHierarchy(ClassMasks.of(List.of("p.**"))) {
            @Override
            protected ClassInfo find(String internalName) {
                return wide.equals(internalName) ? ClassInfo.read(bytes, backend) : null;
            }

            @Override
            protected boolean isLocal(String internalName) {
                return wide.equals(internalName);
            }
        };
        return CopyConstructorEnhancer.enhance(bytes, hierarchy, backend);
    }

    /**
     * Defines the classes of the model enhanced by the engine, the other classes come from the system class loader.
     */
    private static final class EnhancingLoader extends ClassLoader {

        private final BytecodeBackend backend;

        private final ClassHierarchy hierarchy;

        EnhancingLoader(BytecodeBackend backend) {
            super(ClassLoader.getSystemClassLoader());
            this.backend = backend;
            this.hierarchy = new ClassHierarchy(ClassMasks.of(List.of("io.github.sugarcubes.cloner.enhancement.model.**"))) {
                private final Map<String, ClassInfo> cache = new HashMap<>();

                @Override
                protected ClassInfo find(String name) {
                    return cache.computeIfAbsent(name, key -> {
                        try (InputStream in = ClassLoader.getSystemResourceAsStream(key + ".class")) {
                            return in == null ? null : ClassInfo.read(in.readAllBytes(), backend);
                        }
                        catch (IOException e) {
                            throw new IllegalStateException(e);
                        }
                    });
                }

                @Override
                protected boolean isLocal(String name) {
                    return name.startsWith(MODEL);
                }
            };
        }

        @Override
        protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
            String internalName = name.replace('.', '/');
            if (!internalName.startsWith(MODEL)) {
                return super.loadClass(name, resolve);
            }
            synchronized (getClassLoadingLock(name)) {
                Class<?> type = findLoadedClass(name);
                if (type == null) {
                    CopyConstructorEnhancer.Result result = CopyConstructorEnhancer.enhance(classFile(internalName),
                        hierarchy, backend);
                    byte[] bytes = result.getBytes();
                    type = defineClass(name, bytes, 0, bytes.length);
                }
                return type;
            }
        }

    }

}
