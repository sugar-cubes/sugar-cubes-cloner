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
package com.acme.examples.services;

import java.util.concurrent.ExecutorService;

import io.github.sugarcubes.cloner.Cloner;
import io.github.sugarcubes.cloner.Cloners;
import io.github.sugarcubes.cloner.CopyAction;
import io.github.sugarcubes.cloner.Predicates;

/**
 * Copies jobs with their data and shares their services. An executor is a live object: without the configuration
 * cloning fails with {@code UncopyableObjectException}, the cloner does not copy it silently. Loggers are shared by
 * default.
 */
public final class Jobs {

    private static final Cloner CLONER = Cloners.builder()
        // every implementation of the interface: Predicates.subclass, not the interface itself
        .typeAction(Predicates.subclass(ExecutorService.class), CopyAction.ORIGINAL)
        .build();

    private Jobs() {
    }

    /**
     * Returns a copy of the job: its own rows, the same executor and logger.
     *
     * @param job job
     * @return copy
     */
    public static ReportJob copyOf(ReportJob job) {
        return CLONER.clone(job);
    }

}
