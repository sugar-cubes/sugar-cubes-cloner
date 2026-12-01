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
 * Annotation processor which adds copy constructors during compilation by javac, without annotations: it rewrites a
 * class file right after javac has written it and reports classes which cannot get the constructor at their sources.
 * See {@link io.github.sugarcubes.cloner.tools.processor.CopyConstructorProcessor} for its options.
 *
 * @author Maxim Butov
 */
package io.github.sugarcubes.cloner.tools.processor;
