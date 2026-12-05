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
package com.acme.examples.undo;

import java.util.ArrayList;
import java.util.List;

/**
 * A mutable document: a title and paragraphs, each with its own list of tags.
 */
public class Document {

    private String title;

    private final List<Paragraph> paragraphs = new ArrayList<>();

    public Document(String title) {
        this.title = title;
    }

    public String getTitle() {
        return title;
    }

    public void setTitle(String title) {
        this.title = title;
    }

    public List<Paragraph> getParagraphs() {
        return paragraphs;
    }

    /**
     * A paragraph, a record with a mutable list: records are copied by their canonical constructors.
     *
     * @param text text
     * @param tags tags
     */
    public record Paragraph(String text, List<String> tags) {
    }

}
