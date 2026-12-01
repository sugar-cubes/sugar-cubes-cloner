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

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.objectweb.asm.Type;

import io.github.sugarcubes.cloner.ClonerException;
import io.github.sugarcubes.cloner.CopyContext;
import io.github.sugarcubes.cloner.generation.ClassNameFilter;
import io.github.sugarcubes.cloner.generation.CopyConstructors;
import io.github.sugarcubes.cloner.generation.GenerationTargets;

/**
 * The build tools do not depend on the cloner and repeat the masks and the names of the copy constructors: they must
 * be the same as in the cloner.
 */
class ClonerConsistencyTest {

    private static final List<List<String>> MASKS = Arrays.asList(
        Collections.singletonList("com.acme.**"),
        Collections.singletonList("com.acme.*"),
        Collections.singletonList("com.acme.Order"),
        Collections.singletonList("com.acme.Ord?r"),
        Collections.singletonList("com.acme.Outer$*"),
        Arrays.asList("com.acme.**", "!com.acme.cache.**"),
        Arrays.asList("!com.acme.cache.**", "com.acme.**", "org.lib.*.Amount"),
        Collections.singletonList("**"),
        Collections.singletonList("!**"));

    private static final List<String> NAMES = Arrays.asList("com.acme.Order", "com.acme.Ordor", "com.acme.Orders",
        "com.acme.model.Order", "com.acme.cache.Entry", "com.acme.Outer$Inner", "com.acme.Outer$Inner$Deep",
        "com.acmeX.Order", "org.lib.money.Amount", "org.lib.money.sub.Amount", "Order", "");

    @Test
    void masksMatchTheSameNames() {
        for (List<String> masks : MASKS) {
            TargetMasks tools = TargetMasks.of(masks);
            ClassNameFilter cloner = ClassNameFilter.of(masks);
            for (String name : NAMES) {
                Assertions.assertEquals(cloner.matches(name), tools.matches(name), masks + " " + name);
            }
        }
    }

    @Test
    void invalidMasksAreRejected() {
        for (String mask : Arrays.asList("", "!", "com.acme.Order[]", "com acme", "com/acme/Order", "com.acme.%")) {
            List<String> masks = Collections.singletonList(mask);
            Assertions.assertThrows(ClonerException.class, () -> ClassNameFilter.of(masks), mask);
            Assertions.assertThrows(IllegalArgumentException.class, () -> TargetMasks.of(masks), mask);
        }
    }

    @Test
    void resourcesAreParsedAlike(@TempDir Path dir) throws Exception {
        Path file = dir.resolve("masks");
        Files.write(file, ("# models\ncom.acme.model.**   # all\n\n  org.lib.money.Amount  \n!com.acme.model.cache.**\n"
            + "#\n").getBytes(StandardCharsets.UTF_8));

        Assertions.assertEquals(GenerationTargets.RESOURCE, TargetMasks.RESOURCE);
        Assertions.assertEquals(GenerationTargets.parse(file.toUri().toURL()), TargetMasks.parse(file.toUri().toURL()));
    }

    @Test
    void namesOfCopyConstructorsAreTheSame() {
        Assertions.assertEquals(CopyConstructors.INTERNAL_NAME, CopyConstructorNames.COPY_CONSTRUCTORS);
        Assertions.assertEquals(Type.getInternalName(CopyConstructors.class), CopyConstructorNames.COPY_CONSTRUCTORS);
        Assertions.assertEquals(Type.getInternalName(CopyContext.class), CopyConstructorNames.COPY_CONTEXT);
        Assertions.assertEquals(CopyConstructors.descriptor("com/acme/Order"),
            CopyConstructorNames.descriptor("com/acme/Order"));
    }

}
