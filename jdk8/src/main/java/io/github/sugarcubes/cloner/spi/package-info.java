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
 * Low-level mechanisms of the cloner: how instances are created, how fields are read and written, how types are
 * modeled. The mechanisms of a {@link io.github.sugarcubes.cloner.Toolset} implement these interfaces. The allocators
 * and the reflection are extension points: {@link io.github.sugarcubes.cloner.ToolsetBuilder} takes custom ones. The
 * field adapters and the models are internal and leave the API in 3.0.
 *
 * <ul>
 *     <li>{@link io.github.sugarcubes.cloner.spi.InstanceAllocatorFactory} and
 *     {@link io.github.sugarcubes.cloner.spi.InstanceAllocator} create instances, without constructors unless an
 *     allocator is a constructor fallback;</li>
 *     <li>{@link io.github.sugarcubes.cloner.spi.FieldAdapterFactory} and
 *     {@link io.github.sugarcubes.cloner.spi.FieldAdapter} read and write fields;</li>
 *     <li>{@link io.github.sugarcubes.cloner.spi.Reflection} finds members and makes them accessible, opening packages
 *     if the toolset does;</li>
 *     <li>{@link io.github.sugarcubes.cloner.spi.FieldsModel}, {@link io.github.sugarcubes.cloner.spi.ValuesModel} and
 *     {@link io.github.sugarcubes.cloner.spi.ContainerModel} describe types copied by fields, created from values
 *     (records, immutable collections) and rebuilt from elements (collections, maps).</li>
 * </ul>
 *
 * <p>The models only describe types; what is copied is decided by the cloner and its policies.</p>
 *
 * @author Maxim Butov
 */
package io.github.sugarcubes.cloner.spi;
