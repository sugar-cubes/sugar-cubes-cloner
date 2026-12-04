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

import java.awt.RenderingHints;
import java.awt.font.TextAttribute;
import java.nio.ByteOrder;
import java.text.AttributedString;
import java.text.DateFormat;
import java.text.NumberFormat;
import java.util.HashMap;
import java.util.Map;
import java.util.logging.Level;

import javax.print.attribute.standard.MediaSizeName;
import javax.swing.text.SimpleAttributeSet;
import javax.swing.text.StyleConstants;
import javax.swing.text.html.CSS;
import javax.swing.text.html.HTML;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/**
 * Tests of canonical constants of the JDK compared by identity: they are shared, so the clone finds them.
 *
 * @author Maxim Butov
 */
class CanonicalConstantsTest {

    @ParameterizedTest
    @EnumSource(CloningMode.class)
    void constantsAreShared(CloningMode mode) {
        Object[] originals = {TextAttribute.WEIGHT, DateFormat.Field.YEAR, NumberFormat.Field.INTEGER,
            Character.UnicodeBlock.BASIC_LATIN, ByteOrder.LITTLE_ENDIAN, RenderingHints.KEY_ANTIALIASING,
            RenderingHints.VALUE_ANTIALIAS_ON, StyleConstants.Bold, HTML.Tag.P, HTML.Attribute.HREF, CSS.Attribute.COLOR,
            MediaSizeName.ISO_A4, Level.INFO};

        Object[] clones = Cloners.builder().mode(mode).build().clone(originals);

        for (int k = 0; k < originals.length; k++) {
            Assertions.assertSame(originals[k], clones[k], String.valueOf(originals[k]));
        }
    }

    @ParameterizedTest
    @EnumSource(CloningMode.class)
    void cloneFindsValuesByConstants(CloningMode mode) {
        Cloner cloner = Cloners.builder().mode(mode).build();
        RenderingHints hints = new RenderingHints(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        Map<Object, Object> map = new HashMap<>();
        map.put(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
        SimpleAttributeSet bold = new SimpleAttributeSet();
        StyleConstants.setBold(bold, true);
        AttributedString text = new AttributedString("bold");
        text.addAttribute(TextAttribute.WEIGHT, TextAttribute.WEIGHT_BOLD);

        Assertions.assertSame(RenderingHints.VALUE_ANTIALIAS_ON,
            cloner.clone(hints).get(RenderingHints.KEY_ANTIALIASING));
        Assertions.assertSame(RenderingHints.VALUE_RENDER_QUALITY, cloner.clone(map).get(RenderingHints.KEY_RENDERING));
        Assertions.assertTrue(StyleConstants.isBold(cloner.clone(bold)));
        Assertions.assertEquals(TextAttribute.WEIGHT_BOLD, cloner.clone(text).getIterator().getAttribute(TextAttribute.WEIGHT));
    }

}
