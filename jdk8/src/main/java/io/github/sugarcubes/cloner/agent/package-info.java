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
 * Java agent of the cloner: gives the cloner {@link java.lang.instrument.Instrumentation}, which opens modules for
 * {@link io.github.sugarcubes.cloner.ModuleOpening#INSTRUMENTATION}, and adds copy constructors to classes when they are
 * loaded. Internal, not exported.
 *
 * @author Maxim Butov
 */
package io.github.sugarcubes.cloner.agent;
