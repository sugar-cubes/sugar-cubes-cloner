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
/**
 * Build tools of the cloner: add copy constructors (see {@code io.github.sugarcubes.cloner.generation.CopyConstructors})
 * to the classes listed by masks in {@code META-INF/sugar-cubes-cloner/copy-constructors}.
 *
 * <p>The constructors are added by the packages {@code bytecode} and {@code enhancement} of the cloner, whose copy the
 * jar of the build tools contains, by the engine which {@link io.github.sugarcubes.cloner.tools.BuildBytecode} chooses:
 * the ClassFile API of the cloner on the classpath on JDK 24+, otherwise ASM. This package is the common part of the
 * build:
 * {@link io.github.sugarcubes.cloner.tools.ClassesDirectoryEnhancer} enhances a directory of compiled classes. The
 * subpackages deliver it: an annotation processor, a Maven plugin and a Gradle plugin, which may be combined.</p>
 *
 * @author Maxim Butov
 */
package io.github.sugarcubes.cloner.tools;
