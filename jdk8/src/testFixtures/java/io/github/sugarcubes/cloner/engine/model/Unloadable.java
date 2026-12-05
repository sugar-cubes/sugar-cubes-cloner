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
package io.github.sugarcubes.cloner.engine.model;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * A class which a test loads by its own class loader and expects unloaded after cloning: a top-level class, so its
 * generated copier is its nestmate in that loader. A constant, a final field and fields copied by the context.
 *
 * @author Maxim Butov
 */
public class Unloadable {

    private static final StringBuilder CONSTANT = new StringBuilder("constant");

    private final String name = "name";

    private List<String> items = new ArrayList<>(Arrays.asList("a", "b"));

    private int[] values = {1, 2};

    private StringBuilder constant = CONSTANT;

    public List<String> getItems() {
        return items;
    }

}
