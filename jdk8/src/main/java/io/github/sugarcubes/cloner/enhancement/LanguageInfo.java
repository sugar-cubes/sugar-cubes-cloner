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

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

import io.github.sugarcubes.cloner.bytecode.AccessFlags;
import io.github.sugarcubes.cloner.bytecode.ClassStructure;

/**
 * What a class file tells about Kotlin and Scala: the kind of the class from {@code kotlin.Metadata}, the static final
 * fields holding instances of classes, among them the instance of a Kotlin {@code object} ({@code INSTANCE}) or of a
 * Scala {@code object} ({@code MODULE$}), and the enclosing class. The same facts by which the cloner recognizes
 * singletons at runtime ({@code io.github.sugarcubes.cloner.engine.LanguageTypes}), read from bytecode.
 *
 * @author Maxim Butov
 */
public final class LanguageInfo {

    /**
     * Neither a Kotlin class nor a Scala object.
     */
    public static final LanguageInfo NONE = new LanguageInfo(0, Collections.emptyMap(), null, false, false);

    /**
     * Kind of {@code kotlin.Metadata} for classes, the default value of {@code k}.
     */
    public static final int CLASS_KIND = 1;

    private static final String METADATA = "Lkotlin/Metadata;";

    private static final String INSTANCE = "INSTANCE";

    private static final String MODULE = "MODULE$";

    /**
     * Kind of {@code kotlin.Metadata}, {@code 0} for other classes.
     */
    private final int kind;

    /**
     * Internal names of the types of the static final fields, by the names of the fields.
     */
    private final Map<String, String> constants;

    private final String outer;

    private final boolean holdsItself;

    private final boolean scalaObject;

    private LanguageInfo(int kind, Map<String, String> constants, String outer, boolean holdsItself,
        boolean scalaObject) {
        this.kind = kind;
        this.constants = Collections.unmodifiableMap(constants);
        this.outer = outer;
        this.holdsItself = holdsItself;
        this.scalaObject = scalaObject;
    }

    /**
     * Tells whether the class file carries {@code kotlin.Metadata}.
     *
     * @return {@code true} for Kotlin classes
     */
    public boolean isKotlin() {
        return kind != 0;
    }

    /**
     * Returns the kind of {@code kotlin.Metadata}: {@code 1} for classes, including objects, other values for file
     * facades and synthetic classes, which have no instances.
     *
     * @return kind, {@code 0} for other classes
     */
    public int getKind() {
        return kind;
    }

    /**
     * Tells whether the class holds its instance in {@code public static final INSTANCE}: a Kotlin {@code object}, if
     * the class is a Kotlin one.
     *
     * @return {@code true} for an object
     */
    public boolean holdsItself() {
        return holdsItself;
    }

    /**
     * Tells whether the class holds its instance in {@code static final MODULE$}: a Scala {@code object}.
     *
     * @return {@code true} for a Scala object
     */
    public boolean isScalaObject() {
        return scalaObject;
    }

    /**
     * Tells whether the class has a static final field of the name and the type: a nested class held in a field of
     * its own simple name is the companion object of the class.
     *
     * @param field name of the field
     * @param type internal name of the type
     * @return {@code true} if the class holds such a constant
     */
    public boolean holdsConstant(String field, String type) {
        return type.equals(constants.get(field));
    }

    /**
     * Returns the enclosing class.
     *
     * @return internal name or {@code null} for a top level class
     */
    public String getOuter() {
        return outer;
    }

    /**
     * Returns the information of the structure of a class file.
     *
     * @param structure structure of the class file
     * @return information, {@link #NONE} for a class which is neither of Kotlin nor a Scala object
     */
    public static LanguageInfo of(ClassStructure structure) {
        String name = structure.getName();
        int kind = kind(structure);
        Map<String, String> constants = new HashMap<>();
        for (ClassStructure.Member field : structure.getFields()) {
            String descriptor = field.getDescriptor();
            if (field.is(AccessFlags.STATIC) && field.is(AccessFlags.FINAL) && descriptor.startsWith("L")) {
                constants.put(field.getName(), descriptor.substring(1, descriptor.length() - 1));
            }
        }
        boolean scalaObject = name.equals(constants.get(MODULE));
        if (kind == 0 && !scalaObject) {
            return NONE;
        }
        // an object has no constructor for others; a class which keeps one of its instances in INSTANCE is ordinary.
        // A lambda class capturing nothing is not a class for Kotlin, its constructor is not private
        boolean holdsItself = name.equals(constants.get(INSTANCE))
            && (kind != CLASS_KIND || hasOnlyPrivateConstructors(structure));
        // no outer class for local and anonymous classes
        String outer = structure.getInnerClasses().stream()
            .filter(inner -> name.equals(inner.getName()))
            .findFirst()
            .map(ClassStructure.InnerClass::getOuterName)
            .orElse(null);
        return new LanguageInfo(kind, constants, outer, holdsItself, scalaObject);
    }

    private static boolean hasOnlyPrivateConstructors(ClassStructure structure) {
        for (ClassStructure.Member method : structure.getMethods()) {
            if ("<init>".equals(method.getName()) && !method.is(AccessFlags.PRIVATE)) {
                return false;
            }
        }
        return true;
    }

    /**
     * Returns the kind of {@code kotlin.Metadata}, {@code 0} without it.
     */
    private static int kind(ClassStructure structure) {
        Map<String, Object> metadata = structure.getAnnotation(METADATA);
        if (metadata == null) {
            return 0;
        }
        Object value = metadata.get("k");
        return value instanceof Integer ? (Integer) value : CLASS_KIND;
    }

}
