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
package io.github.sugarcubes.cloner;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import io.github.sugarcubes.cloner.generation.CopierGenerator;

/**
 * The task jarTest runs the tests against the multi-release jar, as the users load it.
 */
@EnabledIfSystemProperty(named = "cloner.test.multiReleaseJar", matches = "true")
class MultiReleaseJarTest {

    @Test
    void classesComeFromTheJar() {
        String location = Cloners.class.getProtectionDomain().getCodeSource().getLocation().getPath();

        Assertions.assertTrue(location.matches(".*/sugar-cubes-cloner-[^/]*\\.jar"), location);
    }

    @Test
    void copiersAreGeneratedOnJdk15AndNewer() {
        Assumptions.assumeTrue(Runtime.version().major() >= 15, "hidden classes appeared in JDK 15");

        Assertions.assertTrue(CopierGenerator.instance().isPresent());
    }

}
