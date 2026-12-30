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

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.Provider;
import java.security.Security;
import java.security.Signature;
import java.util.Arrays;
import java.util.concurrent.atomic.AtomicInteger;

import javax.crypto.Cipher;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * The engines of the cryptography in the middle of an operation: a digest and a MAC are copied by their
 * {@code clone()}, which their providers implement also for a state in native memory (OpenJ9).
 */
class CryptoEnginesTest {

    private static final byte[] FIRST = "the first part, ".getBytes(StandardCharsets.UTF_8);

    private static final byte[] REST = "the rest".getBytes(StandardCharsets.UTF_8);

    /**
     * A digest of a provider which copies its state by {@code clone()}, and counts the copies.
     */
    static final class CountingDigest extends MessageDigest implements Cloneable {

        static final AtomicInteger CLONES = new AtomicInteger();

        private long sum;

        CountingDigest() {
            super("counting");
        }

        @Override
        protected void engineUpdate(byte input) {
            sum = sum * 31 + input;
        }

        @Override
        protected void engineUpdate(byte[] input, int offset, int length) {
            for (int k = offset; k < offset + length; k++) {
                engineUpdate(input[k]);
            }
        }

        @Override
        protected byte[] engineDigest() {
            byte[] result = new byte[8];
            for (int k = 0; k < 8; k++) {
                result[k] = (byte) (sum >>> (8 * k));
            }
            sum = 0;
            return result;
        }

        @Override
        protected void engineReset() {
            sum = 0;
        }

        @Override
        public Object clone() throws CloneNotSupportedException {
            CLONES.incrementAndGet();
            return super.clone();
        }

    }

    /**
     * A digest of the application, e.g. a test double, which keeps its input: not {@link Cloneable}, it does not
     * override {@code clone()}.
     */
    static class RecordingDigest extends MessageDigest {

        final ByteArrayOutputStream input = new ByteArrayOutputStream();

        RecordingDigest() {
            super("recording");
        }

        @Override
        protected void engineUpdate(byte input) {
            this.input.write(input);
        }

        @Override
        protected void engineUpdate(byte[] input, int offset, int length) {
            this.input.write(input, offset, length);
        }

        @Override
        protected byte[] engineDigest() {
            byte[] result = input.toByteArray();
            input.reset();
            return result;
        }

        @Override
        protected void engineReset() {
            input.reset();
        }

    }

    /**
     * The same, {@link Cloneable}: {@code MessageDigest.clone()} would be a shallow copy.
     */
    static final class CloneableRecordingDigest extends RecordingDigest implements Cloneable {
    }

    @ParameterizedTest
    @EnumSource(CloningMode.class)
    void digestInTheMiddleIsCopied(CloningMode mode) throws NoSuchAlgorithmException {
        for (String algorithm : new String[] {"SHA-256", "SHA-1", "MD5"}) {
            MessageDigest digest = MessageDigest.getInstance(algorithm);
            digest.update(FIRST);

            MessageDigest clone = Cloners.builder().mode(mode).build().clone(digest);
            clone.update(REST);
            digest.update(REST);

            Assertions.assertArrayEquals(digest.digest(), clone.digest(), algorithm);
        }
    }

    @ParameterizedTest
    @EnumSource(CloningMode.class)
    void macInTheMiddleIsCopied(CloningMode mode) throws Exception {
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(new byte[32], "HmacSHA256"));
        mac.update(FIRST);

        Mac clone = Cloners.builder().mode(mode).build().clone(mac);
        clone.update(REST);
        mac.update(REST);

        Assertions.assertArrayEquals(mac.doFinal(), clone.doFinal());
    }

    /**
     * The clone of an engine of any provider of the JVM goes on by itself, or the engine is refused: a state in native
     * memory would be shared.
     */
    @Test
    void ciphersOfEveryProviderAreCopiedOrRefused() throws Exception {
        for (Provider provider : Security.getProviders()) {
            for (String algorithm : new String[] {"AES/CBC/PKCS5Padding", "AES/CTR/NoPadding", "AES/GCM/NoPadding"}) {
                Cipher cipher;
                try {
                    cipher = Cipher.getInstance(algorithm, provider);
                    cipher.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(new byte[16], "AES"));
                }
                catch (GeneralSecurityException e) {
                    // not of this provider
                    continue;
                }
                cipher.update(FIRST);
                String name = provider.getName() + " " + algorithm;
                Cipher clone;
                try {
                    clone = Cloners.clone(cipher);
                }
                catch (UncopyableObjectException e) {
                    Assertions.assertTrue(e.getMessage().contains("native memory"), name + ": " + e.getMessage());
                    continue;
                }
                Assertions.assertArrayEquals(clone.doFinal(REST), cipher.doFinal(REST), name);
            }
        }
    }

    @Test
    void signaturesOfEveryProviderAreCopiedOrRefused() throws Exception {
        KeyPair keys = KeyPairGenerator.getInstance("RSA").generateKeyPair();
        for (Provider provider : Security.getProviders()) {
            Signature signature;
            try {
                signature = Signature.getInstance("SHA256withRSA", provider);
                signature.initSign(keys.getPrivate());
            }
            catch (GeneralSecurityException e) {
                // not of this provider
                continue;
            }
            signature.update(FIRST);
            Signature clone;
            try {
                clone = Cloners.clone(signature);
            }
            catch (UncopyableObjectException e) {
                Assertions.assertTrue(e.getMessage().contains("native memory"), provider + ": " + e.getMessage());
                continue;
            }
            clone.update(REST);
            signature.update(REST);
            Assertions.assertArrayEquals(clone.sign(), signature.sign(), provider.getName());
        }
    }

    @Test
    void digestIsCopiedByItsClone() {
        CountingDigest digest = new CountingDigest();
        digest.update(FIRST);
        int before = CountingDigest.CLONES.get();

        MessageDigest clone = Cloners.clone(digest);

        Assertions.assertEquals(before + 1, CountingDigest.CLONES.get());
        Assertions.assertTrue(Arrays.equals(digest.digest(), clone.digest()));
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void digestOfTheApplicationIsCopiedByItsFields(boolean cloneable) {
        RecordingDigest digest = cloneable ? new CloneableRecordingDigest() : new RecordingDigest();
        digest.update((byte) 1);

        MessageDigest clone = Cloners.clone(digest);

        clone.update((byte) 2);
        digest.update((byte) 3);
        Assertions.assertArrayEquals(new byte[] {1, 3}, digest.digest());
        Assertions.assertArrayEquals(new byte[] {1, 2}, clone.digest());
    }

}
