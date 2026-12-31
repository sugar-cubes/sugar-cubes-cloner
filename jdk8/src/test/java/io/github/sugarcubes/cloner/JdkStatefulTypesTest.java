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
package io.github.sugarcubes.cloner;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.io.ObjectStreamClass;
import java.io.OutputStreamWriter;
import java.io.PrintStream;
import java.io.Serializable;
import java.nio.CharBuffer;
import java.nio.charset.Charset;
import java.nio.charset.CharsetEncoder;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.prefs.AbstractPreferences;
import java.util.stream.Stream;

import javax.crypto.SecretKey;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;
import javax.crypto.spec.SecretKeySpec;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * Object streams, secret keys, encoders and preferences: the clones are used, not only compared.
 */
class JdkStatefulTypesTest {

    private static final Charset[] CHARSETS = Stream.of("UTF-8", "UTF-16", "UTF-16LE", "UTF-32", "GBK", "Shift_JIS",
        "EUC-JP", "Big5", "ISO-2022-JP").filter(Charset::isSupported).map(Charset::forName).toArray(Charset[]::new);

    static final class Item implements Serializable {

        private static final long serialVersionUID = 1L;

        final String name;

        Item next;

        Item(String name) {
            this.name = name;
        }

    }

    static final class Session {

        final ByteArrayOutputStream bytes = new ByteArrayOutputStream();

        final ObjectOutputStream stream = new ObjectOutputStream(bytes);

        final List<Item> items = new ArrayList<>();

        Session() throws Exception {
            // a stream needs a constructor which may fail
        }

        List<Object> read(int count) throws Exception {
            stream.flush();
            List<Object> read = new ArrayList<>();
            try (ObjectInputStream input = new ObjectInputStream(new ByteArrayInputStream(bytes.toByteArray()))) {
                for (int k = 0; k < count; k++) {
                    read.add(input.readObject());
                }
                Assertions.assertEquals(-1, input.read());
            }
            return read;
        }

    }

    /**
     * Secret key of an application.
     */
    static final class OwnKey implements SecretKey {

        private static final long serialVersionUID = 1L;

        final byte[] encoded = {1, 2, 3};

        @Override
        public String getAlgorithm() {
            return "own";
        }

        @Override
        public String getFormat() {
            return "RAW";
        }

        @Override
        public byte[] getEncoded() {
            return encoded.clone();
        }

    }

    /**
     * Preferences which do not touch the store of the user.
     */
    static final class MemoryPreferences extends AbstractPreferences {

        private final Map<String, String> values = new HashMap<>();

        MemoryPreferences() {
            super(null, "");
        }

        @Override
        protected void putSpi(String key, String value) {
            values.put(key, value);
        }

        @Override
        protected String getSpi(String key) {
            return values.get(key);
        }

        @Override
        protected void removeSpi(String key) {
            values.remove(key);
        }

        @Override
        protected void removeNodeSpi() {
            values.clear();
        }

        @Override
        protected String[] keysSpi() {
            return values.keySet().toArray(new String[0]);
        }

        @Override
        protected String[] childrenNamesSpi() {
            return new String[0];
        }

        @Override
        protected AbstractPreferences childSpi(String name) {
            throw new UnsupportedOperationException(name);
        }

        @Override
        protected void syncSpi() {
            // nothing to synchronize with
        }

        @Override
        protected void flushSpi() {
            // nothing to synchronize with
        }

    }

    private static <T> T clone(CloningMode mode, T original) {
        return Cloners.builder().mode(mode).build().clone(original);
    }

    @ParameterizedTest
    @EnumSource(CloningMode.class)
    void objectOutputStreamWritesReferencesBack(CloningMode mode) throws Exception {
        Session original = new Session();
        // more than the initial table of the stream holds
        for (int k = 0; k < 100; k++) {
            Item item = new Item("item " + k);
            original.items.add(item);
            original.stream.writeObject(item);
        }
        original.stream.writeUnshared(new Item("unshared"));

        Session clone = clone(mode, original);
        List<List<Object>> results = new ArrayList<>();
        for (Session session : Arrays.asList(original, clone)) {
            Item added = new Item("added");
            added.next = session.items.get(7);
            for (Item item : session.items) {
                session.stream.writeObject(item);
            }
            session.stream.writeObject(added);
            session.stream.writeObject(added);
            results.add(session.read(203));
        }

        Assertions.assertArrayEquals(original.bytes.toByteArray(), clone.bytes.toByteArray());
        for (List<Object> read : results) {
            for (int k = 0; k < 100; k++) {
                Assertions.assertSame(read.get(k), read.get(101 + k));
            }
            Assertions.assertSame(read.get(7), ((Item) read.get(201)).next);
            Assertions.assertSame(read.get(201), read.get(202));
        }
    }

    @ParameterizedTest
    @EnumSource(CloningMode.class)
    void resetObjectOutputStream(CloningMode mode) throws Exception {
        Session original = new Session();
        original.items.add(new Item("item"));
        original.stream.writeObject(original.items.get(0));
        original.stream.reset();

        Session clone = clone(mode, original);
        clone.stream.writeObject(clone.items.get(0));

        List<Object> read = clone.read(2);
        Assertions.assertNotSame(read.get(0), read.get(1));
        Assertions.assertEquals("item", ((Item) read.get(1)).name);
    }

