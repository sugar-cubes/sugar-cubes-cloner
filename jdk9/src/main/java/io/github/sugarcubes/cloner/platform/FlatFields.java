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
import java.lang.reflect.Field;

/**
 * Methods of {@code jdk.internal.misc.Unsafe} for flat fields, found by reflection: the JDKs which the cloner is
 * compiled with do not have them.
 *
 * @author Maxim Butov
 */
final class FlatFields {

    static final MethodHandle LAYOUT = find("fieldLayout", MethodType.methodType(int.class, Field.class));

    static final MethodHandle GET = find("getFlatValue",
        MethodType.methodType(Object.class, Object.class, long.class, int.class, Class.class));

    static final MethodHandle PUT = find("putFlatValue",
        MethodType.methodType(void.class, Object.class, long.class, int.class, Class.class, Object.class));

    static final boolean SUPPORTED = LAYOUT != null && GET != null && PUT != null;

    private static MethodHandle find(String name, MethodType type) {
        try {
            return MethodHandles.lookup().findVirtual(jdk.internal.misc.Unsafe.class, name, type);
        }
        catch (ReflectiveOperationException e) {
            return null;
        }
    }

    private FlatFields() {
    }

}
