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
 * Copy constructors added to class files: {@link io.github.sugarcubes.cloner.enhancement.CopyConstructorEnhancer} adds
 * them to the classes listed by {@link io.github.sugarcubes.cloner.enhancement.ClassMasks}, {@link
 * io.github.sugarcubes.cloner.enhancement.ClassHierarchy} decides which classes can get them. The build tools use it at
 * build time, the cloner agent when classes are loaded. Depends only on the JDK and on the package {@code bytecode}:
 * the build tools compile its sources under their own package. Internal, not exported.
 *
 * @author Maxim Butov
 */
package io.github.sugarcubes.cloner.enhancement;
