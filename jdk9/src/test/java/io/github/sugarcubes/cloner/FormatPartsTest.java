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

import java.text.DateFormat;
import java.text.FieldPosition;
import java.text.Format;
import java.text.MessageFormat;
import java.text.ParsePosition;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.GregorianCalendar;
import java.util.Locale;
import java.util.TimeZone;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/**
 * Formats of the JDK with parts of the application, whose {@code clone()} is shallow.
 */
class FormatPartsTest {

    static class Counting extends Format {

        final int[] count = {0};

        @Override
        public StringBuffer format(Object value, StringBuffer buffer, FieldPosition position) {
            return buffer.append(++count[0]);
        }

        @Override
        public Object parseObject(String source, ParsePosition position) {
            return null;
        }

    }

    static class Calendar extends GregorianCalendar {

        final int[] state = {0};

        Calendar() {
            super(TimeZone.getTimeZone("UTC"), Locale.ROOT);
        }

    }

    private static MessageFormat messageFormat() {
        MessageFormat format = new MessageFormat("{0} {1,date,yyyy} {2,number,#.#}", Locale.ROOT);
        format.setFormat(0, new Counting());
        return format;
    }

    private static final Object[] ARGUMENTS = {"", new Date(0), 1.5};

    @Test
    void messageFormatWithFormatOfApplication() {
        MessageFormat original = messageFormat();
        MessageFormat clone = Cloners.clone(original);

        Assertions.assertEquals("1 1970 1.5", clone.format(ARGUMENTS));
        Assertions.assertEquals("2 1970 1.5", clone.format(ARGUMENTS));
        Assertions.assertEquals("1 1970 1.5", original.format(ARGUMENTS));
    }

    @Test
    void formatInsideOfFormat() {
        MessageFormat original = new MessageFormat("{0}", Locale.ROOT);
        original.setFormat(0, messageFormat());
        MessageFormat clone = Cloners.clone(original);

        Assertions.assertEquals("1 1970 1.5", clone.format(new Object[] {ARGUMENTS}));
        Assertions.assertEquals("1 1970 1.5", original.format(new Object[] {ARGUMENTS}));
    }

    @Test
    void settingsApplyToPartOfApplication() {
        MessageFormat original = messageFormat();
        MessageFormat clone = Cloners.builder().typeAction(Counting.class, CopyAction.ORIGINAL).build().clone(original);

        Assertions.assertSame(original.getFormats()[0], clone.getFormats()[0]);
        Assertions.assertNotSame(original.getFormats()[1], clone.getFormats()[1]);
    }

    @Test
    void dateFormatWithCalendarOfApplication() {
        SimpleDateFormat original = new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.ROOT);
        original.setCalendar(new Calendar());
        SimpleDateFormat clone = Cloners.clone(original);

        Assertions.assertEquals("1970-01-01 00:00", clone.format(new Date(0)));
        Assertions.assertEquals(original, clone);
        Assertions.assertNotSame(original.getCalendar(), clone.getCalendar());
        Assertions.assertNotSame(((Calendar) original.getCalendar()).state, ((Calendar) clone.getCalendar()).state);
    }

    @Test
    void formatsOfTheJdk() {
        DateFormat original = DateFormat.getDateTimeInstance(DateFormat.LONG, DateFormat.LONG, Locale.ENGLISH);
        DateFormat clone = Cloners.clone(original);

        Assertions.assertEquals(original, clone);
        Assertions.assertEquals(original.format(new Date(0)), clone.format(new Date(0)));
        Assertions.assertNotSame(original.getCalendar(), clone.getCalendar());
    }

}
