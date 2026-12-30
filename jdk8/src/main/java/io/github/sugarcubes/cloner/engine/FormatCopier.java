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
package io.github.sugarcubes.cloner.engine;
import java.text.DateFormat;
import java.text.Format;
import java.text.MessageFormat;
import java.util.Arrays;
import java.util.function.Supplier;

import io.github.sugarcubes.cloner.ClonerException;
import io.github.sugarcubes.cloner.ObjectCopier;
import io.github.sugarcubes.cloner.util.ClassUtils;

/**
 * Copier of the formats of the JDK which consist of other formats and calendars. Their {@code clone()} calls
 * {@code clone()} of the parts; a part of a class of the application may inherit the shallow one of {@link Format} and
 * share its state, and the settings of its class would not be applied. A format with such a part is copied by its
 * fields, if the toolset can access them, the others by {@code clone()}, which is faster.
 *
 * @author Maxim Butov
 */
final class FormatCopier extends ChoosingCopier<Object> {

    private final Supplier<ObjectCopier<?>> fieldsCopier;

    /**
     * Copier by the fields, {@code null} until a format needs it.
     */
    private volatile ObjectCopier<?> byFields;

    /**
     * Creates the copier.
     *
     * @param fieldsCopier creates the copier by the fields of the type
     */
    FormatCopier(Supplier<ObjectCopier<?>> fieldsCopier) {
        this.fieldsCopier = fieldsCopier;
    }

    /**
     * Tells whether the format of the class may have parts of the application.
     *
     * @param type class
     * @return {@code true} for a class copied by this copier
     */
    static boolean supports(Class<?> type) {
        return ClassUtils.isJdkClass(type)
            && (MessageFormat.class.isAssignableFrom(type) || DateFormat.class.isAssignableFrom(type));
    }

    @Override
    @SuppressWarnings("unchecked")
    public ObjectCopier<Object> choose(Object original) {
        return (ObjectCopier<Object>) (hasPartOfApplication(original) ? byFields() : ObjectCopier.CLONEABLE);
    }

    private static boolean hasPartOfApplication(Object part) {
        if (part == null) {
            return false;
        }
        if (!ClassUtils.isJdkClass(part.getClass())) {
            return true;
        }
        if (part instanceof MessageFormat) {
            return Arrays.stream(((MessageFormat) part).getFormats()).anyMatch(FormatCopier::hasPartOfApplication);
        }
        if (part instanceof DateFormat) {
            DateFormat format = (DateFormat) part;
            return hasPartOfApplication(format.getCalendar()) || hasPartOfApplication(format.getNumberFormat());
        }
        return false;
    }

    private ObjectCopier<?> byFields() {
        ObjectCopier<?> copier = byFields;
        if (copier == null) {
            copier = create();
            byFields = copier;
        }
        return copier;
    }

    private ObjectCopier<?> create() {
        try {
            return fieldsCopier.get();
        }
        catch (ClonerException e) {
            // no access to java.text
            return ObjectCopier.CLONEABLE;
        }
    }

}
