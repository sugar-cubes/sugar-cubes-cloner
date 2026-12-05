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

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.logging.Logger;

/**
 * A job which holds its data and the services it works with: an executor, a logger.
 */
public class ReportJob {

    private static final Logger LOG = Logger.getLogger(ReportJob.class.getName());

    private final ExecutorService executor;

    private final Logger log = LOG;

    private final List<String> rows = new ArrayList<>();

    public ReportJob(ExecutorService executor) {
        this.executor = executor;
    }

    public ExecutorService getExecutor() {
        return executor;
    }

    public Logger getLog() {
        return log;
    }

    public List<String> getRows() {
        return rows;
    }

}
