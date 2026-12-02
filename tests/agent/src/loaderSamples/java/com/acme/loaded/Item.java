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
package com.acme.loaded;

import java.util.ArrayList;
import java.util.List;

/**
 * Loaded by a class loader of the test, which sees ASM, unlike the cloner.
 */
public final class Item {

    private final String name;

    private final List<String> tags = new ArrayList<>();

    public Item(String name) {
        this.name = name;
        tags.add(name);
    }

    public String getName() {
        return name;
    }

    public List<String> getTags() {
        return tags;
    }

}
