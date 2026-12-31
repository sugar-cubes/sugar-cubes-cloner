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
import java.security.KeyFactory;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.Provider;
import java.security.PublicKey;
import java.security.Security;
import java.security.Signature;
import java.security.spec.X509EncodedKeySpec;
import java.util.Arrays;
import java.util.concurrent.atomic.AtomicInteger;

import javax.crypto.Cipher;
import javax.crypto.KeyAgreement;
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

    /**
     * An engine chooses the implementation when it gets the key, among the services registered with the providers.
     */
    @ParameterizedTest
    @EnumSource(CloningMode.class)
    void enginesWithoutKeyAreCopied(CloningMode mode) throws Exception {
        KeyPair keys = KeyPairGenerator.getInstance("RSA").generateKeyPair();
        KeyPair curve = KeyPairGenerator.getInstance("EC").generateKeyPair();
        SecretKeySpec secret = new SecretKeySpec(new byte[16], "AES");
        Object[] original = {
            Signature.getInstance("SHA256withRSA"), Cipher.getInstance("AES/ECB/PKCS5Padding"),
            KeyAgreement.getInstance("ECDH"), KeyFactory.getInstance("RSA"),
        };

        Object[] clone = Cloners.builder().mode(mode).build().clone(original);

        for (Object[] engines : new Object[][] {clone, original}) {
            Signature signature = (Signature) engines[0];
            signature.initSign(keys.getPrivate());
            signature.update(FIRST);
            byte[] signed = signature.sign();
            signature.initVerify(keys.getPublic());
            signature.update(FIRST);
            Assertions.assertTrue(signature.verify(signed));

            Cipher cipher = (Cipher) engines[1];
            cipher.init(Cipher.ENCRYPT_MODE, secret);
            byte[] encrypted = cipher.doFinal(FIRST);
            cipher.init(Cipher.DECRYPT_MODE, secret);
            Assertions.assertArrayEquals(FIRST, cipher.doFinal(encrypted));

            KeyAgreement agreement = (KeyAgreement) engines[2];
            agreement.init(curve.getPrivate());
            agreement.doPhase(curve.getPublic(), true);
            Assertions.assertTrue(agreement.generateSecret().length > 0);

            Assertions.assertEquals(keys.getPublic(), ((KeyFactory) engines[3])
                .generatePublic(new X509EncodedKeySpec(keys.getPublic().getEncoded())));
        }
        Assertions.assertNotSame(original[0], clone[0]);
    }

    /**
     * On OpenJ9 a key keeps the address of a native key, which is freed with it: a copy would crash the JVM.
     */
    @Test
    void keysOfEveryProviderAreShared() throws Exception {
        int count = 0;
        for (Provider provider : Security.getProviders()) {
            for (String[] algorithms : new String[][] {{"RSA", "SHA256withRSA"}, {"EC", "SHA256withECDSA"},
                {"DSA", "SHA256withDSA"}}) {
                KeyPair keys;
                try {
                    keys = KeyPairGenerator.getInstance(algorithms[0], provider).generateKeyPair();
                    // a used key: the native one is created by the first use
                    Signature signature = Signature.getInstance(algorithms[1], provider);
                    signature.initSign(keys.getPrivate());
                    signature.sign();
                }
                catch (GeneralSecurityException e) {
                    // not of this provider
                    continue;
                }
                KeyPair clone = Cloners.clone(keys);

                Assertions.assertNotSame(keys, clone);
                Assertions.assertSame(keys.getPrivate(), clone.getPrivate(), provider + " " + algorithms[0]);
                Assertions.assertSame(keys.getPublic(), clone.getPublic(), provider + " " + algorithms[0]);
                count++;
            }
        }
        Assertions.assertTrue(count > 0);
    }

    /**
     * A public key of an application.
     */
    static final class OwnKey implements PublicKey {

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

    @Test
    void keyOfTheApplicationIsCopied() {
        OwnKey original = new OwnKey();

        OwnKey clone = Cloners.clone(original);

        Assertions.assertNotSame(original, clone);
        Assertions.assertNotSame(original.encoded, clone.encoded);
        Assertions.assertArrayEquals(original.encoded, clone.encoded);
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
