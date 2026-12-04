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
package io.github.sugarcubes.cloner.generated.model;

/**
 * A class which keeps the default value of a field in a private constant.
 */
public class Defaults {

    public static final String NAME = "defaults";

    private static final StringBuilder DEFAULT_TEXT = new StringBuilder("default");

    private static StringBuilder last = new StringBuilder("last");

    private StringBuilder text = DEFAULT_TEXT;

    public static StringBuilder defaultText() {
        return DEFAULT_TEXT;
    }

    public StringBuilder getText() {
        return text;
    }

    public void setText(StringBuilder text) {
        this.text = text;
    }

}
