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
package io.github.sugarcubes.cloner.platform;

import io.github.sugarcubes.cloner.util.HotPath;

/**
 * Fence between the writes of a clone and its publication. The final fields of a clone are written after its
 * allocation, not by a constructor, so the JVM orders nothing: on a processor which reorders writes (ARM) another
 * thread which gets the clone by a data race could see their default values, unlike the fields of an object created by
 * a constructor (JLS 17.5).
 *
 * @author Maxim Butov
 */
public interface StoreFence {

    /**
     * Orders the writes made before it before the writes made after it.
     */
    @HotPath("every call of the cloner")
    void fence();

}
