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
package com.acme.model;

import java.util.ArrayList;
import java.util.List;

/**
 * A class of a module which does not require the cloner, with a copy constructor added by the annotation processor
 * of the build tools: the cloner makes the module read its module to call the constructor, or copies the fields if it
 * cannot.
 */
public final class Stamp {

    private final List<String> values = new ArrayList<>();

    public Stamp() {
    }

    public Stamp(String... values) {
        this.values.addAll(List.of(values));
    }

    /**
     * Tells whether the object is a deep copy of the original.
     *
     * @param original original
     * @return {@code true} for a deep copy
     */
    public boolean isCopyOf(Stamp original) {
        return this != original && values != original.values && values.equals(original.values);
    }

}
