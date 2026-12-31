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
 * A class of a library enhanced when it was built: it has a copy constructor and is not listed for the agent.
 */
public class Library {

    private final String name;

    public Library(String name) {
        this.name = name;
    }

    // the parameter marks the constructor
    @$CopyConstructor(contract = CopyConstructors.CONTRACT, cloner = CopyConstructors.class,
        superMarker = void.class, fields = "name")
    @SuppressWarnings("PMD.UnusedFormalParameter")
    protected Library($CopyConstructor marker, Library original, Object context) throws Exception {
        super();
        CopyConstructors.register((CopyContext) context, this);
        this.name = original.name;
    }

    public String getName() {
        return name;
    }

}
