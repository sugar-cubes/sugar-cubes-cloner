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
import java.lang.reflect.Method;
import java.util.Optional;

import javax.annotation.processing.Filer;
import javax.lang.model.element.Element;
import javax.lang.model.element.QualifiedNameable;
import javax.lang.model.element.TypeElement;
import javax.lang.model.util.Elements;
import javax.tools.FileObject;
import javax.tools.JavaFileManager;
import javax.tools.StandardLocation;

/**
 * Class files on the module path of the compilation (JDK 9+): the processor is compiled against the API of JDK 8, the
 * module path and the modules of the elements are reached by reflection.
 *
 * @author Maxim Butov
 */
final class ModuleLocations {

    private static final String MODULE_PATH = "MODULE_PATH";

    private ModuleLocations() {
    }

    /**
     * Opens the class file of a type compiled before, in a module of the module path.
     *
     * @param filer filer of the compilation
     * @param elements elements of the compilation
     * @param type type
     * @param packageName name of the package
     * @param fileName name of the class file in the package
     * @return class file, empty if the type is not in a named module of the module path, or is in a module of the JDK
     */
    static Optional<FileObject> classFile(Filer filer, Elements elements, TypeElement type, String packageName,
        String fileName) {
        Optional<String> module = moduleOf(elements, type);
        if (!module.isPresent() || isPlatformModule(module.get())) {
            // javac fails with NullPointerException for a module which is not on the module path
            return Optional.empty();
        }
        try {
            JavaFileManager.Location location = StandardLocation.valueOf(MODULE_PATH);
            return Optional.of(filer.getResource(location, module.get() + "/" + packageName, fileName));
        }
        catch (IOException | IllegalArgumentException e) {
            // JDK 8, or not on the module path
            return Optional.empty();
        }
    }

    /**
     * Tells whether the module is a module of the JDK, which the module path does not have: the names {@code java.*}
     * and {@code jdk.*} are reserved for them. Their classes have no copy constructors.
     */
    private static boolean isPlatformModule(String module) {
        return module.startsWith("java.") || module.startsWith("jdk.");
    }

    /**
     * Returns the name of the named module of the element, by {@code Elements.getModuleOf()} of JDK 9+.
     */
    private static Optional<String> moduleOf(Elements elements, Element element) {
        try {
            Method getModuleOf = Elements.class.getMethod("getModuleOf", Element.class);
            Object module = getModuleOf.invoke(elements, element);
            if (!(module instanceof QualifiedNameable)) {
                return Optional.empty();
            }
            String name = ((QualifiedNameable) module).getQualifiedName().toString();
            // the unnamed module has an empty name
            return name.isEmpty() ? Optional.empty() : Optional.of(name);
        }
        catch (ReflectiveOperationException e) {
            return Optional.empty();
        }
    }

}
