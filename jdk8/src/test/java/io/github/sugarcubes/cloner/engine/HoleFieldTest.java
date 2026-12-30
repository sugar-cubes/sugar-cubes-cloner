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

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.Arrays;
import java.util.Collections;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import io.github.sugarcubes.cloner.ClonerException;
import io.github.sugarcubes.cloner.Toolsets;
import io.github.sugarcubes.cloner.bytecode.AsmBytecodeBackend;
import io.github.sugarcubes.cloner.bytecode.FieldSpec;
import io.github.sugarcubes.cloner.bytecode.MethodSpec;

/**
 * The field of a hole left by a copy constructor is found by its name and descriptor: obfuscators write classes with
 * two fields of one name.
 */
class HoleFieldTest {

    private static final String NAME = "com.acme.Obfuscated";

    private static Class<?> obfuscatedClass() {
        MethodSpec constructor = new MethodSpec(Modifier.PUBLIC, "<init>", "()V", code -> {
            code.loadReference(0);
            code.invokeSpecial("java/lang/Object", "<init>", "()V");
            code.returnVoid();
        });
        byte[] bytes = new AsmBytecodeBackend().write(52, NAME.replace('.', '/'), "java/lang/Object",
            Arrays.asList(new FieldSpec(Modifier.PUBLIC, "a", "J"), new FieldSpec(Modifier.PUBLIC, "a",
                "Ljava/lang/Object;")), Collections.singletonList(constructor));
        return new ClassLoader(HoleFieldTest.class.getClassLoader()) {
            Class<?> define() {
                return defineClass(NAME, bytes, 0, bytes.length);
            }
        }.define();
    }

    @Test
    void fieldIsFoundByItsDescriptor() throws Exception {
        Class<?> type = obfuscatedClass();
        Constructor<?> constructor = type.getDeclaredConstructor();
        constructor.setAccessible(true);
        Object instance = constructor.newInstance();
        ReflectionCopierProvider provider = ReflectionCopierProvider.builder(Toolsets.defaults()).build();

        provider.holeFields().setter(instance, type, "a", "Ljava/lang/Object;").set("value");

        for (Field field : type.getDeclaredFields()) {
            field.setAccessible(true);
            Object expected = field.getType() == long.class ? (Object) 0L : "value";
            Assertions.assertEquals(expected, field.get(instance), field.toString());
        }
        Assertions.assertThrows(ClonerException.class, 
            () -> provider.holeFields().setter(instance, type, "b", "Ljava/lang/Object;"));
    }

}
