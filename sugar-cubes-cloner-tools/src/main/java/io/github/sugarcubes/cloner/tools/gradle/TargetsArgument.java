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

import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.net.MalformedURLException;
import java.net.URL;
import java.net.URLClassLoader;
import java.net.URLConnection;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import org.gradle.api.file.FileCollection;
import org.gradle.api.tasks.compile.CompileOptions;
import org.gradle.process.CommandLineArgumentProvider;

import io.github.sugarcubes.cloner.tools.processor.CopyConstructorProcessor;

/**
 * Passes the masks files to the annotation processor of the cloner, if the compilation runs it: {@code javac} warns of
 * an option which no processor knows, and with {@code -Werror} fails. Looks at the options of the task when it runs,
 * the build script and other plugins may change them until then.
 *
 * @author Maxim Butov
 */
final class TargetsArgument implements CommandLineArgumentProvider {

    private static final String SERVICES = "META-INF/services/javax.annotation.processing.Processor";

    private static final String PROCESSOR = CopyConstructorProcessor.class.getName();

    private static final List<String> PATH_OPTIONS =
        Arrays.asList("-processorpath", "--processor-path", "--processor-module-path");

    private final FileCollection masks;

    private final CompileOptions options;

    /**
     * Where Gradle looks for processors if the task has no processor path: the compile classpath before Gradle 5,
     * empty since then.
     */
    private final FileCollection defaultPath;

    TargetsArgument(FileCollection masks, CompileOptions options, FileCollection defaultPath) {
        this.masks = masks;
        this.options = options;
        this.defaultPath = defaultPath;
    }

    @Override
    public Iterable<String> asArguments() {
        if (masks.isEmpty() || !runsProcessor()) {
            return Collections.emptyList();
        }
        return Collections.singletonList(String.format("-A%s=%s", CopyConstructorProcessor.TARGETS_FILE,
            masks.getAsPath()));
    }

    private boolean runsProcessor() {
        List<String> arguments = otherArguments();
        if (arguments.contains("-proc:none")) {
            return false;
        }
        // the processors named by the option are the only ones which run
        int named = arguments.lastIndexOf("-processor");
        if (named >= 0 && named + 1 < arguments.size()) {
            return Arrays.asList(arguments.get(named + 1).split(",", -1)).contains(PROCESSOR);
        }
        return hasProcessor(processorPath(arguments));
    }

    /**
     * The arguments of the compiler given by the build script and by other plugins.
     */
    private List<String> otherArguments() {
        List<String> arguments = new ArrayList<>();
        // a Groovy build script may add a GString
        for (Object argument : options.getCompilerArgs()) {
            arguments.add(argument.toString());
        }
        for (CommandLineArgumentProvider provider : options.getCompilerArgumentProviders()) {
            if (!(provider instanceof TargetsArgument)) {
                provider.asArguments().forEach(arguments::add);
            }
        }
        return arguments;
    }

    private List<File> processorPath(List<String> arguments) {
        List<File> path = new ArrayList<>();
        FileCollection taskPath = options.getAnnotationProcessorPath();
        if (taskPath != null) {
            path.addAll(taskPath.getFiles());
        }
        for (int i = 0; i < arguments.size(); i++) {
            String argument = arguments.get(i);
            int value = argument.indexOf('=');
            if (PATH_OPTIONS.contains(argument) && i + 1 < arguments.size()) {
                addFiles(path, arguments.get(i + 1));
            }
            else if (value > 0 && PATH_OPTIONS.contains(argument.substring(0, value))) {
                addFiles(path, argument.substring(value + 1));
            }
        }
        if (path.isEmpty()) {
            path.addAll(defaultPath.getFiles());
        }
        return path;
    }

    private static void addFiles(List<File> path, String files) {
        for (String file : files.split(File.pathSeparator, -1)) {
            if (!file.isEmpty()) {
                path.add(new File(file));
            }
        }
    }

    /**
     * Tells whether the path has the processor of the cloner, as {@code javac} finds it: by the services file in a jar
     * of any name or in a directory. The class loader only finds the files, it skips what is not a jar.
     */
    private static boolean hasProcessor(List<File> path) {
        try (URLClassLoader loader = new URLClassLoader(urls(path), null)) {
            for (URL services : Collections.list(loader.findResources(SERVICES))) {
                if (namesProcessor(services)) {
                    return true;
                }
            }
            return false;
        }
        catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static URL[] urls(List<File> path) throws MalformedURLException {
        List<URL> urls = new ArrayList<>();
        for (File file : path) {
            urls.add(file.toURI().toURL());
        }
        return urls.toArray(new URL[0]);
    }

    private static boolean namesProcessor(URL services) throws IOException {
        URLConnection connection = services.openConnection();
        // the Gradle daemon must not keep the jar open
        connection.setUseCaches(false);
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(connection.getInputStream(),
            StandardCharsets.UTF_8))) {
            return reader.lines().anyMatch(line -> line.replaceFirst("#.*", "").trim().equals(PROCESSOR));
        }
    }

}
