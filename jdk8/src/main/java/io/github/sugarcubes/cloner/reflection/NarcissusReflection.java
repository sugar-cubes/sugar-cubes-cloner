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
package io.github.sugarcubes.cloner.reflection;

import java.lang.reflect.AccessibleObject;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Member;
import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import io.github.sugarcubes.cloner.spi.Reflection;
import io.github.sugarcubes.cloner.util.ClonerExceptionUtils;
import io.github.sugarcubes.cloner.util.Lazy;
import io.github.toolfactory.narcissus.Narcissus;

/**
 * Reflection on the Narcissus library (JNI): members are found without the filters of the JDK reflection and made
 * accessible by setting their accessible flag directly, so no package is opened and modules are not changed; only the
 * members the cloner uses become accessible. Loading this class needs Narcissus.
 *
 * <p>Fields are those of the JDK reflection, Narcissus adds only the fields which the JDK reflection hides, and a
 * member which the JDK reflection can make accessible, e.g. of an open package, is made accessible by it: on JDK 26+,
 * if the mutation of final fields is denied (JEP 500), the JVM checks a write against the module of the caller, but
 * cannot even read a final field of an object of JNI or whose flag is set directly.</p>
 *
 * @author Maxim Butov
 */
public class NarcissusReflection extends AbstractReflection {

    /**
     * {@code AccessibleObject.override}, the flag {@link AccessibleObject#setAccessible(boolean)} sets; hidden from
     * the JDK reflection since JDK 12.
     */
    private static final Lazy<Field> OVERRIDE = new Lazy<>(
        () -> ClonerExceptionUtils.replaceException(() -> Narcissus.findField(AccessibleObject.class, "override")));

    private final Reflection standard;

    /**
     * Constructor.
     *
     * @param standard reflection which tries to make a member accessible before the flag is set directly
     */
    public NarcissusReflection(Reflection standard) {
        this.standard = standard;
    }

    @Override
    protected Field[] getDeclaredFieldsImpl(Class<?> type) {
        Field[] visible = type.getDeclaredFields();
        Field[] all = Narcissus.getDeclaredFields(type);
        if (visible.length == all.length) {
            return visible;
        }
        Set<String> names = Arrays.stream(visible).map(Field::getName).collect(Collectors.toSet());
        return Stream.concat(Arrays.stream(visible), Arrays.stream(all).filter(field -> !names.contains(field.getName())))
            .toArray(Field[]::new);
    }

    @Override
    protected Method getDeclaredMethodImpl(Class<?> type, String name, Class<?>... parameterTypes)
        throws NoSuchMethodException {
        return Arrays.stream(Narcissus.getDeclaredMethods(type))
            .filter(method -> method.getName().equals(name) && Arrays.equals(method.getParameterTypes(), parameterTypes))
            .findFirst()
            .orElseThrow(() -> new NoSuchMethodException(String.format("No method %s%s in %s.", name,
                Arrays.toString(parameterTypes), type.getName())));
    }

    @Override
    protected <T> Constructor<T> getDeclaredConstructorImpl(Class<T> type, Class<?>... parameterTypes)
        throws NoSuchMethodException {
        return Arrays.stream(Narcissus.getDeclaredConstructors(type))
            .filter(constructor -> Arrays.equals(constructor.getParameterTypes(), parameterTypes))
            .findFirst()
            .orElseThrow(() -> new NoSuchMethodException(String.format("No constructor %s in %s.",
                Arrays.toString(parameterTypes), type.getName())));
    }

    @Override
    protected <T extends AccessibleObject & Member> T makeAccessibleImpl(T member) {
        if (!standard.tryMakeAccessible(member).isPresent()) {
            Narcissus.setBooleanField(member, OVERRIDE.get(), true);
        }
        return member;
    }

    @Override
    protected <T extends AccessibleObject & Member> boolean tryMakeAccessibleImpl(T member) {
        makeAccessibleImpl(member);
        return true;
    }

}
