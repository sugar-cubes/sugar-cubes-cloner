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
package io.github.sugarcubes.cloner.tools.gradle;

import java.io.File;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.stream.Collectors;

import org.gradle.api.Action;
import org.gradle.api.GradleException;
import org.gradle.api.Plugin;
import org.gradle.api.Project;
import org.gradle.api.Task;
import org.gradle.api.file.DirectoryProperty;
import org.gradle.api.file.FileCollection;
import org.gradle.api.plugins.JavaBasePlugin;
import org.gradle.api.tasks.PathSensitivity;
import org.gradle.api.tasks.SourceSet;
import org.gradle.api.tasks.SourceSetContainer;
import org.gradle.api.tasks.compile.AbstractCompile;
import org.gradle.api.tasks.compile.JavaCompile;
import org.gradle.process.CommandLineArgumentProvider;

import io.github.sugarcubes.cloner.tools.BuildToolsException;
import io.github.sugarcubes.cloner.tools.ClassesDirectoryEnhancer;
import io.github.sugarcubes.cloner.tools.enhancement.ClassMasks;
import io.github.sugarcubes.cloner.tools.processor.CopyConstructorProcessor;

/**
 * Gradle plugin {@code io.github.sugar-cubes.cloner}: after the compilation of every source set adds copy constructors
 * to the classes listed by masks in {@value ClassMasks#RESOURCE} of the resources of the source set. If the
 * annotation processor of the cloner is on the processor path, the plugin passes it the masks files too, and the
 * plugin finds the classes already enhanced.
 *
 * @author Maxim Butov
 */
public class ClonerBuildPlugin implements Plugin<Project> {

    /**
     * Languages of the compile tasks of a source set, besides Java, whose classes get copy constructors: the Gradle
     * plugins name them {@code compileKotlin}, {@code compileTestScala}, {@code compileGroovy} and so on.
     */
    private static final List<String> LANGUAGES = Arrays.asList("kotlin", "scala", "groovy");

    @Override
    public void apply(Project project) {
        project.getPlugins().withType(JavaBasePlugin.class, java -> {
            SourceSetContainer sourceSets = sourceSetsOf(project);
            // configureEach: the actions run only for the tasks which are created
            project.getTasks().withType(JavaCompile.class).configureEach(task -> sourceSets.stream()
                .filter(sourceSet -> task.getName().equals(sourceSet.getCompileJavaTaskName()))
                .findFirst()
                .ifPresent(sourceSet -> configureJava(project, task, sourceSet)));
            // the plugins of other languages may be applied later
            project.getTasks().configureEach(task -> sourceSets.forEach(sourceSet -> LANGUAGES.stream()
                .filter(language -> task.getName().equals(sourceSet.getCompileTaskName(language)))
                .forEach(language -> configureOther(project, task, sourceSet, language))));
        });
    }

    /**
     * Returns the source sets: an extension in Gradle 5+, a property of the Java plugin convention in older Gradle;
     * the property {@code sourceSets} of the project finds both.
     */
    private static SourceSetContainer sourceSetsOf(Project project) {
        SourceSetContainer sourceSets = project.getExtensions().findByType(SourceSetContainer.class);
        return sourceSets != null ? sourceSets : (SourceSetContainer) project.property("sourceSets");
    }

    /**
     * The masks files of the source set, an input of the compile task: a change of the masks enhances again.
     */
    private static FileCollection inputMasks(Project project, Task task, SourceSet sourceSet) {
        FileCollection masks = project.files(project.provider(() -> sourceSet.getResources().getSrcDirs().stream()
            .map(dir -> new File(dir, ClassMasks.RESOURCE))
            .collect(Collectors.toList())))
            .filter(File::isFile);
        task.getInputs().files(masks).withPropertyName("copyConstructorTargets")
            .withPathSensitivity(PathSensitivity.RELATIVE).optional();
        return masks;
    }

    private static void configureJava(Project project, JavaCompile task, SourceSet sourceSet) {
        FileCollection masks = inputMasks(project, task, sourceSet);
        task.getOptions().getCompilerArgumentProviders().add(new TargetsArgument(masks));
        // the classpath of the task when it runs: the Kotlin plugin replaces it, adding the Kotlin classes
        task.doLast(new EnhanceAction(masks, null, ""));
    }

