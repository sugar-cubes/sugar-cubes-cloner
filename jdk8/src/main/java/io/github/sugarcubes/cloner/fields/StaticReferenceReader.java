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
package io.github.sugarcubes.cloner.fields;

import java.util.concurrent.Callable;

import io.github.sugarcubes.cloner.spi.FieldAdapter;

/**
 * Adapter of a static reference field which only reads it, for the field access mechanisms whose adapters work on
 * the fields of objects: the cloner reads static fields for the constants of classes and never writes them.
 *
 * @author Maxim Butov
 */
public final class StaticReferenceReader implements FieldAdapter {

    private final Callable<Object> reader;

    /**
     * Creates the adapter.
     *
     * @param reader reads the value of the static field
     */
    public StaticReferenceReader(Callable<Object> reader) {
        this.reader = reader;
    }

    @Override
    @SuppressWarnings("unchecked")
    public <T> T getObject(Object target) throws Exception {
        return (T) reader.call();
    }

    @Override
    public <T> void setObject(Object target, T value) {
        throw unsupported();
    }

    @Override
    public int getInt(Object target) {
        throw unsupported();
    }

    @Override
    public void setInt(Object target, int value) {
        throw unsupported();
    }

    @Override
    public byte getByte(Object target) {
        throw unsupported();
    }

    @Override
    public void setByte(Object target, byte value) {
        throw unsupported();
    }

    @Override
    public boolean getBoolean(Object target) {
        throw unsupported();
    }

    @Override
    public void setBoolean(Object target, boolean value) {
        throw unsupported();
    }

    @Override
    public short getShort(Object target) {
        throw unsupported();
    }

    @Override
    public void setShort(Object target, short value) {
        throw unsupported();
    }

    @Override
    public char getChar(Object target) {
        throw unsupported();
    }

    @Override
    public void setChar(Object target, char value) {
        throw unsupported();
    }

    @Override
    public long getLong(Object target) {
        throw unsupported();
    }

    @Override
    public void setLong(Object target, long value) {
        throw unsupported();
    }

    @Override
    public float getFloat(Object target) {
        throw unsupported();
    }

    @Override
    public void setFloat(Object target, float value) {
        throw unsupported();
    }

    @Override
    public double getDouble(Object target) {
        throw unsupported();
    }

    @Override
    public void setDouble(Object target, double value) {
        throw unsupported();
    }

    private static UnsupportedOperationException unsupported() {
        return new UnsupportedOperationException("A static field is only read, as a reference.");
    }

}
