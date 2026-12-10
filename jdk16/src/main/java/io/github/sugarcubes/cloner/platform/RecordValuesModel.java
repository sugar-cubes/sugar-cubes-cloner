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

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.RecordComponent;
import java.util.Arrays;

import io.github.sugarcubes.cloner.ClonerException;
import io.github.sugarcubes.cloner.spi.Reflection;
import io.github.sugarcubes.cloner.spi.ValuesModel;
import io.github.sugarcubes.cloner.util.ClonerExceptionUtils;
import io.github.sugarcubes.cloner.util.HotPath;

/**
 * Values model of a record: components are read from their fields, instances are created with the canonical
 * constructor. Not by the accessors, which a record may override to compute or to hide a value: as Java serialization,
 * the clone gets the state of the original. Fields and constructor are made accessible by the reflection, so
 * non-public records work too. A component whose field cannot be made accessible (a record of a package which is not
 * open to the cloner) is read by its accessor, which a public record of an exported package lets everybody call.
 *
 * @param <T> record type
 * @author Maxim Butov
 */
@HotPath("every copied record")
final class RecordValuesModel<T extends Record> implements ValuesModel<T> {

    private final Class<T> type;

    private final String[] names;

    private final Constructor<T> constructor;

    /**
     * Fields of the components: the values, if accessible, and the field actions of the cloner.
     */
    private final Field[] fields;

    /**
     * Accessors of the components whose fields are not accessible, {@code null} for the other components; no array
     * if all fields are accessible, as usual.
     */
    private final Method[] accessors;

    RecordValuesModel(Class<T> type, Reflection reflection) {
        RecordComponent[] components = type.getRecordComponents();
        this.type = type;
        this.names = Arrays.stream(components).map(RecordComponent::getName).toArray(String[]::new);
        Class<?>[] componentTypes = Arrays.stream(components).map(RecordComponent::getType).toArray(Class<?>[]::new);
        this.constructor = reflection.makeAccessible(reflection.getDeclaredConstructor(type, componentTypes));
        this.fields = Arrays.stream(components)
            .map(component -> ClonerExceptionUtils.replaceException(() -> type.getDeclaredField(component.getName())))
            .toArray(Field[]::new);
        Method[] accessors = new Method[components.length];
        boolean byAccessors = false;
        for (int k = 0; k < components.length; k++) {
            if (!reflection.tryMakeAccessible(fields[k]).isPresent()) {
                accessors[k] = reflection.makeAccessible(components[k].getAccessor());
                byAccessors = true;
            }
        }
        this.accessors = byAccessors ? accessors : null;
    }

    @Override
    public Class<T> getType() {
        return type;
    }

    @Override
    public String nameOf(int index) {
        return names[index];
    }

    @Override
    public Field fieldOf(int index) {
        return fields[index];
    }

    @Override
    public Object[] read(T object) {
        Object[] values = new Object[fields.length];
        try {
            if (accessors != null) {
                readByAccessors(object, values);
            }
            else {
                for (int k = 0; k < values.length; k++) {
                    values[k] = fields[k].get(object);
                }
            }
        }
        catch (IllegalAccessException e) {
            throw new ClonerException(e);
        }
        return values;
    }

    /**
     * Reads the components whose fields are not accessible by their accessors, the others from their fields.
     */
    private void readByAccessors(T object, Object[] values) throws IllegalAccessException {
        for (int k = 0; k < values.length; k++) {
            Method accessor = accessors[k];
            try {
                values[k] = accessor != null ? accessor.invoke(object) : fields[k].get(object);
            }
            catch (InvocationTargetException e) {
                throw new ClonerException(String.format("Accessor %s of %s failed.", accessor.getName(),
                    type.getName()), e.getCause());
            }
        }
    }

    @Override
    public T create(Object[] values) {
        try {
            return constructor.newInstance(values);
        }
        catch (InvocationTargetException e) {
            throw new ClonerException(String.format("Canonical constructor of %s failed.", type.getName()), e.getCause());
        }
        catch (ReflectiveOperationException e) {
            throw new ClonerException(e);
        }
    }

}
