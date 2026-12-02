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

import java.util.List;

/**
 * Base class with its own fields.
 */
public class Base {

    protected final String id;

    protected int version;

    public Base(String id, int version) {
        this.id = id;
        this.version = version;
    }

    public String getId() {
        return id;
    }

    public int getVersion() {
        return version;
    }

    /**
     * Counts the calls of the constructors of the subclasses.
     */
    public static int constructed;

    /**
     * Fields of every type of the JVM.
     */
    public static class Primitives extends Base {

        final boolean flag = true;
        final byte b = 1;
        final short s = 2;
        final char c = 'c';
        final int i = 3;
        final long l = 4;
        final float f = 5.5f;
        final double d = 6.5;
        final int[] array = {7, 8};
        final List<String> list;

        public Primitives(List<String> list) {
            super("primitives", 1);
            this.list = list;
            constructed++;
        }

        @Override
        public String toString() {
            return String.format("%s %s %s %s %s %s %s %s %s %s", flag, b, s, c, i, l, f, d, array[0] + array[1],
                list);
        }

    }

}
