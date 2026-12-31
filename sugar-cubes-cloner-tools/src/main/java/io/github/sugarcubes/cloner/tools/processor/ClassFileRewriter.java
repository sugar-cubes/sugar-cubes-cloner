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
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Optional;
import java.util.function.BiConsumer;

import javax.annotation.processing.Filer;
import javax.annotation.processing.ProcessingEnvironment;
import javax.lang.model.element.Element;
import javax.lang.model.element.TypeElement;
import javax.tools.JavaFileObject;
import javax.tools.StandardLocation;

import com.sun.source.util.TaskEvent;
import com.sun.source.util.TaskListener;

import io.github.sugarcubes.cloner.tools.BuildBytecode;
import io.github.sugarcubes.cloner.tools.MarkerFiles;
import io.github.sugarcubes.cloner.tools.enhancement.ClassFiles;
import io.github.sugarcubes.cloner.tools.enhancement.CopyConstructorEnhancer;

/**
 * Listener of the javac task which adds copy constructors to the class files of the target types right after javac
 * has written them, and closes the bytecode engine when the compilation is finished.
 *
 * @author Maxim Butov
 */
final class ClassFileRewriter implements TaskListener {

    /**
     * Beginning of the warning about a target type without a copy constructor.
     */
    static final String NO_COPY_CONSTRUCTOR = "no copy constructor: ";

    private final ElementsHierarchy hierarchy;

    private final CompiledTypes types;

    private final BuildBytecode bytecode;

    private static final String FILE = "file";

    private final Filer filer;

    private final BiConsumer<Element, String> warnings;

    /**
     * Creates the listener.
     *
     * @param hierarchy hierarchy of the compiled and the referenced types, which tells the target types
     * @param types types of the compiled sources
     * @param bytecode engine of the compilation, closed when the compilation is finished
     * @param filer filer of the processing environment, which finds the class files
     * @param warnings reports a warning at an element
     */
    private ClassFileRewriter(ElementsHierarchy hierarchy, CompiledTypes types, BuildBytecode bytecode, Filer filer,
        BiConsumer<Element, String> warnings) {
        this.hierarchy = hierarchy;
        this.types = types;
        this.bytecode = bytecode;
        this.filer = filer;
        this.warnings = warnings;
    }

    /**
     * Adds the listener to the javac task of the environment.
     *
     * @param environment processing environment of javac
     * @param hierarchy hierarchy of the compiled and the referenced types, which tells the target types
     * @param types types of the compiled sources
     * @param bytecode engine of the compilation, closed when the compilation is finished
     * @param warnings reports a warning at an element
     */
    static void start(ProcessingEnvironment environment, ElementsHierarchy hierarchy, CompiledTypes types,
        BuildBytecode bytecode, BiConsumer<Element, String> warnings) {
        JavacTasks.of(environment).ifPresent(task -> task.addTaskListener(
            new ClassFileRewriter(hierarchy, types, bytecode, environment.getFiler(), warnings)));
    }

    @Override
    public void started(TaskEvent event) {
    }

    @Override
    public void finished(TaskEvent event) {
        if (event.getKind() == TaskEvent.Kind.GENERATE && event.getTypeElement() != null) {
            types.addTo(hierarchy);
            rewrite(event.getTypeElement(), event.getSourceFile());
        }
        // the kind of JDK 9+; on JDK 8 the engine is ASM, nothing to close
        else if ("COMPILATION".equals(event.getKind().name())) {
            bytecode.close();
        }
    }

    /**
     * Rewrites the class file of the type which javac has just written.
     */
    private void rewrite(TypeElement type, JavaFileObject source) {
        String name = hierarchy.internalName(type);
        if (!hierarchy.isTarget(name) || hierarchy.getLocal(name) == null) {
            return;
        }
        try {
            Optional<Path> path = classFile(name, source);
            if (!path.isPresent()) {
                warnings.accept(type, "cannot add the copy constructor: the class file is not in a directory");
                return;
            }
            byte[] bytes;
            try (InputStream in = Files.newInputStream(path.get())) {
                bytes = ClassFiles.readAll(in);
            }
            CopyConstructorEnhancer.Result result = CopyConstructorEnhancer.enhance(bytes, hierarchy,
                bytecode.getBackend());
            if (result.getStatus() == CopyConstructorEnhancer.Status.ENHANCED) {
                Files.write(path.get(), result.getBytes());
                MarkerFiles.write(path.get(), result);
            }
            else if (isReportedHere(result.getStatus(), name)) {
                warnings.accept(type, NO_COPY_CONSTRUCTOR + result.getProblem());
            }
        }
        catch (IOException | RuntimeException e) {
            warnings.accept(type, "cannot add the copy constructor: " + e);
        }
    }

    /**
     * Tells whether the problem of a class which gets no copy constructor is reported when its class file is
     * rewritten: a problem of the class file itself. A problem of the hierarchy is reported by the processor when it
     * meets the type.
     */
    private boolean isReportedHere(CopyConstructorEnhancer.Status status, String name) {
        boolean ownProblem = status == CopyConstructorEnhancer.Status.SKIPPED && !hierarchy.problem(name).isPresent();
        return status == CopyConstructorEnhancer.Status.UNSUPPORTED || ownProblem;
    }

    /**
     * Finds the class file which javac has written: in the class output, or next to the source if there is no class
     * output directory.
     *
     * @return path, empty if the class file is not in a directory
     */
    private Optional<Path> classFile(String name, JavaFileObject source) throws IOException {
        int slash = name.lastIndexOf('/');
        String packageName = slash >= 0 ? name.substring(0, slash).replace('/', '.') : "";
        String fileName = name.substring(slash + 1) + ".class";
        URI uri = filer.getResource(StandardLocation.CLASS_OUTPUT, packageName, fileName).toUri();
        if (!FILE.equals(uri.getScheme())) {
            return Optional.empty();
        }
        Path path = Paths.get(uri);
        if (!Files.exists(path) && source != null && FILE.equals(source.toUri().getScheme())) {
            return Optional.of(Paths.get(source.toUri()).resolveSibling(fileName));
        }
        return Optional.of(path);
    }

}
