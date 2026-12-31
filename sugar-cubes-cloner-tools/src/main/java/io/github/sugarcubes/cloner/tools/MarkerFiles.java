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
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Optional;

import io.github.sugarcubes.cloner.tools.enhancement.CopyConstructorEnhancer;

/**
 * Files of the markers of copy constructors, which the build tools add to the packages of the enhanced classes.
 *
 * @author Maxim Butov
 */
public final class MarkerFiles {

    private MarkerFiles() {
    }

    /**
     * Writes the marker of the copy constructor of a class next to its class file, unless it is there: the classes of a
     * package share it.
     *
     * @param classFile class file of the class
     * @param result result of enhancing the class
     * @throws IOException if the file cannot be read or written
     */
    public static void write(Path classFile, CopyConstructorEnhancer.Result result) throws IOException {
        Optional<String> marker = result.getMarker();
        if (!marker.isPresent()) {
            return;
        }
        Path file = classFile.resolveSibling(marker.get().substring(marker.get().lastIndexOf('/') + 1) + ".class");
        byte[] bytes = CopyConstructorEnhancer.markerClassFile(marker.get());
        if (!Files.exists(file) || !Arrays.equals(bytes, Files.readAllBytes(file))) {
            Files.write(file, bytes);
        }
    }

}
