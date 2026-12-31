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

import java.io.Serializable;

import com.acme.other.Optional;

/**
 * Works without the class of its second constructor, but reflection then lists neither its constructors nor its
 * fields.
 */
public class Exporter implements Serializable {

    private final String name;

    private transient Optional optional;

    public Exporter(String name) {
        this.name = name;
    }

    public Exporter(Optional optional) {
        this("optional");
        this.optional = optional;
    }

    public String getName() {
        return name;
    }

    public Optional getOptional() {
        return optional;
    }

    /**
     * The class can be read, its superclass cannot.
     */
    public static class OfFiles extends Exporter {

        public OfFiles() {
            super("files");
        }

    }

}