    /**
     * A compile task of another language: its classes are enhanced after it. Scala and Groovy are compiled after Java
     * and see the Java classes on the classpath of the task; Kotlin is compiled before Java, the Java classes are not
     * visible to it, so subclasses of them in Kotlin get no copy constructors. The classes of every language are in
     * a directory of their own, and the jar gets all of them: the markers of the copy constructors in one package are
     * named after the language.
     */
    private static void configureOther(Project project, Task task, SourceSet sourceSet, String language) {
        FileCollection masks = inputMasks(project, task, sourceSet);
        // the Kotlin compile task is not an AbstractCompile
        task.doLast(new EnhanceAction(masks, task instanceof AbstractCompile ? null : sourceSet.getCompileClasspath(),
            language.substring(0, 1).toUpperCase(Locale.ROOT) + language.substring(1)));
    }

    /**
     * Passes the masks files to the annotation processor, if it is on the processor path.
     */
    private static final class TargetsArgument implements CommandLineArgumentProvider {

        private final FileCollection masks;

        TargetsArgument(FileCollection masks) {
            this.masks = masks;
        }

        @Override
        public Iterable<String> asArguments() {
            if (masks.isEmpty()) {
                return Collections.emptyList();
            }
            return Collections.singletonList(String.format("-A%s=%s", CopyConstructorProcessor.TARGETS_FILE,
                masks.getAsPath()));
        }

    }

    /**
     * Adds copy constructors to the classes of the compilation.
     */
    private static final class EnhanceAction implements Action<Task> {

        private final FileCollection masks;

        /**
         * Classpath of the classes, {@code null} for the classpath of the compile task.
         */
        private final FileCollection classpath;

        private final String markerSuffix;

        EnhanceAction(FileCollection masks, FileCollection classpath, String markerSuffix) {
            this.masks = masks;
            this.classpath = classpath;
            this.markerSuffix = markerSuffix;
        }

        @Override
        public void execute(Task task) {
            List<String> lines = new ArrayList<>();
            for (File file : masks.getFiles()) {
                try {
                    lines.addAll(ClassMasks.parse(file.toURI().toURL()));
                }
                catch (IOException e) {
                    throw new UncheckedIOException(e);
                }
            }
            if (lines.isEmpty()) {
                return;
            }
            Optional<File> destination = destinationOf(task);
            if (!destination.isPresent()) {
                task.getLogger().warn("Copy constructors: cannot find the classes compiled by {}, they get no copy "
                    + "constructors.", task.getPath());
                return;
            }
            FileCollection files = classpath != null ? classpath : ((AbstractCompile) task).getClasspath();
            enhance(task, destination.get(), files, lines);
        }

        private void enhance(Task task, File classes, FileCollection files, List<String> masks) {
            try {
                ClassesDirectoryEnhancer.Report report = ClassesDirectoryEnhancer.enhance(classes.toPath(),
                    files.getFiles(), masks, markerSuffix, task.getLogger()::warn);
                task.getLogger().info("Copy constructors: {}", report);
            }
            catch (IOException e) {
                throw new UncheckedIOException(e);
            }
            catch (BuildToolsException e) {
                throw new GradleException(e.getMessage(), e);
            }
        }

    }

    /**
     * Returns the directory of the classes compiled by the task: {@code getDestinationDirectory()} of compile tasks of
     * Gradle 6.1+ and of the Kotlin Gradle plugin 1.7+, {@code getDestinationDir()} of older ones; found by
     * reflection, so the plugin works in old Gradle versions and does not depend on the plugins of other languages.
     */
    private static Optional<File> destinationOf(Task task) {
        Object directory = invoke(task, "getDestinationDirectory");
        if (directory instanceof DirectoryProperty) {
            return Optional.of(((DirectoryProperty) directory).get().getAsFile());
        }
        Object dir = invoke(task, "getDestinationDir");
        return dir instanceof File ? Optional.of((File) dir) : Optional.empty();
    }

    /**
     * Calls the public method without parameters, if the task has it.
     */
    private static Object invoke(Task task, String method) {
        try {
            return task.getClass().getMethod(method).invoke(task);
        }
        catch (NoSuchMethodException e) {
            return null;
        }
        catch (ReflectiveOperationException e) {
            throw new GradleException(String.format("Cannot call %s of %s.", method, task.getPath()), e);
        }
    }

}
