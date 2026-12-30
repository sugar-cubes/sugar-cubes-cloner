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

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.color.ColorSpace;
import java.awt.image.BufferedImage;
import java.awt.image.ColorConvertOp;
import java.io.ByteArrayOutputStream;
import java.io.IOException;

import javax.imageio.ImageIO;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import io.github.sugarcubes.cloner.platform.JdkPlatform;

/**
 * Images which were drawn on: the clone has its own pixels also for the code which draws, and the color space of the
 * JDK.
 *
 * @author Maxim Butov
 */
class DrawnImagesTest {

    private static final int RED = 0xffff0000;

    private static final int GREEN = 0xff00ff00;

    private static final int BLUE = 0xff0000ff;

    @BeforeAll
    static void headless() {
        System.setProperty("java.awt.headless", "true");
    }

    private static void fill(BufferedImage image, Color color) {
        Graphics2D graphics = image.createGraphics();
        try {
            graphics.setColor(color);
            graphics.fillRect(0, 0, image.getWidth(), image.getHeight());
        }
        finally {
            graphics.dispose();
        }
    }

    private static BufferedImage drawn(BufferedImage source) {
        BufferedImage target = new BufferedImage(source.getWidth(), source.getHeight(), BufferedImage.TYPE_INT_ARGB);
        Graphics2D graphics = target.createGraphics();
        try {
            graphics.drawImage(source, 0, 0, null);
        }
        finally {
            graphics.dispose();
        }
        return target;
    }

    @ParameterizedTest
    @ValueSource(ints = {BufferedImage.TYPE_INT_RGB, BufferedImage.TYPE_INT_ARGB, BufferedImage.TYPE_3BYTE_BGR})
    void drawingOnTheCloneLeavesTheOriginal(int type) {
        BufferedImage original = new BufferedImage(8, 8, type);
        fill(original, Color.RED);

        BufferedImage clone = Cloners.clone(original);
        fill(clone, Color.BLUE);

        Assertions.assertEquals(RED, original.getRGB(1, 1));
        Assertions.assertEquals(BLUE, clone.getRGB(1, 1));
    }

    @ParameterizedTest
    @ValueSource(ints = {BufferedImage.TYPE_INT_RGB, BufferedImage.TYPE_INT_ARGB, BufferedImage.TYPE_3BYTE_BGR})
    void cloneIsDrawnWithItsOwnPixels(int type) {
        BufferedImage original = new BufferedImage(8, 8, type);
        fill(original, Color.RED);
        // the image has been a source of drawing: its surface is cached
        Assertions.assertEquals(RED, drawn(original).getRGB(1, 1));

        BufferedImage clone = Cloners.clone(original);
        for (int x = 0; x < clone.getWidth(); x++) {
            for (int y = 0; y < clone.getHeight(); y++) {
                clone.setRGB(x, y, GREEN);
            }
        }

        Assertions.assertEquals(GREEN, drawn(clone).getRGB(1, 1));
        Assertions.assertEquals(RED, drawn(original).getRGB(1, 1));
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

    @Test
    void colorConversionMakesItsNativeTransformAgain() throws ClassNotFoundException {
        BufferedImage image = new BufferedImage(8, 8, BufferedImage.TYPE_INT_RGB);
        fill(image, Color.ORANGE);
        ColorConvertOp original = new ColorConvertOp(ColorSpace.getInstance(ColorSpace.CS_GRAY), null);
        // the transform is cached
        int gray = original.filter(image, null).getRGB(1, 1);

        ColorConvertOp clone = Cloners.clone(original);

        Assertions.assertEquals(gray, clone.filter(image, null).getRGB(1, 1));
        // it is freed with the original: a clone which has it crashes the JVM later
        Assertions.assertTrue(JdkPlatform.current().typeKinds()
            .isDiscarded(Class.forName("sun.java2d.cmm.lcms.LCMSTransform")));
    }

    @Test
    void readersAndWritersOfJpegAreNotCopied() {
        for (Object codec : new Object[] {ImageIO.getImageReadersByFormatName("jpg").next(),
            ImageIO.getImageWritersByFormatName("jpg").next()}) {
            UncopyableObjectException error =
                Assertions.assertThrows(UncopyableObjectException.class, () -> Cloners.clone(codec));
            Assertions.assertSame(codec.getClass(), error.getType());
        }
    }

    private static byte[] jpeg(BufferedImage image) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        Assertions.assertTrue(ImageIO.write(image, "jpg", bytes));
        return bytes.toByteArray();
    }

}
