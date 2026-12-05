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
import java.util.concurrent.Executors;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import io.github.sugarcubes.cloner.Cloners;
import io.github.sugarcubes.cloner.UncopyableObjectException;

class JobsTest {

    @Test
    void copySharesTheServices() {
        ExecutorService executor = Executors.newSingleThreadExecutor();
        try {
            ReportJob job = new ReportJob(executor);
            job.getRows().add("row");

            ReportJob copy = Jobs.copyOf(job);
            copy.getRows().add("another");

            Assertions.assertSame(executor, copy.getExecutor());
            Assertions.assertSame(job.getLog(), copy.getLog());
            Assertions.assertEquals(1, job.getRows().size());
            Assertions.assertEquals(2, copy.getRows().size());
        }
        finally {
            executor.shutdown();
        }
    }

    @Test
    void executorIsNotCopiedSilently() {
        ExecutorService executor = Executors.newSingleThreadExecutor();
        try {
            Assertions.assertThrows(UncopyableObjectException.class, () -> Cloners.clone(new ReportJob(executor)));
        }
        finally {
            executor.shutdown();
        }
    }

}
