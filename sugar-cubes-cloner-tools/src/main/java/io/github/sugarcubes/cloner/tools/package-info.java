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
 * <p>This package is the common part: {@link io.github.sugarcubes.cloner.tools.CopyConstructorEnhancer} rewrites a
 * class file, {@link io.github.sugarcubes.cloner.tools.ClassHierarchy} decides which classes can get the constructor,
 * {@link io.github.sugarcubes.cloner.tools.ClassesDirectoryEnhancer} enhances a directory of compiled classes. The
 * subpackages deliver it: an annotation processor, a Maven plugin and a Gradle plugin, which may be combined.</p>
 *
 * @author Maxim Butov
 */
package io.github.sugarcubes.cloner.tools;
