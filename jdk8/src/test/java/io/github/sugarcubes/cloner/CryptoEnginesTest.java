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

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;
import java.util.concurrent.atomic.AtomicInteger;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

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
     * A digest whose provider cannot copy its state: not {@link Cloneable}.
     */
    static final class SealedDigest extends MessageDigest {

        SealedDigest() {
            super("sealed");
        }

        @Override
        protected void engineUpdate(byte input) {
        }

        @Override
        protected void engineUpdate(byte[] input, int offset, int length) {
        }

        @Override
        protected byte[] engineDigest() {
            return new byte[0];
        }

        @Override
        protected void engineReset() {
        }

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

    @Test
    void digestIsCopiedByItsClone() {
        CountingDigest digest = new CountingDigest();
        digest.update(FIRST);
        int before = CountingDigest.CLONES.get();

        MessageDigest clone = Cloners.clone(digest);

        Assertions.assertEquals(before + 1, CountingDigest.CLONES.get());
        Assertions.assertTrue(Arrays.equals(digest.digest(), clone.digest()));
    }

    @Test
    void digestWhichCannotBeClonedIsRefused() {
        SealedDigest digest = new SealedDigest();

        UncopyableObjectException e =
            Assertions.assertThrows(UncopyableObjectException.class, () -> Cloners.clone(digest));

        Assertions.assertEquals(SealedDigest.class, e.getType());
        Assertions.assertTrue(e.getMessage().contains("clone()"), e.getMessage());
    }

}
