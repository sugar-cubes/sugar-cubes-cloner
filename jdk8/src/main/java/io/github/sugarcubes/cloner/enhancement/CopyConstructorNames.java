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
package io.github.sugarcubes.cloner.enhancement;

/**
 * Names of the copy constructors in bytecode, the same as in
 * {@code io.github.sugarcubes.cloner.generation.CopyConstructors}, which a test compares: this package does not depend
 * on the rest of the cloner, the build tools contain a copy of it.
 *
 * @author Maxim Butov
 */
final class CopyConstructorNames {

    /**
     * Internal name of {@code CopyConstructors}: the marker parameter of copy constructors and the class of the helper
     * methods they call.
     */
    static final String COPY_CONSTRUCTORS = "io/github/sugarcubes/cloner/generation/CopyConstructors";

    /**
     * Internal name of {@code CopyContext}.
     */
    static final String COPY_CONTEXT = "io/github/sugarcubes/cloner/CopyContext";

    /**
     * Name of the field with the number of the instance fields copied by the copy constructor.
     */
    static final String FIELD_COUNT = "$copiedFields";

    private CopyConstructorNames() {
    }

    /**
     * Returns the descriptor of the copy constructor of the class.
     *
     * @param internalName internal name of the class
     * @return constructor descriptor
     */
    static String descriptor(String internalName) {
        return String.format("(L%s;L%s;L%s;)V", COPY_CONSTRUCTORS, internalName, COPY_CONTEXT);
    }

}
