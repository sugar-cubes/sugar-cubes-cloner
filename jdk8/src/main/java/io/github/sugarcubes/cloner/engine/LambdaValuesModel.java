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
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Modifier;
import java.util.Arrays;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import io.github.sugarcubes.cloner.ClonerException;
import io.github.sugarcubes.cloner.spi.Reflection;
import io.github.sugarcubes.cloner.spi.ValuesModel;
import io.github.sugarcubes.cloner.util.ClonerExceptionUtils;
import io.github.sugarcubes.cloner.util.HotPath;

/**
 * Values model of a capturing lambda: the components are the captured values. The class of a lambda (a hidden class
 * on JDK 15+, a VM anonymous class before) keeps the captured values in the fields {@code arg$1}, {@code arg$2},
 * ... and has a private constructor taking them in this order; a clone is created by this constructor from the copied
 * values, so e.g. a lambda capturing {@code this} gets the clone of {@code this}.
 *
 * @param <T> type of the lambda
 * @author Maxim Butov
 */
@HotPath
final class LambdaValuesModel<T> implements ValuesModel<T> {

    /**
     * Name of a field with a captured value.
     */
    private static final Pattern CAPTURED = Pattern.compile("arg\\$(\\d+)");

    private final Class<T> type;

    private final Field[] fields;

    private final Constructor<T> constructor;

    private LambdaValuesModel(Class<T> type, Field[] fields, Constructor<T> constructor) {
        this.type = type;
        this.fields = fields;
        this.constructor = constructor;
    }

    /**
     * Tells whether instances of the class have state: e.g. a lambda which captures values.
     *
     * @param type class
     * @return {@code true} if the class has instance fields
     */
    static boolean hasState(Class<?> type) {
        return Arrays.stream(type.getDeclaredFields()).anyMatch(field -> !Modifier.isStatic(field.getModifiers()));
    }

    /**
     * Creates the model of a lambda class.
     *
     * @param <T> type
     * @param type class of a lambda
     * @param reflection reflection which makes the fields and the constructor accessible
     * @return model or empty if the class does not look like a lambda class
     * @throws ClonerException if the fields or the constructor cannot be made accessible
     */
    static <T> Optional<LambdaValuesModel<T>> of(Class<T> type, Reflection reflection) {
        if (!type.getName().contains("$$Lambda")) {
            return Optional.empty();
        }
        Field[] fields = Arrays.stream(type.getDeclaredFields())
            .filter(field -> !Modifier.isStatic(field.getModifiers()))
            .toArray(Field[]::new);
        Field[] ordered = new Field[fields.length];
        for (Field field : fields) {
            Matcher matcher = CAPTURED.matcher(field.getName());
            int index = matcher.matches() ? Integer.parseInt(matcher.group(1)) - 1 : -1;
            if (index < 0 || index >= ordered.length || ordered[index] != null) {
                return Optional.empty();
            }
            ordered[index] = field;
        }
        Class<?>[] types = Arrays.stream(ordered).map(Field::getType).toArray(Class<?>[]::new);
        Constructor<T> constructor;
        try {
            constructor = type.getDeclaredConstructor(types);
        }
        catch (NoSuchMethodException e) {
            return Optional.empty();
        }
        Arrays.stream(ordered).forEach(reflection::makeAccessible);
        return Optional.of(new LambdaValuesModel<>(type, ordered, reflection.makeAccessible(constructor)));
    }

    @Override
    public Class<T> getType() {
        return type;
    }

    @Override
    public String nameOf(int index) {
        return fields[index].getName();
    }

    @Override
    public Field fieldOf(int index) {
        return fields[index];
    }

    @Override
    public Object[] read(T object) {
        Object[] values = new Object[fields.length];
        for (int k = 0; k < values.length; k++) {
            Field field = fields[k];
            values[k] = ClonerExceptionUtils.replaceException(() -> field.get(object));
        }
        return values;
    }

    @Override
    public T create(Object[] values) {
        try {
            return constructor.newInstance(values);
        }
        catch (InvocationTargetException e) {
            throw new ClonerException(String.format("Constructor of %s failed.", type.getName()), e.getCause());
        }
        catch (ReflectiveOperationException e) {
            throw new ClonerException(e);
        }
    }

}
