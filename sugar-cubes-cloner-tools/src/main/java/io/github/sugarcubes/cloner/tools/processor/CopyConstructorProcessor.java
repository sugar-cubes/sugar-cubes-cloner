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

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import javax.annotation.processing.AbstractProcessor;
import javax.annotation.processing.ProcessingEnvironment;
import javax.annotation.processing.RoundEnvironment;
import javax.lang.model.SourceVersion;
import javax.lang.model.element.Element;
import javax.lang.model.element.TypeElement;
import javax.tools.Diagnostic;
import javax.tools.FileObject;
import javax.tools.StandardLocation;

import io.github.sugarcubes.cloner.tools.BuildBytecode;
import io.github.sugarcubes.cloner.tools.enhancement.ClassMasks;

/**
 * Annotation processor which adds copy constructors (see {@code io.github.sugarcubes.cloner.generation.CopyConstructors})
 * to the compiled classes listed by masks, without annotations: it processes all types of the compilation and
 * rewrites a class file right after javac has written it.
 *
 * <p>The masks are taken, in this order, from the options {@value #TARGETS} (masks separated by commas, semicolons or
 * spaces) and {@value #TARGETS_FILE} (paths of masks files), or from the resource {@value ClassMasks#RESOURCE} in the
 * class output (Maven copies resources before compilation); an invalid mask is an error of the compilation. Option
 * {@value #ENHANCE}{@code =false} only checks the classes: a build plugin adds the constructors then.</p>
 *
 * <p>Class files are rewritten by a listener of the javac task; Gradle and IntelliJ IDEA wrap the processing
 * environment, the processor unwraps it. Other compilers (Eclipse) leave the classes as they are, the cloner copies
 * them as usual.</p>
 *
 * @author Maxim Butov
 */
public class CopyConstructorProcessor extends AbstractProcessor {

    /**
     * Option with masks separated by commas, semicolons or spaces.
     */
    public static final String TARGETS = "sugarcubes.cloner.targets";

    private static final String CLONER_PACKAGE = "io.github.sugarcubes.cloner";

    private static final String CLONERS_CLASS = "Cloners.class";

    /**
     * Option with the paths of masks files, separated by the path separator.
     */
    public static final String TARGETS_FILE = "sugarcubes.cloner.targetsFile";

    /**
     * Option which disables rewriting of class files: {@code false} only checks the classes.
     */
    public static final String ENHANCE = "sugarcubes.cloner.enhance";

    private static final String PREFIX = "[sugar-cubes-cloner] ";

    private ElementsHierarchy hierarchy;

    /**
     * Types of the compiled sources, empty if the compiler is not javac.
     */
    private Optional<CompiledTypes> compiledTypes = Optional.empty();

    /**
     * Engine of the compilation, closed when it is finished.
     */
    private BuildBytecode bytecode = BuildBytecode.asm();

    @Override
    public Set<String> getSupportedAnnotationTypes() {
        return Collections.singleton("*");
    }

    @Override
    public Set<String> getSupportedOptions() {
        return new HashSet<>(Arrays.asList(TARGETS, TARGETS_FILE, ENHANCE));
    }

    @Override
    public SourceVersion getSupportedSourceVersion() {
        return SourceVersion.latestSupported();
    }

    @Override
    public synchronized void init(ProcessingEnvironment environment) {
        super.init(environment);
        ClassMasks targets;
        try {
            List<String> masks = masks();
            if (masks.isEmpty()) {
                return;
            }
            targets = ClassMasks.of(masks);
        }
        catch (IOException e) {
            environment.getMessager().printMessage(Diagnostic.Kind.ERROR, String.format("%scannot read the masks file "
                + "of the option %s: %s", PREFIX, TARGETS_FILE, e));
            return;
        }
        catch (IllegalArgumentException e) {
            environment.getMessager().printMessage(Diagnostic.Kind.ERROR, PREFIX + e.getMessage());
            return;
        }
        boolean enhance = !"false".equals(environment.getOptions().get(ENHANCE));
        compiledTypes = compiledTypes(environment);
        if (enhance && compiledTypes.isPresent()) {
            bytecode = clonerBytecode();
            if (bytecode.getClonerProblem().isPresent()) {
                environment.getMessager().printMessage(Diagnostic.Kind.ERROR,
                    PREFIX + bytecode.getClonerProblem().get());
                bytecode.close();
                return;
            }
        }
        hierarchy = new ElementsHierarchy(targets, environment.getElementUtils(), environment.getFiler(),
            bytecode.getBackend());
        if (!enhance) {
            return;
        }
        if (compiledTypes.isPresent()) {
            ClassFileRewriter.start(environment, hierarchy, compiledTypes.get(), bytecode, this::warning);
        }
        else {
            warning(null, String.format("cannot add copy constructors: the compiler is not javac or its environment "
                + "%s is not supported; use the Maven or Gradle plugin", environment.getClass().getName()));
        }
    }

