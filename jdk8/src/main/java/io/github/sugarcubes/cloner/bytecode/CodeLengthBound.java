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
 * Emitter which counts an upper bound of the length of the code: every instruction in the longest form a backend may
 * write it in (a constant of the pool as {@code ldc_w}, a conditional jump beyond 32 KB as an inverted jump over
 * {@code goto_w}); the instructions of local variables have the length of their slots.
 *
 * @author Maxim Butov
 */
final class CodeLengthBound implements CodeEmitter {

    private static final int OPCODE = 1;

    /**
     * An instruction with an index of the constant pool or a 16-bit operand.
     */
    private static final int INDEXED = 3;

    /**
     * The opcode and an 8-bit index of a local variable.
     */
    private static final int LOCAL = 2;

    /**
     * {@code wide}, the opcode and a 16-bit index of a local variable.
     */
    private static final int WIDE_LOCAL = 4;

    /**
     * Local variables with instructions of their own, e.g. {@code aload_0}.
     */
    private static final int SHORT_FORM_SLOTS = 4;

    private static final int BYTE_SLOTS = 256;

    /**
     * Inverted conditional jump (3 bytes) over {@code goto_w} (5 bytes).
     */
    private static final int FAR_JUMP = 8;

    /**
     * Opcode, at most 3 bytes of padding, the default offset and the bounds.
     */
    private static final int TABLE_SWITCH = 16;

    private static final int OFFSET = 4;

    private static final CodeLabel LABEL = new CodeLabel() { };

    private long length;

    /**
     * Returns the upper bound of the length of the code emitted so far.
     *
     * @return length in bytes
     */
    long length() {
        return length;
    }

    private static int local(int slot) {
        if (slot < SHORT_FORM_SLOTS) {
            return OPCODE;
        }
        return slot < BYTE_SLOTS ? LOCAL : WIDE_LOCAL;
    }

    @Override
    public void loadReference(int slot) {
        length += local(slot);
    }

    @Override
    public void loadInt(int slot) {
        length += local(slot);
    }

    @Override
    public void pushNull() {
        length += OPCODE;
    }

    @Override
    public void pushInt(int value) {
        length += INDEXED;
    }

    @Override
    public void checkCast(String type) {
        length += INDEXED;
    }

    @Override
    public void getField(String owner, String name, String descriptor) {
        length += INDEXED;
    }

    @Override
    public void putField(String owner, String name, String descriptor) {
        length += INDEXED;
    }

    @Override
    public void loadString(String value) {
        length += INDEXED;
    }

    @Override
    public void loadClass(String type) {
        length += INDEXED;
    }

    @Override
    public void getStatic(String owner, String name, String descriptor) {
        length += INDEXED;
    }

    @Override
    public void putStatic(String owner, String name, String descriptor) {
        length += INDEXED;
    }

    @Override
    public void invokeStatic(String owner, String name, String descriptor) {
        length += INDEXED;
    }

    @Override
    public void invokeSpecial(String owner, String name, String descriptor) {
        length += INDEXED;
    }

    @Override
    public void invokeVirtual(String owner, String name, String descriptor) {
        length += INDEXED;
    }

    @Override
    public void storeReference(int slot) {
        length += local(slot);
    }

    @Override
    public void ifNull(CodeLabel label) {
        length += FAR_JUMP;
    }

    @Override
    public void dup() {
        length += OPCODE;
    }

    @Override
    public void newArray(String componentType) {
        length += INDEXED;
    }

    @Override
    public void storeArrayElement() {
        length += OPCODE;
    }

    @Override
    public void returnVoid() {
        length += OPCODE;
    }

    @Override
    public void returnReference() {
        length += OPCODE;
    }

    @Override
    public CodeLabel newLabel() {
        return LABEL;
    }

    @Override
    public void bind(CodeLabel label) {
        // a label takes no bytes
    }

    @Override
    public void tableSwitch(int low, CodeLabel defaultLabel, CodeLabel... labels) {
        length += TABLE_SWITCH + (long) OFFSET * labels.length;
    }

}
