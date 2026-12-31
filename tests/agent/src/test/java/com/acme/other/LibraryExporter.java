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
package com.acme.other;

import io.github.sugarcubes.cloner.CopyContext;
import io.github.sugarcubes.cloner.generation.CopyConstructors;

/**
 * A class to which the build tools have added a copy constructor, and which works without the class of another
 * constructor.
 */
public class LibraryExporter {

    private final String name;

    public LibraryExporter(Optional optional) {
        this.name = String.valueOf(optional);
    }

    // the parameter marks the constructor
    @$CopyConstructor(contract = CopyConstructors.CONTRACT, cloner = CopyConstructors.class,
        superMarker = void.class, fields = "name")
    @SuppressWarnings("PMD.UnusedFormalParameter")
    protected LibraryExporter($CopyConstructor marker, LibraryExporter original, Object context) throws Exception {
        super();
        CopyConstructors.register((CopyContext) context, this);
        this.name = original.name;
    }

    public String getName() {
        return name;
    }

    /**
     * Has no copy constructor.
     */
    public static class Plain {

        private final Optional optional;

        public Plain(Optional optional) {
            this.optional = optional;
        }

        public Optional getOptional() {
            return optional;
        }

    }

}