    /**
     * Starts to collect the types of the compiled sources, if the compiler is javac. This class does not refer to the
     * API of javac: another compiler may run without it, e.g. Eclipse on a JRE or on JDK 8 without {@code tools.jar}.
     */
    private static Optional<CompiledTypes> compiledTypes(ProcessingEnvironment environment) {
        try {
            return CompiledTypes.start(environment);
        }
        catch (LinkageError e) {
            return Optional.empty();
        }
    }

    /**
     * Chooses the engine by the cloner on the classpath of the compilation.
     */
    private BuildBytecode clonerBytecode() {
        try {
            FileObject cloner = processingEnv.getFiler().getResource(StandardLocation.CLASS_PATH, CLONER_PACKAGE,
                CLONERS_CLASS);
            return BuildBytecode.forClonerClass(cloner.toUri());
        }
        catch (IOException | IllegalArgumentException e) {
            // not on the classpath, maybe on the module path
            TypeElement cloners = processingEnv.getElementUtils().getTypeElement(CLONER_PACKAGE + ".Cloners");
            if (cloners == null) {
                return BuildBytecode.asm();
            }
            Optional<FileObject> onModulePath = ModuleLocations.classFile(processingEnv.getFiler(),
                processingEnv.getElementUtils(), cloners, CLONER_PACKAGE, CLONERS_CLASS);
            return onModulePath.isPresent() ? BuildBytecode.forClonerClass(onModulePath.get().toUri())
                : BuildBytecode.asm();
        }
    }

    // the empty parts of the splits are skipped
    @SuppressWarnings("StringSplitter")
    private List<String> masks() throws IOException {
        List<String> masks = new ArrayList<>();
        String targets = processingEnv.getOptions().get(TARGETS);
        if (targets != null) {
            for (String mask : targets.split("[,;\\s]+")) {
                if (!mask.isEmpty()) {
                    masks.add(mask);
                }
            }
        }
        String file = processingEnv.getOptions().get(TARGETS_FILE);
        if (file != null) {
            // a file named by the option must be there
            for (String path : file.split(File.pathSeparator)) {
                if (!path.isEmpty()) {
                    masks.addAll(ClassMasks.parse(new File(path).toURI().toURL()));
                }
            }
        }
        else if (targets == null) {
            masks.addAll(resourceMasks());
        }
        return masks;
    }

    /**
     * Reads the masks of the resource in the class output, if the build has put it there.
     */
    private List<String> resourceMasks() {
        try {
            FileObject resource = processingEnv.getFiler().getResource(StandardLocation.CLASS_OUTPUT, "",
                ClassMasks.RESOURCE);
            return ClassMasks.parse(resource.toUri().toURL());
        }
        catch (IOException | IllegalArgumentException e) {
            // no masks file
            return Collections.emptyList();
        }
    }

    @Override
    public boolean process(Set<? extends TypeElement> annotations, RoundEnvironment round) {
        if (hierarchy == null) {
            return false;
        }
        for (Element element : round.getRootElements()) {
            if (element instanceof TypeElement) {
                hierarchy.addLocal((TypeElement) element);
            }
        }
        if (round.processingOver()) {
            // javac may have hidden types from this processor
            compiledTypes.ifPresent(types -> types.addTo(hierarchy));
            // reported now, at the sources: when javac writes class files, the sources are not available any more
            for (String name : hierarchy.localNames()) {
                Optional<String> problem = hierarchy.targetProblem(name);
                if (problem.isPresent()) {
                    warning(hierarchy.getLocal(name), ClassFileRewriter.NO_COPY_CONSTRUCTOR + problem.get());
                }
            }
        }
        return false;
    }

    private void warning(Element element, String message) {
        processingEnv.getMessager().printMessage(Diagnostic.Kind.WARNING, PREFIX + message, element);
    }

}
