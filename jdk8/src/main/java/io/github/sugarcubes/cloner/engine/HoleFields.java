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

import java.lang.invoke.MethodType;
import java.lang.reflect.Field;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

import io.github.sugarcubes.cloner.ClonerException;
import io.github.sugarcubes.cloner.CopyContext.CloneSetter;
import io.github.sugarcubes.cloner.spi.FieldAdapter;
import io.github.sugarcubes.cloner.spi.FieldAdapterFactory;
import io.github.sugarcubes.cloner.util.CloneChecks;
import io.github.sugarcubes.cloner.util.TypeCache;

/**
 * Adapters of the fields which the holes of copy constructors write later, see
 * {@link io.github.sugarcubes.cloner.generation.CopyConstructors}: a field is found by its name and, if the copy
 * constructor tells it, by its descriptor, since a class may have two fields of one name (written by obfuscators).
 *
 * @author Maxim Butov
 */
public final class HoleFields {

    private final FieldAdapterFactory adapters;

    /**
     * Adapters by the declaring classes.
     */
    private final TypeCache<Map<Field, FieldAdapter>> cache;

    /**
     * Creates the adapters.
     *
     * @param adapters field adapters of the toolset
     * @param caches where the adapters are cached
     */
    HoleFields(FieldAdapterFactory adapters, TypeCache.Kind caches) {
        this.adapters = adapters;
        this.cache = caches.create(type -> new ConcurrentHashMap<>());
    }

    /**
     * Returns the setter of the field of the object.
     *
     * @param target object
     * @param declaringClass class declaring the field
     * @param name name of the field
     * @param descriptor descriptor of the type of the field, {@code null} if not known
     * @return setter, checks that the clone fits the field
     * @throws ClonerException if there is no such field or it cannot be written
     */
    CloneSetter<Object> setter(Object target, Class<?> declaringClass, String name, String descriptor) {
        Field declared = find(declaringClass, name, descriptor);
        FieldAdapter adapter = cache.get(declaringClass).computeIfAbsent(declared, this::newAdapter);
        return clone -> {
            CloneChecks.checkType(declared, clone);
            adapter.setObject(target, clone);
        };
    }

    /**
     * Returns the adapter which reads the field, for the message of a failure.
     *
     * @param field field
     * @return adapter or empty if the toolset has no access to the field
     */
    Optional<FieldAdapter> reader(Field field) {
        return adapters.newAdapter(field);
    }

    private FieldAdapter newAdapter(Field field) {
        return adapters.newAdapter(field)
            .orElseThrow(() -> new ClonerException(String.format("Cannot write field %s of a reference cycle: use a "
                + "toolset with Unsafe field access, if the JVM allows the memory access of Unsafe.", field)));
    }

    private static Field find(Class<?> declaringClass, String name, String descriptor) {
        for (Field field : declaringClass.getDeclaredFields()) {
            if (field.getName().equals(name) && (descriptor == null || descriptor.equals(descriptorOf(field)))) {
                return field;
            }
        }
        throw new ClonerException(String.format("No field %s%s in %s: was the class changed after its copy "
            + "constructor was added, e.g. by an obfuscator?", name, descriptor != null ? " " + descriptor : "",
            declaringClass.getName()));
    }

    private static String descriptorOf(Field field) {
        // "()" and the descriptor of the return type
        return MethodType.methodType(field.getType()).toMethodDescriptorString().substring(2);
    }

}
