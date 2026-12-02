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

/**
 * Access flags of class files (JVMS 4.1, 4.5, 4.6, 4.7.6), the same for every engine.
 *
 * @author Maxim Butov
 */
public final class AccessFlags {

    /**
     * {@code ACC_PUBLIC}.
     */
    public static final int PUBLIC = 0x0001;

    /**
     * {@code ACC_PRIVATE}.
     */
    public static final int PRIVATE = 0x0002;

    /**
     * {@code ACC_PROTECTED}.
     */
    public static final int PROTECTED = 0x0004;

    /**
     * {@code ACC_STATIC}.
     */
    public static final int STATIC = 0x0008;

    /**
     * {@code ACC_FINAL}.
     */
    public static final int FINAL = 0x0010;

    /**
     * {@code ACC_SYNCHRONIZED} of methods.
     */
    public static final int SYNCHRONIZED = 0x0020;

    /**
     * {@code ACC_VOLATILE} of fields.
     */
    public static final int VOLATILE = 0x0040;

    /**
     * {@code ACC_TRANSIENT} of fields.
     */
    public static final int TRANSIENT = 0x0080;

    /**
     * {@code ACC_NATIVE} of methods.
     */
    public static final int NATIVE = 0x0100;

    /**
     * {@code ACC_INTERFACE}.
     */
    public static final int INTERFACE = 0x0200;

    /**
     * {@code ACC_ABSTRACT}.
     */
    public static final int ABSTRACT = 0x0400;

    /**
     * {@code ACC_STRICT} of methods.
     */
    public static final int STRICT = 0x0800;

    /**
     * {@code ACC_SYNTHETIC}.
     */
    public static final int SYNTHETIC = 0x1000;

    /**
     * {@code ACC_ANNOTATION}.
     */
    public static final int ANNOTATION = 0x2000;

    /**
     * {@code ACC_ENUM}.
     */
    public static final int ENUM = 0x4000;

    /**
     * {@code ACC_MODULE} of classes.
     */
    public static final int MODULE = 0x8000;

    private AccessFlags() {
    }

}
