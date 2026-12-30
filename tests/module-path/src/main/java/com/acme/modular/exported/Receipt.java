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

import java.util.ArrayList;
import java.util.List;

/**
 * A class with a copy constructor added by the annotation processor of the build tools, in a package which the module
 * exports and does not open: a toolset may be unable to call the constructor.
 */
public final class Receipt {

    private final String number;

    private final List<String> lines = new ArrayList<>();

    public Receipt(String number, String... lines) {
        this.number = number;
        this.lines.addAll(List.of(lines));
    }

    /**
     * Tells whether the object is a deep copy of the original.
     *
     * @param original original
     * @return {@code true} for a deep copy
     */
    public boolean isCopyOf(Receipt original) {
        return this != original && number.equals(original.number) && lines != original.lines
            && lines.equals(original.lines);
    }

}
