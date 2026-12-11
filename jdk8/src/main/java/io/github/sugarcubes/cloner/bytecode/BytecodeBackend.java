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

import java.util.List;

/**
 * Engine of class files: the ClassFile API of JDK 24+ or ASM. Generated copiers and copy constructors do not depend
 * on it: they describe fields and methods, and the code of methods is emitted by {@link CodeEmitter}.
 *
 * <p>Code with branches needs stack map frames, which the engine computes; the code of methods added to a class must
 * not branch, so the frames need no types of other classes.</p>
 *
 * @author Maxim Butov
 */
public interface BytecodeBackend {

    /**
     * Writes a final synthetic class.
     *
     * @param version class file version
     * @param name internal name of the class
     * @param superName internal name of the super class
     * @param fields fields
     * @param methods methods
     * @return class file
     */
    byte[] write(int version, String name, String superName, List<FieldSpec> fields, List<MethodSpec> methods);

    /**
     * Tells whether the engine reads the class file: a newer version than the engine knows cannot be read.
     *
     * @param bytes class file
     * @return {@code true} if {@link #read(byte[])} and {@link #addMembers(byte[], List, List)} accept it
     */
    boolean canRead(byte[] bytes);

    /**
     * Reads the structure of the class file.
     *
     * @param bytes class file
     * @return structure
     * @throws IllegalArgumentException if the class file is broken, e.g. truncated
     */
    ClassStructure read(byte[] bytes);

    /**
     * Adds fields and methods to the class file, the rest of it stays as is.
     *
     * @param bytes class file
     * @param fields fields to add
     * @param methods methods to add, their code does not branch
     * @return new class file
     */
    byte[] addMembers(byte[] bytes, List<FieldSpec> fields, List<MethodSpec> methods);

}
