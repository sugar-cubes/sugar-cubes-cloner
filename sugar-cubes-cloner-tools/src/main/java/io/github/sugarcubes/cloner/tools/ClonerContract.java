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
package io.github.sugarcubes.cloner.tools;

import java.io.IOException;
import java.io.InputStream;
import java.net.URL;
import java.net.URLClassLoader;
import java.util.Optional;

import io.github.sugarcubes.cloner.tools.bytecode.BytecodeBackend;
import io.github.sugarcubes.cloner.tools.enhancement.ClassFiles;
import io.github.sugarcubes.cloner.tools.enhancement.CopyConstructorEnhancer;

/**
 * The contract of the copy constructors with the cloner of a compilation: the constructors written by these tools
 * call methods of the cloner, which a cloner older than the tools lacks. The classes would be enhanced without a
 * complaint and in vain: such a cloner does not find the constructors and copies the classes by their fields. The tools
 * refuse the build instead.
 *
 * @author Maxim Butov
 */
final class ClonerContract {

    private ClonerContract() {
    }

    /**
     * Tells why the copy constructors of these tools cannot call the cloner at the location.
     *
     * @param cloner jar or directory of the cloner
     * @param reader engine which reads the class of the cloner, a class file of Java 8
     * @return the problem, empty if there is none or the class of the cloner cannot be read
     */
    static Optional<String> problem(URL cloner, BytecodeBackend reader) {
        String resource = CopyConstructorEnhancer.calledClass() + ".class";
        try (URLClassLoader files = new URLClassLoader(new URL[] {cloner}, null);
            InputStream in = files.getResourceAsStream(resource)) {
            if (in == null || CopyConstructorEnhancer.isCalledClass(reader.read(ClassFiles.readAll(in)))) {
                return Optional.empty();
            }
        }
        catch (IOException e) {
            // not a location of files which can be read: nothing is known about the cloner
            return Optional.empty();
        }
        String version = ClonerContract.class.getPackage().getImplementationVersion();
        return Optional.of(String.format("The cloner of the compilation (%s) is older than the build tools%s: the "
            + "copy constructors of these tools are unknown to it, it would copy the enhanced classes by their "
            + "fields. Use the cloner of the version of the build tools or a newer one.", cloner,
            version != null ? " " + version : ""));
    }

    /**
     * Fails the build if there is a problem.
     *
     * @param problem problem of {@link #problem(URL, BytecodeBackend)}
     * @throws BuildToolsException if the problem is present
     */
    static void check(Optional<String> problem) {
        if (problem.isPresent()) {
            throw new BuildToolsException(problem.get());
        }
    }

}
