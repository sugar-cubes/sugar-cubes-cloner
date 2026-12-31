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
package io.github.sugarcubes.cloner.bytecode;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Annotation of a member added to a class, visible at run time.
 *
 * @author Maxim Butov
 */
public final class AnnotationSpec {

    private final String descriptor;

    private final Map<String, Object> elements = new LinkedHashMap<>();

    /**
     * Creates the annotation without elements.
     *
     * @param descriptor descriptor of the annotation type
     */
    public AnnotationSpec(String descriptor) {
        this.descriptor = descriptor;
    }

    /**
     * Adds an element of type {@code int}.
     *
     * @param name name of the element
     * @param value value
     * @return this annotation
     */
    public AnnotationSpec with(String name, int value) {
        elements.put(name, value);
        return this;
    }

    /**
     * Adds an element of type {@code String[]}.
     *
     * @param name name of the element
     * @param values values
     * @return this annotation
     */
    public AnnotationSpec with(String name, List<String> values) {
        elements.put(name, values);
        return this;
    }

    /**
     * Adds an element of type {@code Class}.
     *
     * @param name name of the element
     * @param type descriptor of the class
     * @return this annotation
     */
    public AnnotationSpec withClass(String name, String type) {
        elements.put(name, type);
        return this;
    }

    /**
     * Returns the descriptor of the annotation type.
     *
     * @return descriptor
     */
    public String getDescriptor() {
        return descriptor;
    }

    /**
     * Returns the elements by their names.
     *
     * @return elements, a value is an {@link Integer}, a list of strings, or a string: the descriptor
     *     of a class
     */
    public Map<String, Object> getElements() {
        return Collections.unmodifiableMap(elements);
    }

}
