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
package io.github.sugarcubes.cloner.opening;

import java.lang.reflect.Constructor;
import java.lang.reflect.Modifier;
import java.net.URL;
import java.net.URLClassLoader;
import java.util.Collections;
import java.util.List;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import io.github.sugarcubes.cloner.Toolsets;
import io.github.sugarcubes.cloner.bytecode.AsmBytecodeBackend;
import io.github.sugarcubes.cloner.bytecode.FieldSpec;
import io.github.sugarcubes.cloner.bytecode.MethodSpec;
import io.github.sugarcubes.cloner.engine.ReflectionCopierProvider;
import io.github.sugarcubes.cloner.generation.GeneratedFieldsCopier;

/**
 * Classes of a class loader which sees the cloner but is not its own (an application server, a web application with
 * the cloner in a shared library) get generated copiers without opened packages: they are in another unnamed module,
 * the hidden class needs the trusted lookup, read by {@code Unsafe}.
 */
class ChildLoaderCopierTest {

    private static final String NAME = "com.acme.child.Item";

    private static final String OBJECT = "java/lang/Object";

    private static final String INIT = "<init>";

    private static final String NO_ARGUMENTS = "()V";

    private static final int JAVA_8 = 52;

    @BeforeAll
    static void noAddOpens() {
        OpeningTesting.assertNoAddOpens();
    }

    /**
     * Class loader of one class, which delegates the others to the class loader of the test.
     */
    private static final class ChildLoader extends URLClassLoader {

        ChildLoader() {
            super(new URL[0], ChildLoaderCopierTest.class.getClassLoader());
        }

        Class<?> define() {
            MethodSpec constructor = new MethodSpec(Modifier.PUBLIC, INIT, NO_ARGUMENTS, code -> {
                code.loadReference(0);
                code.invokeSpecial(OBJECT, INIT, NO_ARGUMENTS);
                code.returnVoid();
            });
            List<FieldSpec> fields = Collections.singletonList(new FieldSpec(Modifier.PUBLIC, "name",
                "Ljava/lang/Object;"));
            byte[] bytes = new AsmBytecodeBackend().write(JAVA_8, NAME.replace('.', '/'), OBJECT, fields,
                Collections.singletonList(constructor));
            return defineClass(NAME, bytes, 0, bytes.length);
        }

    }

    @Test
    void classOfAnotherClassLoaderGetsAGeneratedCopier() throws Exception {
        Class<?> type = new ChildLoader().define();
        // the class is not public
        Constructor<?> constructor = type.getDeclaredConstructor();
        constructor.setAccessible(true);
        Object original = constructor.newInstance();

        ReflectionCopierProvider provider = ReflectionCopierProvider.builder(Toolsets.defaults()).build();

        Assertions.assertNotSame(ChildLoaderCopierTest.class.getClassLoader(), type.getClassLoader());
        Assertions.assertInstanceOf(GeneratedFieldsCopier.class, provider.getCopier(original));
    }

}