    @ParameterizedTest
    @EnumSource(CloningMode.class)
    void shallowCopyLeavesTheOriginalAlone(CloningMode mode) throws Exception {
        Session original = new Session();
        original.items.add(new Item("item"));
        original.stream.writeObject(original.items.get(0));

        Class<?> table = Class.forName("java.io.ObjectOutputStream$HandleTable");
        Cloners.builder().mode(mode).shallow(table).build().clone(original.stream);
        original.stream.writeObject(original.items.get(0));

        List<Object> read = original.read(2);
        Assertions.assertSame(read.get(0), read.get(1));
    }

    @ParameterizedTest
    @EnumSource(CloningMode.class)
    void objectInputStreamReadsReferencesBack(CloningMode mode) throws Exception {
        Session session = new Session();
        Item item = new Item("item");
        session.stream.writeObject(item);
        session.stream.writeObject(item);
        session.stream.writeObject(new Item("another"));
        session.stream.flush();
        ObjectInputStream stream = new ObjectInputStream(new ByteArrayInputStream(session.bytes.toByteArray()));
        Object[] original = {stream, stream.readObject()};

        Object[] clone = clone(mode, original);

        for (Object[] side : Arrays.asList(clone, original)) {
            Assertions.assertSame(side[1], ((ObjectInputStream) side[0]).readObject());
            Assertions.assertEquals("another", ((Item) ((ObjectInputStream) side[0]).readObject()).name);
        }
        Assertions.assertNotSame(original[1], clone[1]);
    }

    @ParameterizedTest
    @EnumSource(CloningMode.class)
    void descriptorOfSerializedClassIsShared(CloningMode mode) {
        Object[] original = {ObjectStreamClass.lookup(Item.class)};

        Assertions.assertSame(original[0], clone(mode, original)[0]);
    }

    @ParameterizedTest
    @EnumSource(CloningMode.class)
    void secretKeysOfTheJdkAreShared(CloningMode mode) throws Exception {
        PBEKeySpec spec = new PBEKeySpec("password".toCharArray(), new byte[8], 10, 128);
        Object[] original = {
            SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec),
            SecretKeyFactory.getInstance("PBEWithMD5AndDES").generateSecret(spec),
            SecretKeyFactory.getInstance("DES").generateSecret(new javax.crypto.spec.DESKeySpec(new byte[8])),
            new SecretKeySpec(new byte[16], "AES"),
        };

        Object[] clone = clone(mode, original);

        for (int k = 0; k < original.length; k++) {
            Assertions.assertSame(original[k], clone[k], original[k].getClass().getName());
        }
    }

    @ParameterizedTest
    @EnumSource(CloningMode.class)
    void secretKeyOfAnApplicationIsCopied(CloningMode mode) {
        OwnKey original = new OwnKey();

        OwnKey clone = clone(mode, original);

        Assertions.assertNotSame(original, clone);
        Assertions.assertNotSame(original.encoded, clone.encoded);
        Assertions.assertArrayEquals(original.encoded, clone.encoded);
    }

    static Stream<Arguments> modesAndCharsets() {
        return Arrays.stream(CloningMode.values())
            .flatMap(mode -> Arrays.stream(CHARSETS).map(charset -> Arguments.of(mode, charset)));
    }

    @ParameterizedTest
    @MethodSource("modesAndCharsets")
    void encoder(CloningMode mode, Charset charset) throws Exception {
        CharsetEncoder original = charset.newEncoder();
        // fills the cache for the charsets which do not do it when the encoder is created
        original.isLegalReplacement(original.replacement());

        CharsetEncoder clone = clone(mode, original);

        Assertions.assertNotSame(original, clone);
        Assertions.assertArrayEquals(original.replacement(), clone.replacement());
        Assertions.assertTrue(clone.isLegalReplacement(clone.replacement()));
        Assertions.assertEquals(original.encode(CharBuffer.wrap("text")), clone.encode(CharBuffer.wrap("text")));
    }

    @ParameterizedTest
    @MethodSource("modesAndCharsets")
    void writers(CloningMode mode, Charset charset) throws Exception {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        PrintStream stream = new PrintStream(bytes, false, charset.name());
        ByteArrayOutputStream written = new ByteArrayOutputStream();
        OutputStreamWriter writer = new OutputStreamWriter(written, charset);
        stream.print("first ");
        writer.write("first ");
        Object[] original = {bytes, stream, written, writer};

        Object[] clone = clone(mode, original);
        for (Object[] side : Arrays.asList(clone, original)) {
            String text = side == clone ? "clone" : "original";
            ((PrintStream) side[1]).print(text);
            ((PrintStream) side[1]).flush();
            ((OutputStreamWriter) side[3]).write(text);
            ((OutputStreamWriter) side[3]).close();
        }

        for (int k = 0; k < original.length; k += 2) {
            Assertions.assertEquals("first original", ((ByteArrayOutputStream) original[k]).toString(charset.name()));
            Assertions.assertEquals("first clone", ((ByteArrayOutputStream) clone[k]).toString(charset.name()));
        }
    }

    @ParameterizedTest
    @EnumSource(CloningMode.class)
    void preferencesAreShared(CloningMode mode) {
        MemoryPreferences preferences = new MemoryPreferences();
        Object[] original = {preferences, "other"};

        Assertions.assertSame(preferences, clone(mode, original)[0]);
    }

}
