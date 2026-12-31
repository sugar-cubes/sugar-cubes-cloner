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
package io.github.sugarcubes.cloner.enhancement;

import java.util.Optional;

/**
 * Classes whose instances the cloner never copies, so they need no copy constructors: singletons of Kotlin
 * ({@code object}, {@code data object}, {@code companion object}, lambda classes capturing nothing) and Scala
 * ({@code object}, {@code case object}, cases of Scala 3 enums), meta classes of Groovy, enum constants, which the
 * cloner shares; Kotlin file facades and synthetic classes, which have no instances; jobs of Kotlin coroutines and
 * futures of Scala, which the cloner does not copy.
 *
 * @author Maxim Butov
 */
final class NeverCopiedClasses {

    private static final String ENUM = "java/lang/Enum";

    private static final String KOTLIN_JOB = "kotlinx/coroutines/Job";

    private static final String SCALA_ENUM_VALUE = "scala/runtime/EnumValue";

    private static final String SCALA_FUTURE = "scala/concurrent/Future";

    private static final String GROOVY_META_CLASS = "groovy/lang/MetaClass";

    private final ClassHierarchy hierarchy;

    /**
     * Creates the classification of the classes of the hierarchy.
     *
     * @param hierarchy classes
     */
    NeverCopiedClasses(ClassHierarchy hierarchy) {
        this.hierarchy = hierarchy;
    }

    /**
     * Tells why the cloner never copies instances of the class.
     *
     * @param name internal name
     * @return the reason or empty if instances of the class may be copied
     */
    Optional<String> reason(String name) {
        ClassInfo info = hierarchy.find(name);
        if (info == null) {
            return Optional.empty();
        }
        if (extendsEnum(info)) {
            return Optional.of("an enum constant, shared by the cloner");
        }
        LanguageInfo language = info.getLanguage();
        Optional<String> shared = shared(name, language);
        if (shared.isPresent()) {
            return shared;
        }
        if (language.isKotlin() && language.getKind() != LanguageInfo.CLASS_KIND) {
            return Optional.of("a Kotlin file facade or synthetic class");
        }
        if (hierarchy.implementsInterface(name, KOTLIN_JOB)) {
            return Optional.of("a job of Kotlin coroutines, not copied by the cloner");
        }
        if (hierarchy.implementsInterface(name, SCALA_FUTURE)) {
            return Optional.of("a Scala future, not copied by the cloner");
        }
        return Optional.empty();
    }

    /**
     * Tells whether instances of the class are enum constants. The class of a constant with a body extends the enum;
     * javac marks it as an enum too, the Kotlin compiler does not.
     */
    private boolean extendsEnum(ClassInfo info) {
        ClassInfo type = info;
        while (type != null && type.getSuperName() != null) {
            if (ENUM.equals(type.getSuperName())) {
                return true;
            }
            type = hierarchy.find(type.getSuperName());
        }
        return false;
    }

    /**
     * Tells why the cloner shares instances of the class: singletons of Kotlin and Scala, meta classes of Groovy.
     */
    private Optional<String> shared(String name, LanguageInfo language) {
        if (language.isKotlin() && (language.holdsItself()
            || (language.getKind() == LanguageInfo.CLASS_KIND && isCompanion(name, language)))) {
            return Optional.of("a Kotlin singleton, shared by the cloner");
        }
        if (language.isScalaObject() || hierarchy.implementsInterface(name, SCALA_ENUM_VALUE)) {
            return Optional.of("a Scala singleton, shared by the cloner");
        }
        if (hierarchy.implementsInterface(name, GROOVY_META_CLASS)) {
            return Optional.of("a Groovy meta class, shared by the cloner");
        }
        return Optional.empty();
    }

    private boolean isCompanion(String name, LanguageInfo language) {
        if (language.getOuter() == null) {
            return false;
        }
        ClassInfo outer = hierarchy.find(language.getOuter());
        // the field of a companion has the simple name of its class
        String simpleName = name.substring(name.lastIndexOf('$') + 1);
        return outer != null && outer.getLanguage().holdsConstant(simpleName, name);
    }

}
