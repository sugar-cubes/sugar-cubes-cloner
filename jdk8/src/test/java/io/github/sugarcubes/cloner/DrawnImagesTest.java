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

import java.awt.color.ColorSpace;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;

import javax.imageio.ImageIO;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Images: the clone has the color space of the JDK.
 *
 * @author Maxim Butov
 */
class DrawnImagesTest {

    @BeforeAll
    static void headless() {
        System.setProperty("java.awt.headless", "true");
    }

    @ParameterizedTest
    @ValueSource(ints = {BufferedImage.TYPE_INT_RGB, BufferedImage.TYPE_BYTE_GRAY})
    void cloneKeepsTheColorSpaceOfTheJdk(int type) throws IOException {
        BufferedImage original = new BufferedImage(16, 16, type);

        BufferedImage clone = Cloners.clone(original);

        Assertions.assertSame(original.getColorModel().getColorSpace(), clone.getColorModel().getColorSpace());
        Assertions.assertEquals(original.getColorModel().getColorSpace().isCS_sRGB(),
            clone.getColorModel().getColorSpace().isCS_sRGB());
        Assertions.assertSame(ColorSpace.getInstance(ColorSpace.CS_sRGB),
            Cloners.clone(new Object[] {ColorSpace.getInstance(ColorSpace.CS_sRGB)})[0]);
        // a writer embeds the profile of a color space which it does not know
        Assertions.assertEquals(jpeg(original).length, jpeg(clone).length);
    }

    private static byte[] jpeg(BufferedImage image) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        Assertions.assertTrue(ImageIO.write(image, "jpg", bytes));
        return bytes.toByteArray();
    }

}
