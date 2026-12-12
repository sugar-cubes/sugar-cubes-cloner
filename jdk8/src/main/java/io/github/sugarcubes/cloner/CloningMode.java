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

/**
 * Cloner work mode.
 *
 * @author Maxim Butov
 */
public enum CloningMode {

    /**
     * One thread with recursion.
     */
    RECURSIVE,

    /**
     * One thread, no recursion.
     */
    SEQUENTIAL,

    /**
     * The calling thread and the threads of an executor. Experimental, not recommended: slower than
     * {@link #SEQUENTIAL} on graphs of small objects, faster on large graphs only.
     */
    PARALLEL,

}
