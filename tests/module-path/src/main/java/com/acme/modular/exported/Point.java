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
package com.acme.modular.exported;

import java.util.List;

/**
 * A public record of a package which the module exports and does not open: the cloner reads its components by their
 * accessors and creates the clone by the canonical constructor.
 *
 * @param x a primitive component
 * @param tags a component which is copied
 */
public record Point(int x, List<String> tags) {

    /**
     * Tells whether the object is a copy of the other one: equal and with another list.
     *
     * @param other original
     * @return {@code true} for a deep copy
     */
    public boolean isCopyOf(Point other) {
        return this != other && equals(other) && tags != other.tags;
    }

}
