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
package io.github.sugarcubes.cloner.fields;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Optional;

import io.github.sugarcubes.cloner.spi.FieldAdapter;
import io.github.sugarcubes.cloner.spi.FieldAdapterFactory;
import io.github.sugarcubes.cloner.util.Checks;

/**
 * Field adapter factory which uses for every field the first factory able to access it, e.g. reflection, then Unsafe
 * for fields in packages not opened to the cloner. An adapter by reflection which the JVM will not let write a final
 * field is used only if the next factories have none: it still reads the field, and explains the refused write.
 *
 * @author Maxim Butov
 */
public final class CompoundFieldAdapterFactory implements FieldAdapterFactory {

    private final List<FieldAdapterFactory> factories;

    private final boolean checksFinalFields;

    /**
     * Creates the factory for a JVM which does not check the mutation of final fields.
     *
     * @param factories field adapter factories in order of preference
     */
    public CompoundFieldAdapterFactory(List<FieldAdapterFactory> factories) {
        this(factories, false);
    }

    /**
     * Creates the factory.
     *
     * @param factories field adapter factories in order of preference
     * @param checksFinalFields whether the JVM checks the mutation of final fields by reflection (JDK 26+)
     */
    public CompoundFieldAdapterFactory(List<FieldAdapterFactory> factories, boolean checksFinalFields) {
        Checks.illegalArg(factories.isEmpty(), "Must be at least one field adapter factory.");
        this.checksFinalFields = checksFinalFields;
        this.factories = new ArrayList<>(factories);
    }

    @Override
    public Optional<FieldAdapter> newAdapter(Field field) {
        Optional<FieldAdapter> readOnly = Optional.empty();
        for (Iterator<FieldAdapterFactory> iterator = factories.iterator(); iterator.hasNext(); ) {
            Optional<FieldAdapter> adapter = iterator.next().newAdapter(field);
            if (adapter.isPresent()) {
                // without a next factory it does not matter, and the check makes some JVMs warn
                if (!checksFinalFields || !iterator.hasNext() || !isWriteDenied(adapter.get())) {
                    return adapter;
                }
                readOnly = adapter;
            }
        }
        return readOnly;
    }

    private static boolean isWriteDenied(FieldAdapter adapter) {
        return adapter instanceof ReflectionFieldAdapterImpl && ((ReflectionFieldAdapterImpl) adapter).isWriteDenied();
    }

}
