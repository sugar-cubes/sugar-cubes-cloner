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
package com.acme.modular.open;

import java.util.ArrayList;
import java.util.List;

import com.acme.modular.exported.Document;

/**
 * A class with a copy constructor added by the annotation processor of the build tools: it has final fields and no
 * constructor without arguments, the cloner creates its clone by the copy constructor.
 */
public final class Invoice extends Document {

    private final List<String> lines = new ArrayList<>();

    private final Invoice self = this;

    public Invoice(String number, String... lines) {
        super(number);
        for (String line : lines) {
            this.lines.add(line);
        }
    }

    /**
     * Tells whether the object is a deep copy of the original.
     *
     * @param original original
     * @return {@code true} for a deep copy
     */
    public boolean isCopyOf(Invoice original) {
        return this != original && getNumber().equals(original.getNumber()) && lines != original.lines
            && lines.equals(original.lines) && self == this;
    }

}
