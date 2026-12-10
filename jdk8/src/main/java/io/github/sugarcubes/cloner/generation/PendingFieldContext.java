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
package io.github.sugarcubes.cloner.generation;

import io.github.sugarcubes.cloner.CopyContext;

/**
 * A copy context in which a copy constructor may leave a field whose value is not copied yet, because of a reference
 * cycle: the engine implements it, {@link CopyConstructors} knows only this interface.
 *
 * @author Maxim Butov
 */
public interface PendingFieldContext extends CopyContext {

    /**
     * Remembers a hole of the copy constructor which has got {@link CopyContext#PENDING} for a field value: the field
     * is written when the clone of the value is ready, after the constructor has returned (the constructor writes
     * {@code null} to it).
     *
     * @param value original value of the field
     * @param target clone holding the field
     * @param declaringClass class declaring the field
     * @param field name of the field
     * @param descriptor descriptor of the type of the field, {@code null} if not known
     */
    void subscribeField(Object value, Object target, Class<?> declaringClass, String field, String descriptor);

}
