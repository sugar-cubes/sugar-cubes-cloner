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
package io.github.sugarcubes.cloner.tools.processor;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import javax.annotation.processing.Filer;
import javax.lang.model.element.Element;
import javax.lang.model.element.ElementKind;
import javax.lang.model.element.Modifier;
import javax.lang.model.element.TypeElement;
import javax.lang.model.type.DeclaredType;
import javax.lang.model.type.TypeKind;
import javax.lang.model.type.TypeMirror;
import javax.lang.model.util.ElementFilter;
import javax.lang.model.util.Elements;
import javax.tools.FileObject;
import javax.tools.StandardLocation;

import org.objectweb.asm.Opcodes;

import io.github.sugarcubes.cloner.tools.bytecode.BytecodeBackend;
import io.github.sugarcubes.cloner.tools.enhancement.ClassFiles;
import io.github.sugarcubes.cloner.tools.enhancement.ClassHierarchy;
import io.github.sugarcubes.cloner.tools.enhancement.ClassInfo;
import io.github.sugarcubes.cloner.tools.enhancement.ClassMasks;

/**
 * Classes as the processor sees them: types of the compilation and of the classpath by the language model; whether a
 * class of the classpath has a copy constructor is read from its class file, javac does not show synthetic members.
 *
 * @author Maxim Butov
 */
final class ElementsHierarchy extends ClassHierarchy {

    private final Elements elements;

    private final Filer filer;

    private final BytecodeBackend backend;

    private final Map<String, TypeElement> local = new HashMap<>();

    private final Map<String, ClassInfo> cache = new HashMap<>();

    ElementsHierarchy(ClassMasks targets, Elements elements, Filer filer, BytecodeBackend backend) {
        super(targets);
        this.elements = elements;
        this.filer = filer;
        this.backend = backend;
    }

    /**
     * Adds a type of the compilation and its nested types. An element of a later round replaces the earlier one, whose
     * supertypes may be unresolved: javac 8 creates new elements for every round.
     *
     * @param type type
     */
    void addLocal(TypeElement type) {
        local.put(internalName(type), type);
        for (TypeElement nested : ElementFilter.typesIn(type.getEnclosedElements())) {
            addLocal(nested);
        }
    }

    /**
     * Returns the type of the compilation.
     *
     * @param name internal name
     * @return type or {@code null}
     */
    TypeElement getLocal(String name) {
        return local.get(name);
    }

    /**
     * Returns the internal name of the type.
     *
     * @param type type
     * @return internal name
     */
    String internalName(TypeElement type) {
        return elements.getBinaryName(type).toString().replace('.', '/');
    }

    /**
     * Returns the internal names of the types of the compilation.
     *
     * @return internal names
     */
    Set<String> localNames() {
        return Collections.unmodifiableSet(local.keySet());
    }

    @Override
    protected boolean isLocal(String name) {
        return local.containsKey(name);
    }

    @Override
    protected ClassInfo find(String name) {
        if (!cache.containsKey(name)) {
            cache.put(name, read(name));
        }
        return cache.get(name);
    }

    private ClassInfo read(String name) {
        TypeElement type = local.get(name);
        if (type != null) {
            return info(name, type);
        }
        ClassInfo compiled = readClassFile(name);
        if (compiled != null) {
            return compiled;
        }
        // e.g. JDK classes, not on the classpath
        type = elements.getTypeElement(name.replace('/', '.').replace('$', '.'));
        return type != null ? info(name, type) : null;
    }

    private ClassInfo readClassFile(String name) {
        int slash = name.lastIndexOf('/');
        String packageName = slash >= 0 ? name.substring(0, slash).replace('/', '.') : "";
        String fileName = name.substring(slash + 1) + ".class";
        ClassInfo info = read(() -> filer.getResource(StandardLocation.CLASS_PATH, packageName, fileName));
        if (info != null) {
            return info;
        }
        TypeElement type = elements.getTypeElement(name.replace('/', '.').replace('$', '.'));
        Optional<FileObject> onModulePath = type != null
            ? ModuleLocations.classFile(filer, elements, type, packageName, fileName) : Optional.empty();
        return onModulePath.isPresent() ? read(onModulePath::get) : null;
    }

    /**
     * Reads the class file, {@code null} if it cannot be found or read.
     */
    private ClassInfo read(ClassFileSource source) {
        try (InputStream in = source.get().openInputStream()) {
            byte[] bytes = ClassFiles.readAll(in);
            return read(bytes, backend);
        }
        catch (IOException | IllegalArgumentException e) {
            return null;
        }
    }

    /**
     * Finds a class file.
     */
    @FunctionalInterface
    private interface ClassFileSource {

        FileObject get() throws IOException;

    }

    /**
     * Access flags of the class which the build tools check.
     */
    private static int access(TypeElement type) {
        int access = 0;
        ElementKind kind = type.getKind();
        if (kind == ElementKind.INTERFACE) {
            access |= Opcodes.ACC_INTERFACE;
        }
        else if (kind == ElementKind.ANNOTATION_TYPE) {
            access |= Opcodes.ACC_INTERFACE | Opcodes.ACC_ANNOTATION;
        }
        else if (kind == ElementKind.ENUM) {
            access |= Opcodes.ACC_ENUM;
        }
        // records are final, ElementKind.RECORD appeared in JDK 16
        if (type.getModifiers().contains(Modifier.FINAL) || "RECORD".equals(kind.name())) {
            access |= Opcodes.ACC_FINAL;
        }
        return access;
    }

    /**
     * Returns the internal name of a supertype. A type which javac has not resolved, e.g. one which another processor
     * is to generate, gets the name in the source: it is not found, so what depends on it is unknown.
     */
    private String supertypeName(TypeMirror type) {
        Element element = ((DeclaredType) type).asElement();
        return type.getKind() == TypeKind.DECLARED ? internalName((TypeElement) element)
            : element.toString().replace('.', '/');
    }

    private ClassInfo info(String name, TypeElement type) {
        int access = access(type);
        String superName = null;
        TypeMirror superclass = type.getSuperclass();
        if (superclass.getKind() != TypeKind.NONE) {
            superName = supertypeName(superclass);
        }
        List<String> interfaces = new ArrayList<>();
        for (TypeMirror mirror : type.getInterfaces()) {
            interfaces.add(supertypeName(mirror));
        }
        boolean declared = false;
        boolean used = false;
        for (Element field : ElementFilter.fieldsIn(type.getEnclosedElements())) {
            if (field.getSimpleName().contentEquals(ClassInfo.SERIAL_VERSION_UID)) {
                declared = true;
                used = field.getModifiers().containsAll(EnumSet.of(Modifier.STATIC, Modifier.FINAL))
                    && field.asType().getKind() == TypeKind.LONG;
            }
        }
        return new ClassInfo(name, access, superName, interfaces, null,
            ClassInfo.SerialVersion.of(declared, used));
    }

}
