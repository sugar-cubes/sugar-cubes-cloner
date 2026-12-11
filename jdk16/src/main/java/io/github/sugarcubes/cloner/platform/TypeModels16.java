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

import java.util.Arrays;
import java.util.List;
import java.util.Optional;

import io.github.sugarcubes.cloner.spi.Reflection;
import io.github.sugarcubes.cloner.spi.ValuesModel;
import io.github.sugarcubes.cloner.util.HotPath;

/**
 * {@link TypeModels} of JDK 16+: records are created from the values of their components, immutable lists may contain
 * nulls ({@link java.util.stream.Stream#toList()}).
 *
 * @author Maxim Butov
 */
class TypeModels16 extends TypeModels9 {

    @Override
    @SuppressWarnings({"unchecked", "rawtypes"})
    public <T> Optional<ValuesModel<T>> valuesModel(Class<T> type, Reflection reflection) {
        return type.isRecord() ? Optional.of(new RecordValuesModel(type, reflection)) : super.valuesModel(type, reflection);
    }

    /**
     * {@inheritDoc}
     *
     * <p>A list of {@link List#of} does not accept nulls and fails when it is asked about one, a list of
     * {@link java.util.stream.Stream#toList()}, of the same class, accepts them and answers: the clone is a list of
     * the kind of the original.</p>
     */
    @HotPath("every copied immutable list")
    @Override
    List<Object> immutableList(List<Object> original, Object[] values) {
        return acceptsNulls(original, values) ? listAcceptingNulls(values) : super.immutableList(original, values);
    }

    /**
     * The only way to such a list; not the common case.
     */
    private static List<Object> listAcceptingNulls(Object[] values) {
        return Arrays.stream(values).toList();
    }

    @HotPath
    private static boolean acceptsNulls(List<Object> original, Object[] values) {
        for (Object value : values) {
            if (value == null) {
                return true;
            }
        }
        // List.copyOf() returns a list which refuses nulls as it is and makes such a list of any other one; the
        // original has no nulls here: a null is copied to a null
        return original != null && List.copyOf(original) != original;
    }

}
