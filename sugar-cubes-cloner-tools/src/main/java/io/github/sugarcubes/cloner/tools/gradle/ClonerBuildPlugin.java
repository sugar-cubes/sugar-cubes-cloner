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
import java.util.Collections;
import java.util.List;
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

import io.github.sugarcubes.cloner.generation.GenerationTargets;
import io.github.sugarcubes.cloner.tools.ClassesDirectoryEnhancer;
import io.github.sugarcubes.cloner.tools.processor.CopyConstructorProcessor;

/**
 * Gradle plugin {@code io.github.sugar-cubes.cloner}: after the compilation of every source set adds copy constructors
 * to the classes listed by masks in {@value GenerationTargets#RESOURCE} of the resources of the source set. If the
 * annotation processor of the cloner is on the processor path, the plugin passes it the masks files too, and the
 * plugin finds the classes already enhanced.
 *
 * @author Maxim Butov
 */
public class ClonerBuildPlugin implements Plugin<Project> {

    /**
     * Language of the compile tasks of a source set, besides Java, whose classes get copy constructors: Kotlin, whose
     * Gradle plugin names them {@code compileKotlin}, {@code compileTestKotlin} and so on.
     */
    private static final String KOTLIN = "kotlin";

    @Override
    public void apply(Project project) {
        project.getPlugins().withType(JavaBasePlugin.class, java -> {
            SourceSetContainer sourceSets = project.getExtensions().getByType(SourceSetContainer.class);
            sourceSets.all(sourceSet -> project.getTasks()
                .named(sourceSet.getCompileJavaTaskName(), JavaCompile.class)
                .configure(task -> configureJava(project, task, sourceSet)));
            // the Kotlin plugin may be applied later; the action runs only for the tasks which are created
            project.getTasks().configureEach(task -> sourceSets.stream()
                .filter(sourceSet -> task.getName().equals(sourceSet.getCompileTaskName(KOTLIN)))
                .findFirst()
                .ifPresent(sourceSet -> configureOther(project, task, sourceSet)));
        });
    }

    /**
     * The masks files of the source set, an input of the compile task: a change of the masks enhances again.
     */
    private static FileCollection inputMasks(Project project, Task task, SourceSet sourceSet) {
        FileCollection masks = project.files(project.provider(() -> sourceSet.getResources().getSrcDirs().stream()
            .map(dir -> new File(dir, GenerationTargets.RESOURCE))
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
        task.doLast(new EnhanceAction(masks, null));
    }

    /**
     * A compile task of another language: its classes are enhanced after it; the classes of the source set compiled
     * later (Java after Kotlin) are not visible to it, so their subclasses here get no copy constructors.
     */
    private static void configureOther(Project project, Task task, SourceSet sourceSet) {
        FileCollection masks = inputMasks(project, task, sourceSet);
        task.doLast(new EnhanceAction(masks, sourceSet.getCompileClasspath()));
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

        EnhanceAction(FileCollection masks, FileCollection classpath) {
            this.masks = masks;
            this.classpath = classpath;
        }

        @Override
        public void execute(Task task) {
            List<String> lines = new ArrayList<>();
            for (File file : masks.getFiles()) {
                try {
                    lines.addAll(GenerationTargets.parse(file.toURI().toURL()));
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
            File classes = destination.get();
            try {
                FileCollection files = classpath != null ? classpath : ((AbstractCompile) task).getClasspath();
                ClassesDirectoryEnhancer.Report report = ClassesDirectoryEnhancer.enhance(classes.toPath(),
                    files.getFiles(), lines, task.getLogger()::warn);
                task.getLogger().info("Copy constructors: {}", report);
            }
            catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }

    }

    /**
     * Returns the directory of the classes compiled by the task: {@code getDestinationDirectory()} of a Java compile
     * task or of a compile task of another language (the Kotlin Gradle plugin 1.7+), {@code getDestinationDir()} of
     * older ones; found by reflection, so the plugin does not depend on the plugins of other languages.
     */
    private static Optional<File> destinationOf(Task task) {
        if (task instanceof AbstractCompile) {
            return Optional.of(((AbstractCompile) task).getDestinationDirectory().get().getAsFile());
        }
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
